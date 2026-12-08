package com.termux.app.desktop;

import androidx.annotation.NonNull;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Pure Java RFB (VNC 3.8/3.3) client supporting Raw, CopyRect, Zlib, and DesktopSize encodings
 * for built-in loopback connection to Termux TigerVNC.
 */
public final class VncClient {

    public interface Listener {
        void onConnected(int width, int height, @NonNull String desktopName);
        void onFramebufferResized(int width, int height);
        void onFramebufferUpdated(@NonNull int[] pixels, int width, int height);
        void onServerClipboard(@NonNull String text);
        void onDisconnected(String errorMessage);
    }

    private static final int ENCODING_RAW = 0;
    private static final int ENCODING_COPYRECT = 1;
    private static final int ENCODING_ZLIB = 6;
    private static final int ENCODING_DESKTOP_SIZE = -223;
    private static final byte[] STOP_SENTINEL = new byte[0];

    private final String mHost;
    private final int mPort;
    private final Listener mListener;

    private volatile boolean mRunning = false;
    private Socket mSocket;
    private DataInputStream mIn;
    private DataOutputStream mOut;
    private final Object mOutLock = new Object();
    private final BlockingQueue<byte[]> mWriteQueue = new LinkedBlockingQueue<>();

    private int mWidth = 0;
    private int mHeight = 0;
    private int[] mPixels = new int[0];
    private final Inflater mZlibInflater = new Inflater(false);
    private byte[] mZlibInBuf = new byte[65536];
    private byte[] mRawRowBuf = new byte[0];

    public VncClient(@NonNull String host, int port, @NonNull Listener listener) {
        mHost = host;
        mPort = port;
        mListener = listener;
    }

    public void start() {
        mRunning = true;
        Thread worker = new Thread(this::runLoop, "vnc-client");
        worker.start();
    }

    public void stop() {
        mRunning = false;
        mWriteQueue.offer(STOP_SENTINEL);
        closeSocketQuietly();
    }

    public int getWidth() {
        return mWidth;
    }

    public int getHeight() {
        return mHeight;
    }

    private void startWriterThread() {
        Thread writer = new Thread(() -> {
            try {
                while (mRunning) {
                    byte[] pkt = mWriteQueue.take();
                    if (pkt == STOP_SENTINEL || !mRunning) break;
                    synchronized (mOutLock) {
                        if (mOut == null) break;
                        mOut.write(pkt);
                        while ((pkt = mWriteQueue.poll()) != null) {
                            if (pkt == STOP_SENTINEL) return;
                            mOut.write(pkt);
                        }
                        mOut.flush();
                    }
                }
            } catch (Exception ignored) {
            }
        }, "vnc-writer");
        writer.start();
    }

    private void runLoop() {
        String disconnectError = null;
        try {
            mSocket = new Socket();
            mSocket.connect(new InetSocketAddress(mHost, mPort), 3500);
            mSocket.setTcpNoDelay(true);
            mSocket.setSoTimeout(0);

            mIn = new DataInputStream(new BufferedInputStream(mSocket.getInputStream(), 65536));
            mOut = new DataOutputStream(new BufferedOutputStream(mSocket.getOutputStream(), 8192));

            performHandshake();
            sendSetPixelFormat32Bpp();
            sendSetEncodings();
            startWriterThread();

            enqueueFramebufferUpdateRequest(false, 0, 0, mWidth, mHeight);

            while (mRunning) {
                int msgType = mIn.readUnsignedByte();
                switch (msgType) {
                    case 0: // FramebufferUpdate
                        handleFramebufferUpdate();
                        if (mRunning) {
                            enqueueFramebufferUpdateRequest(true, 0, 0, mWidth, mHeight);
                        }
                        break;
                    case 1: // SetColorMapEntries
                        skipSetColorMapEntries();
                        break;
                    case 2: // Bell
                        break;
                    case 3: // ServerCutText
                        handleServerCutText();
                        break;
                    default:
                        throw new IOException("Unsupported RFB message type: " + msgType);
                }
            }
        } catch (Exception e) {
            if (mRunning) {
                disconnectError = e.getMessage() != null ? e.getMessage() : "VNC connection closed";
            }
        } finally {
            mRunning = false;
            mWriteQueue.offer(STOP_SENTINEL);
            mZlibInflater.end();
            closeSocketQuietly();
            mListener.onDisconnected(disconnectError);
        }
    }

