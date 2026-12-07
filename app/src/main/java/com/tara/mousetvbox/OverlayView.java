package com.tara.mousetvbox;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen transparent layer. It draws the custom cursor, hides the system
 * arrow while the mouse is over it, and reports what the real mouse does.
 */
public class OverlayView extends View {

    public interface Listener {
        void onMouseMove(float x, float y);
        void onMouseScroll(float x, float y, float vertical, float horizontal);
        void onMouseClick(float x, float y, long durationMs);
        void onMouseDrag(List<float[]> points, long durationMs);
        void onMouseBack();
        void onMouseHome();
        /** One of our own taps landed on this layer instead of the app (it will be resent). */
        void onInjectedTouchCaught();
    }

    private Listener listener;

    private Bitmap cursor;
    private float hotX, hotY;
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private float cx = -1f, cy = -1f;   // screen coordinates
    private boolean cursorVisible;
    private final int[] loc = new int[2];

    // click ripple
    private final Paint fxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float fxX, fxY, fxProgress = -1f;
    private int fxColor = 0xFF00E5FF;
    private ValueAnimator fxAnim;

    private final PointerIcon nullIcon;
    private PointerIcon currentIcon;
    private boolean drawCursor = true;
    private boolean ignoreFingers;
    private final float slop;

    // button tracking
    private final List<float[]> pts = new ArrayList<>();
    private long downTime;
    private float downX, downY;
    private boolean tracking, moved, touchSecondary, touchTertiary, secPressed, terPressed;

    public OverlayView(Context c) {
        super(c);
        nullIcon = PointerIcon.getSystemIcon(c, PointerIcon.TYPE_NULL);
        currentIcon = nullIcon;
        setPointerIcon(nullIcon);
        fxPaint.setStyle(Paint.Style.STROKE);
        slop = 10f * c.getResources().getDisplayMetrics().density;
    }

    public void setListener(Listener l) { listener = l; }

    public void setCursor(Bitmap b, float hx, float hy, int alpha) {
        cursor = b;
        hotX = hx;
        hotY = hy;
        bmpPaint.setAlpha(alpha);
        invalidate();
    }

    public void setFxColor(int color) { fxColor = color; }

    /** Swap only the picture (animation step). */
    public void setCursorBitmap(Bitmap b) {
        cursor = b;
        if (drawCursor) invalidate();
    }

    /**
     * Native mode: the system pointer itself becomes our cursor while it is over this
     * layer. Passing null hides the system pointer (we draw the cursor ourselves).
     */
    public void setNativeIcon(PointerIcon icon) {
        currentIcon = icon != null ? icon : nullIcon;
        refreshPointerIcon();
    }

    /** Asks the system to re-apply our pointer right now (no need to move the mouse). */
    public void refreshPointerIcon() {
        try {
            setPointerIcon(currentIcon);
        } catch (RuntimeException ignored) { }
    }

    public void setDrawCursor(boolean draw) {
        if (drawCursor != draw) {
            drawCursor = draw;
            invalidate();
        }
    }

    /** While our own taps are being sent, finger touches landing here are ours: ignore them. */
    public void setIgnoreFingers(boolean ignore) { ignoreFingers = ignore; }

    public void setCursorVisible(boolean v) {
        if (cursorVisible != v) {
            cursorVisible = v;
            invalidate();
        }
    }

    public boolean hasPosition() { return cx >= 0 && cy >= 0; }
    public float getCursorX() { return cx; }
    public float getCursorY() { return cy; }

    public void setCursorPos(float x, float y) {
        cx = x;
        cy = y;
        invalidate();
    }

