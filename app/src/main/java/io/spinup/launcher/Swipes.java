package io.spinup.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

/** Taps, double taps, long presses and swipes on one view. */
class Swipes implements View.OnTouchListener {
    private static final int THRESHOLD = 100;
    private final GestureDetector detector;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final boolean extraHold;
    private View view;

    private final Runnable held = new Runnable() {
        @Override public void run() { longPress(view); }
    };

    /** extraHold makes a long press wait another half second. */
    Swipes(Context c, boolean extraHold) {
        this.extraHold = extraHold;
        detector = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onSingleTapUp(MotionEvent e) {
                tap(view);
                return false;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                doubleTap();
                return false;
            }

            @Override public void onLongPress(MotionEvent e) {
                if (Swipes.this.extraHold) handler.postDelayed(held, 500);
                else longPress(view);
            }

            @Override public boolean onFling(MotionEvent from, MotionEvent to, float vx, float vy) {
                if (from == null || to == null) return false;
                float dx = to.getX() - from.getX(), dy = to.getY() - from.getY();
                boolean across = Math.abs(dx) > Math.abs(dy);
                if (Math.abs(across ? dx : dy) > THRESHOLD && Math.abs(across ? vx : vy) > THRESHOLD) {
                    swipe(across ? (dx > 0 ? "SWIPE_RIGHT" : "SWIPE_LEFT") : (dy < 0 ? "SWIPE_UP" : "SWIPE_DOWN"));
                }
                return false;
            }
        });
    }

    @Override public boolean onTouch(View v, MotionEvent e) {
        view = v;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) v.setPressed(true);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            v.setPressed(false);
            handler.removeCallbacks(held);
        }
        return detector.onTouchEvent(e);
    }

    void tap(View v) {}
    void doubleTap() {}
    void longPress(View v) {}
    void swipe(String slot) {}
}
