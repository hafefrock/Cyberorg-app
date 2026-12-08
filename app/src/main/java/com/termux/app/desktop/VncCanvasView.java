package com.termux.app.desktop;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Interactive framebuffer canvas for rendering {@link VncClient} pixels and forwarding
 * touch, trackpad, pinch-zoom/pan, and soft/hardware keyboard input.
 */
public class VncCanvasView extends View {

    public interface ModifierListener {
        void onModifiersChanged(boolean ctrl, boolean alt, boolean superKey);
    }

    private static final int KEYSYM_BACKSPACE = 0xff08;
    private static final int KEYSYM_TAB = 0xff09;
    private static final int KEYSYM_RETURN = 0xff0d;
    private static final int KEYSYM_ESCAPE = 0xff1b;
    private static final int KEYSYM_DELETE = 0xffff;
    private static final int KEYSYM_HOME = 0xff50;
    private static final int KEYSYM_LEFT = 0xff51;
    private static final int KEYSYM_UP = 0xff52;
    private static final int KEYSYM_RIGHT = 0xff53;
    private static final int KEYSYM_DOWN = 0xff54;
    private static final int KEYSYM_PAGE_UP = 0xff55;
    private static final int KEYSYM_PAGE_DOWN = 0xff56;
    private static final int KEYSYM_END = 0xff57;
    private static final int KEYSYM_CTRL_L = 0xffe3;
    private static final int KEYSYM_ALT_L = 0xffe9;
    private static final int KEYSYM_SUPER_L = 0xffeb;

    private final Paint mBitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint mCursorFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCursorStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mDrawMatrix = new Matrix();
    private final Matrix mInverseMatrix = new Matrix();
    private final float[] mPointBuf = new float[2];

    private final Object mBitmapLock = new Object();
    private Bitmap mBitmap;
    private int mFbWidth = 0;
    private int mFbHeight = 0;

    private float mUserZoom = 1.0f;
    private float mPanX = 0f;
    private float mPanY = 0f;

    private boolean mTrackpadMode = false;
    private float mCursorX = 0f;
    private float mCursorY = 0f;

    private boolean mCtrlSticky = false;
    private boolean mAltSticky = false;
    private boolean mSuperSticky = false;

    private VncClient mVncClient;
    private ModifierListener mModifierListener;

    private final ScaleGestureDetector mScaleDetector;
    private boolean mMultiTouchActive = false;
    private boolean mHadZoomOrPanDuringGesture = false;
    private float mLastMultiFocusX = 0f;
    private float mLastMultiFocusY = 0f;
    private long mTwoFingerDownTime = 0L;

    private float mDownX = 0f;
    private float mDownY = 0f;
    private float mLastTouchX = 0f;
    private float mLastTouchY = 0f;
    private boolean mMovedBeyondTap = false;
    private boolean mLongPressTriggered = false;
    private boolean mLeftButtonDown = false;
    private final Runnable mLongPressRunnable = this::triggerLongPressAction;

    public VncCanvasView(Context context) {
        this(context, null);
    }

    public VncCanvasView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public VncCanvasView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setFocusable(true);
        setFocusableInTouchMode(true);

        mCursorFillPaint.setColor(Color.WHITE);
        mCursorFillPaint.setStyle(Paint.Style.FILL);
        mCursorStrokePaint.setColor(Color.BLACK);
        mCursorStrokePaint.setStyle(Paint.Style.STROKE);
        mCursorStrokePaint.setStrokeWidth(3f);

        mScaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(@NonNull ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                float prevZoom = mUserZoom;
                mUserZoom = Math.max(1.0f, Math.min(4.0f, mUserZoom * factor));
                if (Math.abs(mUserZoom - prevZoom) > 0.005f) {
                    mHadZoomOrPanDuringGesture = true;
                }
                clampPan();
                invalidate();
                return true;
            }
        });
    }

    public void setVncClient(@Nullable VncClient client) {
        mVncClient = client;
    }

    public void setModifierListener(@Nullable ModifierListener listener) {
        mModifierListener = listener;
    }

    public void setTrackpadMode(boolean trackpadMode) {
        mTrackpadMode = trackpadMode;
        invalidate();
    }

    public boolean isTrackpadMode() {
        return mTrackpadMode;
    }

    public void resetZoomAndPan() {
        mUserZoom = 1.0f;
        mPanX = 0f;
        mPanY = 0f;
        invalidate();
    }

    public void toggleCtrlSticky() {
        mCtrlSticky = !mCtrlSticky;
        notifyModifiers();
    }

    public void toggleAltSticky() {
        mAltSticky = !mAltSticky;
        notifyModifiers();
    }

    public void toggleSuperSticky() {
        mSuperSticky = !mSuperSticky;
        notifyModifiers();
    }

    private void notifyModifiers() {
        if (mModifierListener != null) {
            mModifierListener.onModifiersChanged(mCtrlSticky, mAltSticky, mSuperSticky);
        }
    }

    public void updateFramebuffer(@NonNull int[] pixels, int width, int height) {
        if (width <= 0 || height <= 0 || pixels.length < width * height) return;
        synchronized (mBitmapLock) {
            if (mBitmap == null || mFbWidth != width || mFbHeight != height) {
                if (mBitmap != null) mBitmap.recycle();
                mBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                boolean firstInit = (mFbWidth == 0 || mFbHeight == 0);
                mFbWidth = width;
                mFbHeight = height;
                if (firstInit) {
                    mCursorX = width / 2f;
                    mCursorY = height / 2f;
                } else {
                    mCursorX = Math.max(0, Math.min(mCursorX, width - 1));
                    mCursorY = Math.max(0, Math.min(mCursorY, height - 1));
                }
            }
            mBitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        }
        postInvalidate();
    }

    public void onFramebufferResized(int width, int height) {
        if (width <= 0 || height <= 0) return;
        synchronized (mBitmapLock) {
            if (mBitmap != null) mBitmap.recycle();
            mBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            mFbWidth = width;
            mFbHeight = height;
            mCursorX = Math.max(0, Math.min(mCursorX, width - 1));
            mCursorY = Math.max(0, Math.min(mCursorY, height - 1));
        }
        post(this::resetZoomAndPan);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.BLACK);

        synchronized (mBitmapLock) {
            if (mBitmap == null || mFbWidth <= 0 || mFbHeight <= 0) return;
            updateTransformMatrix();
            canvas.drawBitmap(mBitmap, mDrawMatrix, mBitmapPaint);

            if (mTrackpadMode) {
                mPointBuf[0] = mCursorX;
                mPointBuf[1] = mCursorY;
                mDrawMatrix.mapPoints(mPointBuf);
                drawCursorArrow(canvas, mPointBuf[0], mPointBuf[1]);
            }
        }
    }

    private void drawCursorArrow(@NonNull Canvas canvas, float x, float y) {
        Path arrow = new Path();
        arrow.moveTo(x, y);
        arrow.lineTo(x, y + 32f);
        arrow.lineTo(x + 9f, y + 24f);
        arrow.lineTo(x + 15f, y + 36f);
        arrow.lineTo(x + 20f, y + 33f);
        arrow.lineTo(x + 14f, y + 21f);
        arrow.lineTo(x + 24f, y + 21f);
        arrow.close();
        canvas.drawPath(arrow, mCursorFillPaint);
        canvas.drawPath(arrow, mCursorStrokePaint);
    }

    private float getBaseFitScale() {
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0 || mFbWidth <= 0 || mFbHeight <= 0) return 1f;
        return Math.min((float) vw / mFbWidth, (float) vh / mFbHeight);
    }

    private void clampPan() {
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0 || mFbWidth <= 0 || mFbHeight <= 0) return;
        float totalScale = getBaseFitScale() * mUserZoom;
        float scaledW = mFbWidth * totalScale;
        float scaledH = mFbHeight * totalScale;
        float maxPanX = Math.max(0f, (scaledW - vw) / 2f);
        float maxPanY = Math.max(0f, (scaledH - vh) / 2f);
        mPanX = Math.max(-maxPanX, Math.min(maxPanX, mPanX));
        mPanY = Math.max(-maxPanY, Math.min(maxPanY, mPanY));
    }

    private void updateTransformMatrix() {
        int vw = getWidth();
        int vh = getHeight();
        float totalScale = getBaseFitScale() * mUserZoom;
        clampPan();
        float scaledW = mFbWidth * totalScale;
        float scaledH = mFbHeight * totalScale;
        float tx = (vw - scaledW) / 2f + mPanX;
        float ty = (vh - scaledH) / 2f + mPanY;

        mDrawMatrix.reset();
        mDrawMatrix.postScale(totalScale, totalScale);
        mDrawMatrix.postTranslate(tx, ty);
        mDrawMatrix.invert(mInverseMatrix);
    }

    private int[] mapScreenToFb(float sx, float sy) {
        if (mFbWidth <= 0 || mFbHeight <= 0) return new int[]{0, 0};
        updateTransformMatrix();
        mPointBuf[0] = sx;
        mPointBuf[1] = sy;
        mInverseMatrix.mapPoints(mPointBuf);
        int fx = Math.max(0, Math.min(mFbWidth - 1, Math.round(mPointBuf[0])));
        int fy = Math.max(0, Math.min(mFbHeight - 1, Math.round(mPointBuf[1])));
        return new int[]{fx, fy};
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mFbWidth <= 0 || mFbHeight <= 0) return false;
        mScaleDetector.onTouchEvent(event);

        int action = event.getActionMasked();
        int pointerCount = event.getPointerCount();

        if (pointerCount >= 2) {
            removeCallbacks(mLongPressRunnable);
            if (!mMultiTouchActive) {
                mMultiTouchActive = true;
                mHadZoomOrPanDuringGesture = false;
                mTwoFingerDownTime = System.currentTimeMillis();
                releaseLeftButtonIfHeld();
                mLastMultiFocusX = (event.getX(0) + event.getX(1)) / 2f;
                mLastMultiFocusY = (event.getY(0) + event.getY(1)) / 2f;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float focusX = (event.getX(0) + event.getX(1)) / 2f;
                float focusY = (event.getY(0) + event.getY(1)) / 2f;
                float dx = focusX - mLastMultiFocusX;
                float dy = focusY - mLastMultiFocusY;
                if (Math.hypot(dx, dy) > 8f) {
                    mHadZoomOrPanDuringGesture = true;
                    if (mUserZoom > 1.02f) {
                        mPanX += dx;
                        mPanY += dy;
                        clampPan();
                        invalidate();
                    } else if (Math.abs(dy) > 16f && mVncClient != null) {
                        // Two-finger vertical scroll when at 1x zoom
                        int btn = dy > 0 ? 8 : 16;
                        int cx = mTrackpadMode ? Math.round(mCursorX) : mapScreenToFb(focusX, focusY)[0];
                        int cy = mTrackpadMode ? Math.round(mCursorY) : mapScreenToFb(focusX, focusY)[1];
                        mVncClient.sendPointerEvent(btn, cx, cy);
                        mVncClient.sendPointerEvent(0, cx, cy);
                        mLastMultiFocusY = focusY;
                    }
                    if (mUserZoom > 1.02f) {
                        mLastMultiFocusX = focusX;
                        mLastMultiFocusY = focusY;
                    }
                }
            }
            if (action == MotionEvent.ACTION_POINTER_UP && pointerCount == 2) {
                long elapsed = System.currentTimeMillis() - mTwoFingerDownTime;
                if (!mHadZoomOrPanDuringGesture && elapsed < 320 && mVncClient != null) {
                    int[] target = mTrackpadMode
                        ? new int[]{Math.round(mCursorX), Math.round(mCursorY)}
                        : mapScreenToFb(mLastMultiFocusX, mLastMultiFocusY);
                    mVncClient.sendPointerEvent(4, target[0], target[1]);
                    mVncClient.sendPointerEvent(0, target[0], target[1]);
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                }
            }
            return true;
        }

        if (mMultiTouchActive) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                mMultiTouchActive = false;
            }
            return true;
        }

        float x = event.getX();
        float y = event.getY();

        if (mTrackpadMode) {
            handleTrackpadTouch(action, x, y);
        } else {
            handleDirectTouch(action, x, y);
        }
        return true;
    }

    private void handleDirectTouch(int action, float x, float y) {
        int[] fb = mapScreenToFb(x, y);
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mDownX = x;
                mDownY = y;
                mLastTouchX = x;
                mLastTouchY = y;
                mMovedBeyondTap = false;
                mLongPressTriggered = false;
                mCursorX = fb[0];
                mCursorY = fb[1];
                if (mVncClient != null) {
                    mVncClient.sendPointerEvent(1, fb[0], fb[1]);
                    mLeftButtonDown = true;
                }
                postDelayed(mLongPressRunnable, 480);
                break;

            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - mDownX, y - mDownY) > 14f) {
                    mMovedBeyondTap = true;
                    removeCallbacks(mLongPressRunnable);
                }
                if (!mLongPressTriggered && mVncClient != null) {
                    mCursorX = fb[0];
                    mCursorY = fb[1];
                    mVncClient.sendPointerEvent(mLeftButtonDown ? 1 : 0, fb[0], fb[1]);
                }
                mLastTouchX = x;
                mLastTouchY = y;
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mLongPressRunnable);
                if (!mLongPressTriggered && mVncClient != null) {
                    mVncClient.sendPointerEvent(0, fb[0], fb[1]);
                }
                mLeftButtonDown = false;
                break;
        }
    }

    private void handleTrackpadTouch(int action, float x, float y) {
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mDownX = x;
                mDownY = y;
                mLastTouchX = x;
                mLastTouchY = y;
                mMovedBeyondTap = false;
                mLongPressTriggered = false;
                postDelayed(mLongPressRunnable, 420);
                break;

            case MotionEvent.ACTION_MOVE:
                float totalScale = Math.max(0.25f, getBaseFitScale() * mUserZoom);
                float dx = (x - mLastTouchX) * 1.4f / totalScale;
                float dy = (y - mLastTouchY) * 1.4f / totalScale;
                if (Math.hypot(x - mDownX, y - mDownY) > 10f) {
                    mMovedBeyondTap = true;
                    removeCallbacks(mLongPressRunnable);
                }
                mCursorX = Math.max(0, Math.min(mFbWidth - 1, mCursorX + dx));
                mCursorY = Math.max(0, Math.min(mFbHeight - 1, mCursorY + dy));
                if (mVncClient != null) {
                    mVncClient.sendPointerEvent(mLeftButtonDown ? 1 : 0, Math.round(mCursorX), Math.round(mCursorY));
                }
                mLastTouchX = x;
                mLastTouchY = y;
                invalidate();
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mLongPressRunnable);
                int cx = Math.round(mCursorX);
                int cy = Math.round(mCursorY);
                if (mLeftButtonDown && mVncClient != null) {
                    mVncClient.sendPointerEvent(0, cx, cy);
                    mLeftButtonDown = false;
                } else if (!mMovedBeyondTap && !mLongPressTriggered && action == MotionEvent.ACTION_UP && mVncClient != null) {
                    mVncClient.sendPointerEvent(1, cx, cy);
                    mVncClient.sendPointerEvent(0, cx, cy);
                }
                break;
        }
    }

    private void triggerLongPressAction() {
        if (mMovedBeyondTap || mMultiTouchActive || mVncClient == null) return;
        mLongPressTriggered = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        int cx = Math.round(mCursorX);
        int cy = Math.round(mCursorY);

        if (mTrackpadMode) {
            // In trackpad mode, long-press enters drag lock until finger lifts
            mLeftButtonDown = true;
            mVncClient.sendPointerEvent(1, cx, cy);
        } else {
            // In direct mode, long-press sends right click
            if (mLeftButtonDown) {
                mVncClient.sendPointerEvent(0, cx, cy);
                mLeftButtonDown = false;
            }
            mVncClient.sendPointerEvent(4, cx, cy);
            mVncClient.sendPointerEvent(0, cx, cy);
        }
    }

    private void releaseLeftButtonIfHeld() {
        if (mLeftButtonDown && mVncClient != null) {
            mVncClient.sendPointerEvent(0, Math.round(mCursorX), Math.round(mCursorY));
            mLeftButtonDown = false;
        }
    }

    public void sendRightClickAtCursor() {
        if (mVncClient == null) return;
        int cx = Math.round(mCursorX);
        int cy = Math.round(mCursorY);
        mVncClient.sendPointerEvent(4, cx, cy);
        mVncClient.sendPointerEvent(0, cx, cy);
    }

    public void sendKeySymTap(int keySym) {
        if (mVncClient == null) return;
        sendWithActiveModifiers(keySym);
    }

    public void sendKeyCombo(int... keySyms) {
        if (mVncClient == null || keySyms.length == 0) return;
        for (int ks : keySyms) {
            mVncClient.sendKeyEvent(true, ks);
        }
        for (int i = keySyms.length - 1; i >= 0; i--) {
            mVncClient.sendKeyEvent(false, keySyms[i]);
        }
    }

    private void sendWithActiveModifiers(int keySym) {
        if (mVncClient == null) return;
        boolean ctrl = mCtrlSticky;
        boolean alt = mAltSticky;
        boolean sup = mSuperSticky;

        if (ctrl) mVncClient.sendKeyEvent(true, KEYSYM_CTRL_L);
        if (alt) mVncClient.sendKeyEvent(true, KEYSYM_ALT_L);
        if (sup) mVncClient.sendKeyEvent(true, KEYSYM_SUPER_L);

        mVncClient.sendKeyEvent(true, keySym);
        mVncClient.sendKeyEvent(false, keySym);

        if (sup) mVncClient.sendKeyEvent(false, KEYSYM_SUPER_L);
        if (alt) mVncClient.sendKeyEvent(false, KEYSYM_ALT_L);
        if (ctrl) mVncClient.sendKeyEvent(false, KEYSYM_CTRL_L);

        if (ctrl || alt || sup) {
            mCtrlSticky = false;
            mAltSticky = false;
            mSuperSticky = false;
            post(this::notifyModifiers);
        }
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_NONE;
        return new BaseInputConnection(this, false) {
            @Override
            public boolean commitText(CharSequence text, int newCursorPosition) {
                if (text != null) {
                    sendUnicodeText(text);
                }
                return true;
            }

            @Override
            public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                for (int i = 0; i < beforeLength; i++) {
                    sendWithActiveModifiers(KEYSYM_BACKSPACE);
                }
                return true;
            }

            @Override
            public boolean sendKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    handleAndroidKeyDown(event);
                }
                return true;
            }
        };
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (handleAndroidKeyDown(event)) return true;
        return super.onKeyDown(keyCode, event);
    }

    private boolean handleAndroidKeyDown(@NonNull KeyEvent event) {
        if (mVncClient == null) return false;
        int keyCode = event.getKeyCode();
        int mapped = mapAndroidKeyCode(keyCode);
        if (mapped != 0) {
            sendWithActiveModifiers(mapped);
            return true;
        }
        int unicode = event.getUnicodeChar();
        if (unicode > 0) {
            sendWithActiveModifiers(unicodeToKeySym(unicode));
            return true;
        }
        return false;
    }

    private void sendUnicodeText(@NonNull CharSequence text) {
        int len = text.length();
        int i = 0;
        while (i < len) {
            int cp = Character.codePointAt(text, i);
            i += Character.charCount(cp);
            if (cp == '\n') {
                sendWithActiveModifiers(KEYSYM_RETURN);
            } else if (cp == '\t') {
                sendWithActiveModifiers(KEYSYM_TAB);
            } else {
                sendWithActiveModifiers(unicodeToKeySym(cp));
            }
        }
    }

    private int unicodeToKeySym(int codePoint) {
        if (codePoint >= 0x20 && codePoint <= 0x7e) {
            return codePoint;
        }
        return 0x01000000 | codePoint;
    }

    private int mapAndroidKeyCode(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                return KEYSYM_RETURN;
            case KeyEvent.KEYCODE_DEL:
                return KEYSYM_BACKSPACE;
            case KeyEvent.KEYCODE_FORWARD_DEL:
                return KEYSYM_DELETE;
            case KeyEvent.KEYCODE_TAB:
                return KEYSYM_TAB;
            case KeyEvent.KEYCODE_ESCAPE:
                return KEYSYM_ESCAPE;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return KEYSYM_LEFT;
            case KeyEvent.KEYCODE_DPAD_UP:
                return KEYSYM_UP;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return KEYSYM_RIGHT;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return KEYSYM_DOWN;
            case KeyEvent.KEYCODE_MOVE_HOME:
                return KEYSYM_HOME;
            case KeyEvent.KEYCODE_MOVE_END:
                return KEYSYM_END;
            case KeyEvent.KEYCODE_PAGE_UP:
                return KEYSYM_PAGE_UP;
            case KeyEvent.KEYCODE_PAGE_DOWN:
                return KEYSYM_PAGE_DOWN;
            default:
                if (keyCode >= KeyEvent.KEYCODE_F1 && keyCode <= KeyEvent.KEYCODE_F12) {
                    return 0xffbe + (keyCode - KeyEvent.KEYCODE_F1);
                }
                return 0;
        }
    }
}