    private void performHandshake() throws IOException {
        byte[] verBytes = new byte[12];
        mIn.readFully(verBytes);
        String serverVer = new String(verBytes, StandardCharsets.US_ASCII);
        if (!serverVer.startsWith("RFB ")) {
            throw new IOException("Invalid RFB server banner");
        }

        int minor = 8;
        try {
            minor = Integer.parseInt(serverVer.substring(8, 11));
        } catch (NumberFormatException ignored) {
        }

        String clientVer = minor >= 8 ? "RFB 003.008\n" : (minor == 7 ? "RFB 003.007\n" : "RFB 003.003\n");
        synchronized (mOutLock) {
            mOut.write(clientVer.getBytes(StandardCharsets.US_ASCII));
            mOut.flush();
        }

        if (minor >= 7) {
            int count = mIn.readUnsignedByte();
            if (count == 0) {
                throw new IOException(readReasonString());
            }
            byte[] types = new byte[count];
            mIn.readFully(types);
            boolean hasNone = false;
            for (byte t : types) {
                if ((t & 0xFF) == 1) {
                    hasNone = true;
                    break;
                }
            }
            if (!hasNone) {
                throw new IOException("VNC server requires authentication");
            }
            synchronized (mOutLock) {
                mOut.writeByte(1); // SecurityType: None
                mOut.flush();
            }
            if (minor >= 8) {
                int secResult = mIn.readInt();
                if (secResult != 0) {
                    throw new IOException("VNC security failed: " + readReasonString());
                }
            }
        } else {
            int secType = mIn.readInt();
            if (secType == 0) {
                throw new IOException(readReasonString());
            } else if (secType != 1) {
                throw new IOException("Unsupported legacy VNC security type: " + secType);
            }
        }

        // ClientInit (shared = 1)
        synchronized (mOutLock) {
            mOut.writeByte(1);
            mOut.flush();
        }

        // ServerInit
        mWidth = mIn.readUnsignedShort();
        mHeight = mIn.readUnsignedShort();
        byte[] serverPf = new byte[16];
        mIn.readFully(serverPf);
        int nameLen = mIn.readInt();
        String desktopName = "Linux Desktop";
        if (nameLen > 0 && nameLen < 4096) {
            byte[] nameBytes = new byte[nameLen];
            mIn.readFully(nameBytes);
            desktopName = new String(nameBytes, StandardCharsets.UTF_8);
        } else if (nameLen > 0) {
            skipBytesFully(nameLen);
        }

        allocateFramebuffer(mWidth, mHeight);
        mListener.onConnected(mWidth, mHeight, desktopName);
    }

