package com.termux.app.desktop;

import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.OverScroller;

import androidx.annotation.Nullable;

import me.phie.tawc.compositor.NativeBridge;

/**
 * Gestur gaya Android yang diterjemahkan ke mouse:
 * ketuk = klik, geser = gulir (dengan luncuran), tekan lama = klik kanan,
 * tekan lama lalu geser = tarik, cubit = zoom (Ctrl + roda).
 */
final class TouchGestures {

    interface Host {
        /** Jendela yang sedang ditampilkan, atau null kalau belum ada. */
        @Nullable String windowId();
        void ctrl(boolean down);
    }

    private static final int KIND_MOTION = 0;
    private static final int KIND_BUTTON = 1;
    private static final int KIND_AXIS = 2;
    private static final float ZOOM_STEP = 1.25f;
    /** Jarak geser (dp) untuk satu takik roda mouse; makin besar makin lambat. */
    private static final float SCROLL_STEP_DP = 56;
    /** Jari bergoyang sedikit saat mengetuk, jadi ambang geser dibuat lebih longgar dari bawaan. */
    private static final float SLOP_FACTOR = 2f;
    /** Bagian kecepatan jari yang diteruskan ke luncuran. */
    private static final float FLING_FACTOR = 0.5f;

    private enum State { IDLE, PRESSED, SCROLL, HELD, DRAG, PINCH }

    private final View mView;
    private final Host mHost;
    private final float mSlop;
    private final int mMinFling;
    private final int mMaxFling;
    /** Jarak geser (piksel layar) untuk satu takik roda mouse. */
    private final float mScrollStep;
    private final OverScroller mScroller;

    private State mState = State.IDLE;
    private VelocityTracker mVelocity;
    private float mDownX;
    private float mDownY;
    private float mLastX;
    private float mLastY;
    private float mPinchDistance;
    private int mFlingX;
    private int mFlingY;

    private final Runnable mLongPress;
    private final Runnable mFling = new Runnable() {
        @Override
        public void run() {
            if (!mScroller.computeScrollOffset()) return;
            scroll(mScroller.getCurrX() - mFlingX, mScroller.getCurrY() - mFlingY);
            mFlingX = mScroller.getCurrX();
            mFlingY = mScroller.getCurrY();
            mView.postOnAnimation(this);
        }
    };

    TouchGestures(View view, Host host) {
        mView = view;
        mHost = host;
        ViewConfiguration config = ViewConfiguration.get(view.getContext());
        mSlop = config.getScaledTouchSlop() * SLOP_FACTOR;
        mMinFling = config.getScaledMinimumFlingVelocity() * 4;
        mMaxFling = config.getScaledMaximumFlingVelocity();
        mScrollStep = SCROLL_STEP_DP * view.getResources().getDisplayMetrics().density;
        mScroller = new OverScroller(view.getContext());
        mLongPress = () -> {
            if (mState != State.PRESSED) return;
            mState = State.HELD;
            mView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        };
    }

    void onTouch(MotionEvent event) {
        if (mVelocity != null) mVelocity.addMovement(event);
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancel();
                mState = State.PRESSED;
                mDownX = mLastX = x;
                mDownY = mLastY = y;
                mVelocity = VelocityTracker.obtain();
                mVelocity.addMovement(event);
                motion(x, y);
                mView.postDelayed(mLongPress, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (mState == State.PRESSED || mState == State.SCROLL) {
                    mView.removeCallbacks(mLongPress);
                    mState = State.PINCH;
                    mPinchDistance = distance(event);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                move(event, x, y);
                break;
            case MotionEvent.ACTION_UP:
                up();
                break;
            case MotionEvent.ACTION_CANCEL:
                cancel();
                break;
            default:
                break;
        }
    }

    private void move(MotionEvent event, float x, float y) {
        boolean moved = Math.hypot(x - mDownX, y - mDownY) > mSlop;
        if (mState == State.PINCH) {
            if (event.getPointerCount() < 2 || mPinchDistance <= 0) return;
            float distance = distance(event);
            float ratio = distance / mPinchDistance;
            if (ratio > ZOOM_STEP || ratio < 1 / ZOOM_STEP) {
                zoom(ratio > 1 ? 1 : -1);
                mPinchDistance = distance;
            }
            return;
        }
        if (mState == State.PRESSED && moved) {
            mView.removeCallbacks(mLongPress);
            mState = State.SCROLL;
            // Mulai dari sini supaya isi tidak melompat sejauh ambang geser.
            mLastX = x;
            mLastY = y;
        } else if (mState == State.HELD && moved) {
            motion(mDownX, mDownY);
            button(MotionEvent.BUTTON_PRIMARY, true);
            mState = State.DRAG;
        }
        if (mState == State.SCROLL) {
            scroll(x - mLastX, y - mLastY);
            mLastX = x;
            mLastY = y;
        } else if (mState == State.DRAG) {
            motion(x, y);
        }
    }

    private void up() {
        mView.removeCallbacks(mLongPress);
        if (mState == State.PRESSED) {
            click(MotionEvent.BUTTON_PRIMARY);
        } else if (mState == State.HELD) {
            click(MotionEvent.BUTTON_SECONDARY);
        } else if (mState == State.DRAG) {
            button(MotionEvent.BUTTON_PRIMARY, false);
        } else if (mState == State.SCROLL && mVelocity != null) {
            mVelocity.computeCurrentVelocity(1000, mMaxFling);
            float vx = mVelocity.getXVelocity();
            float vy = mVelocity.getYVelocity();
            if (Math.hypot(vx, vy) > mMinFling) {
                mFlingX = 0;
                mFlingY = 0;
                mScroller.fling(0, 0, (int) (vx * FLING_FACTOR), (int) (vy * FLING_FACTOR),
                    Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE);
                mView.postOnAnimation(mFling);
            }
        }
        mState = State.IDLE;
        recycle();
    }

    /** Menghentikan luncuran dan melepas tombol yang masih tertahan. */
    void cancel() {
        mView.removeCallbacks(mLongPress);
        mView.removeCallbacks(mFling);
        mScroller.forceFinished(true);
        if (mState == State.DRAG) button(MotionEvent.BUTTON_PRIMARY, false);
        mState = State.IDLE;
        recycle();
    }

    private void recycle() {
        if (mVelocity != null) mVelocity.recycle();
        mVelocity = null;
    }

    private static float distance(MotionEvent event) {
        return (float) Math.hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1));
    }

    private void click(int button) {
        button(button, true);
        button(button, false);
    }

    private void zoom(int direction) {
        mHost.ctrl(true);
        send(KIND_AXIS, 0, 0, 0, false, direction, 0);
        mHost.ctrl(false);
    }

    private void motion(float x, float y) {
        send(KIND_MOTION, x, y, 0, false, 0, 0);
    }

    private void button(int button, boolean pressed) {
        send(KIND_BUTTON, 0, 0, button, pressed, 0, 0);
    }

    /** Isi mengikuti jari: geser ke bawah = gulir ke atas. */
    private void scroll(float dx, float dy) {
        if (dx != 0 || dy != 0) send(KIND_AXIS, 0, 0, 0, false, dy / mScrollStep, -dx / mScrollStep);
    }

    private void send(int kind, float x, float y, int button, boolean pressed, float vscroll, float hscroll) {
        String window = mHost.windowId();
        if (window == null) return;
        NativeBridge.nativeOnPointerEvent(window, kind, x, y, button, pressed, vscroll, hscroll,
            false, false, SystemClock.uptimeMillis());
    }
}