    public void showClick(float x, float y) {
        fxX = x;
        fxY = y;
        if (fxAnim != null) fxAnim.cancel();
        fxAnim = ValueAnimator.ofFloat(0f, 1f);
        fxAnim.setDuration(350);
        fxAnim.addUpdateListener(a -> {
            fxProgress = (float) a.getAnimatedValue();
            invalidate();
        });
        fxAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                fxProgress = -1f;
                invalidate();
            }
        });
        fxAnim.start();
    }

    @Override
    public PointerIcon onResolvePointerIcon(MotionEvent event, int pointerIndex) {
        return currentIcon;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        getLocationOnScreen(loc);
        if (fxProgress >= 0f) {
            float d = getResources().getDisplayMetrics().density;
            fxPaint.setColor(fxColor);
            fxPaint.setStrokeWidth(3f * d);
            fxPaint.setAlpha(Math.round((1f - fxProgress) * 255));
            canvas.drawCircle(fxX - loc[0], fxY - loc[1], d * (6f + 26f * fxProgress), fxPaint);
        }
        if (drawCursor && cursorVisible && cursor != null && hasPosition()) {
            canvas.drawBitmap(cursor, cx - loc[0] - hotX, cy - loc[1] - hotY, bmpPaint);
        }
    }

    private float sx(MotionEvent e) { getLocationOnScreen(loc); return e.getX() + loc[0]; }
    private float sy(MotionEvent e) { return e.getY() + loc[1]; }

    @Override
    public boolean onHoverEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_HOVER_MOVE || a == MotionEvent.ACTION_HOVER_ENTER) {
            float x = sx(e), y = sy(e);
            setCursorPos(x, y);
            if (listener != null) listener.onMouseMove(x, y);
        }
        return true;
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_SCROLL && e.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) {
            float v = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
            float h = e.getAxisValue(MotionEvent.AXIS_HSCROLL);
            if (listener != null && (v != 0f || h != 0f)) listener.onMouseScroll(sx(e), sy(e), v, h);
            return true;
        }
        if (a == MotionEvent.ACTION_BUTTON_PRESS) {
            int b = e.getActionButton();
            if (b == MotionEvent.BUTTON_SECONDARY) secPressed = true;
            else if (b == MotionEvent.BUTTON_TERTIARY) terPressed = true;
            return true;
        }
        if (a == MotionEvent.ACTION_BUTTON_RELEASE) {
            int b = e.getActionButton();
            if (b == MotionEvent.BUTTON_SECONDARY) fireBack();
            else if (b == MotionEvent.BUTTON_TERTIARY) fireHome();
            return true;
        }
        return super.onGenericMotionEvent(e);
    }

    private void fireBack() {
        if (secPressed) {
            secPressed = false;
            if (listener != null) listener.onMouseBack();
        }
    }

    private void fireHome() {
        if (terPressed) {
            terPressed = false;
            if (listener != null) listener.onMouseHome();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = sx(e), y = sy(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (ignoreFingers && e.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE) {
                    if (listener != null) listener.onInjectedTouchCaught();
                    tracking = false;
                    touchSecondary = false;
                    touchTertiary = false;
                    return true;
                }
                int bs = e.getButtonState();
                touchSecondary = (bs & MotionEvent.BUTTON_SECONDARY) != 0;
                touchTertiary = !touchSecondary && (bs & MotionEvent.BUTTON_TERTIARY) != 0;
                if (touchSecondary) { secPressed = true; tracking = false; return true; }
                if (touchTertiary) { terPressed = true; tracking = false; return true; }
                tracking = true;
                moved = false;
                downTime = e.getEventTime();
                downX = x;
                downY = y;
                pts.clear();
                pts.add(new float[]{x, y});
                setCursorPos(x, y);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                setCursorPos(x, y);
                if (listener != null) listener.onMouseMove(x, y);
                if (!tracking) return true;
                if (!moved && Math.hypot(x - downX, y - downY) > slop) moved = true;
                float[] last = pts.get(pts.size() - 1);
                if (pts.size() < 400 && Math.hypot(x - last[0], y - last[1]) > 3f) pts.add(new float[]{x, y});
                return true;
            }
            case MotionEvent.ACTION_UP: {
                setCursorPos(x, y);
                if (touchSecondary) { touchSecondary = false; fireBack(); return true; }
                if (touchTertiary) { touchTertiary = false; fireHome(); return true; }
                if (!tracking) return true;
                tracking = false;
                long dur = Math.max(1, e.getEventTime() - downTime);
                if (listener != null) {
                    if (!moved) {
                        listener.onMouseClick(downX, downY, dur);
                    } else {
                        pts.add(new float[]{x, y});
                        listener.onMouseDrag(new ArrayList<>(pts), dur);
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                touchSecondary = false;
                touchTertiary = false;
                return true;
            default:
                return true;
        }
    }
}