    private String readReasonString() throws IOException {
        int len = mIn.readInt();
        if (len <= 0 || len > 4096) return "Connection rejected";
        byte[] bytes = new byte[len];
        mIn.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private void allocateFramebuffer(int w, int h) {
        if (w <= 0 || h <= 0) return;
        mWidth = w;
        mHeight = h;
        mPixels = new int[w * h];
        mRawRowBuf = new byte[w * 4];
    }

    private void sendSetPixelFormat32Bpp() throws IOException {
        synchronized (mOutLock) {
            mOut.writeByte(0); // SetPixelFormat
            mOut.writeByte(0);
            mOut.writeByte(0);
            mOut.writeByte(0);
            mOut.writeByte(32); // bits-per-pixel
            mOut.writeByte(24); // depth
            mOut.writeByte(0);  // little-endian
            mOut.writeByte(1);  // true-color
            mOut.writeShort(255); // red-max
            mOut.writeShort(255); // green-max
            mOut.writeShort(255); // blue-max
            mOut.writeByte(16); // red-shift
            mOut.writeByte(8);  // green-shift
            mOut.writeByte(0);  // blue-shift
            mOut.writeByte(0);
            mOut.writeByte(0);
            mOut.writeByte(0);
            mOut.flush();
        }
    }

    private void sendSetEncodings() throws IOException {
        int[] encodings = new int[]{
            ENCODING_COPYRECT,
            ENCODING_ZLIB,
            ENCODING_RAW,
            ENCODING_DESKTOP_SIZE
        };
        synchronized (mOutLock) {
            mOut.writeByte(2); // SetEncodings
            mOut.writeByte(0);
            mOut.writeShort(encodings.length);
            for (int enc : encodings) {
                mOut.writeInt(enc);
            }
            mOut.flush();
        }
    }

    private void enqueueFramebufferUpdateRequest(boolean incremental, int x, int y, int w, int h) {
        if (!mRunning || w <= 0 || h <= 0) return;
        byte[] pkt = new byte[10];
        pkt[0] = 3;
        pkt[1] = (byte) (incremental ? 1 : 0);
        pkt[2] = (byte) ((x >> 8) & 0xFF);
        pkt[3] = (byte) (x & 0xFF);
        pkt[4] = (byte) ((y >> 8) & 0xFF);
        pkt[5] = (byte) (y & 0xFF);
        pkt[6] = (byte) ((w >> 8) & 0xFF);
        pkt[7] = (byte) (w & 0xFF);
        pkt[8] = (byte) ((h >> 8) & 0xFF);
        pkt[9] = (byte) (h & 0xFF);
        mWriteQueue.offer(pkt);
    }

    public void sendPointerEvent(int buttonMask, int x, int y) {
        if (!mRunning || mWidth <= 0 || mHeight <= 0) return;
        final int cx = Math.max(0, Math.min(x, mWidth - 1));
        final int cy = Math.max(0, Math.min(y, mHeight - 1));
        byte[] pkt = new byte[6];
        pkt[0] = 5;
        pkt[1] = (byte) (buttonMask & 0xFF);
        pkt[2] = (byte) ((cx >> 8) & 0xFF);
        pkt[3] = (byte) (cx & 0xFF);
        pkt[4] = (byte) ((cy >> 8) & 0xFF);
        pkt[5] = (byte) (cy & 0xFF);
        mWriteQueue.offer(pkt);
    }

    public void sendKeyEvent(boolean down, int keySym) {
        if (!mRunning) return;
        byte[] pkt = new byte[8];
        pkt[0] = 4;
        pkt[1] = (byte) (down ? 1 : 0);
        pkt[2] = 0;
        pkt[3] = 0;
        pkt[4] = (byte) ((keySym >> 24) & 0xFF);
        pkt[5] = (byte) ((keySym >> 16) & 0xFF);
        pkt[6] = (byte) ((keySym >> 8) & 0xFF);
        pkt[7] = (byte) (keySym & 0xFF);
        mWriteQueue.offer(pkt);
    }

    public void sendClientCutText(@NonNull String text) {
        if (!mRunning) return;
        byte[] bytes = text.getBytes(StandardCharsets.ISO_8859_1);
        ByteArrayOutputStream baos = new ByteArrayOutputStream(8 + bytes.length);
        baos.write(6);
        baos.write(0);
        baos.write(0);
        baos.write(0);
        baos.write((bytes.length >> 24) & 0xFF);
        baos.write((bytes.length >> 16) & 0xFF);
        baos.write((bytes.length >> 8) & 0xFF);
        baos.write(bytes.length & 0xFF);
        baos.write(bytes, 0, bytes.length);
        mWriteQueue.offer(baos.toByteArray());
    }

    private void handleFramebufferUpdate() throws IOException, DataFormatException {
        mIn.readUnsignedByte(); // padding
        int numRects = mIn.readUnsignedShort();
        boolean updatedPixels = false;

        for (int i = 0; i < numRects; i++) {
            int rx = mIn.readUnsignedShort();
            int ry = mIn.readUnsignedShort();
            int rw = mIn.readUnsignedShort();
            int rh = mIn.readUnsignedShort();
            int encoding = mIn.readInt();

            switch (encoding) {
                case ENCODING_DESKTOP_SIZE:
                    allocateFramebuffer(rw, rh);
                    mListener.onFramebufferResized(rw, rh);
                    break;
                case ENCODING_RAW:
                    decodeRawRect(rx, ry, rw, rh);
                    updatedPixels = true;
                    break;
                case ENCODING_COPYRECT:
                    decodeCopyRect(rx, ry, rw, rh);
                    updatedPixels = true;
                    break;
                case ENCODING_ZLIB:
                    decodeZlibRect(rx, ry, rw, rh);
                    updatedPixels = true;
                    break;
                default:
                    throw new IOException("Unsupported encoding: " + encoding);
            }
        }

        if (updatedPixels && mWidth > 0 && mHeight > 0) {
            mListener.onFramebufferUpdated(mPixels, mWidth, mHeight);
        }
    }

    private void decodeRawRect(int rx, int ry, int rw, int rh) throws IOException {
        int rowBytes = rw * 4;
        if (mRawRowBuf.length < rowBytes) {
            mRawRowBuf = new byte[rowBytes];
        }
        for (int row = 0; row < rh; row++) {
            mIn.readFully(mRawRowBuf, 0, rowBytes);
            int dstY = ry + row;
            if (dstY >= mHeight) continue;
            int dstOffset = dstY * mWidth + rx;
            int maxCols = Math.min(rw, mWidth - rx);
            for (int col = 0; col < maxCols; col++) {
                int p = col * 4;
                mPixels[dstOffset + col] = (mRawRowBuf[p] & 0xFF)
                    | ((mRawRowBuf[p + 1] & 0xFF) << 8)
                    | ((mRawRowBuf[p + 2] & 0xFF) << 16)
                    | 0xFF000000;
            }
        }
    }

    private void decodeCopyRect(int rx, int ry, int rw, int rh) throws IOException {
        int srcX = mIn.readUnsignedShort();
        int srcY = mIn.readUnsignedShort();

        int copyW = Math.min(rw, Math.min(mWidth - rx, mWidth - srcX));
        int copyH = Math.min(rh, Math.min(mHeight - ry, mHeight - srcY));
        if (copyW <= 0 || copyH <= 0) return;

        if (ry > srcY) {
            for (int row = copyH - 1; row >= 0; row--) {
                System.arraycopy(mPixels, (srcY + row) * mWidth + srcX,
                    mPixels, (ry + row) * mWidth + rx, copyW);
            }
        } else {
            for (int row = 0; row < copyH; row++) {
                System.arraycopy(mPixels, (srcY + row) * mWidth + srcX,
                    mPixels, (ry + row) * mWidth + rx, copyW);
            }
        }
    }

    private void decodeZlibRect(int rx, int ry, int rw, int rh) throws IOException, DataFormatException {
        int compressedLen = mIn.readInt();
        if (compressedLen < 0 || compressedLen > 64 * 1024 * 1024) {
            throw new IOException("Invalid zlib rect length: " + compressedLen);
        }
        if (mZlibInBuf.length < compressedLen) {
            mZlibInBuf = new byte[compressedLen];
        }
        mIn.readFully(mZlibInBuf, 0, compressedLen);

        mZlibInflater.setInput(mZlibInBuf, 0, compressedLen);
        int rowBytes = rw * 4;
        if (mRawRowBuf.length < rowBytes) {
            mRawRowBuf = new byte[rowBytes];
        }

        for (int row = 0; row < rh; row++) {
            int filled = 0;
            while (filled < rowBytes) {
                int n = mZlibInflater.inflate(mRawRowBuf, filled, rowBytes - filled);
                if (n == 0) {
                    if (mZlibInflater.needsInput() || mZlibInflater.finished()) {
                        throw new EOFException("Unexpected end of zlib stream");
                    }
                    break;
                }
                filled += n;
            }
            int dstY = ry + row;
            if (dstY >= mHeight) continue;
            int dstOffset = dstY * mWidth + rx;
            int maxCols = Math.min(rw, mWidth - rx);
            for (int col = 0; col < maxCols; col++) {
                int p = col * 4;
                mPixels[dstOffset + col] = (mRawRowBuf[p] & 0xFF)
                    | ((mRawRowBuf[p + 1] & 0xFF) << 8)
                    | ((mRawRowBuf[p + 2] & 0xFF) << 16)
                    | 0xFF000000;
            }
        }
    }

    private void skipSetColorMapEntries() throws IOException {
        mIn.readUnsignedByte(); // padding
        mIn.readUnsignedShort(); // first color
        int numColors = mIn.readUnsignedShort();
        skipBytesFully(numColors * 6L);
    }

    private void handleServerCutText() throws IOException {
        mIn.readUnsignedByte();
        mIn.readUnsignedShort();
        int len = mIn.readInt();
        if (len > 0 && len < 262144) {
            byte[] bytes = new byte[len];
            mIn.readFully(bytes);
            mListener.onServerClipboard(new String(bytes, StandardCharsets.ISO_8859_1));
        } else if (len > 0) {
            skipBytesFully(len);
        }
    }

    private void skipBytesFully(long count) throws IOException {
        long remaining = count;
        while (remaining > 0) {
            long skipped = mIn.skip(remaining);
            if (skipped <= 0) {
                if (mIn.read() < 0) throw new EOFException();
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }

    private void closeSocketQuietly() {
        if (mSocket != null) {
            try {
                mSocket.close();
            } catch (IOException ignored) {
            }
            mSocket = null;
        }
    }
}
