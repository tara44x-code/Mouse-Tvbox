package com.tara.mousetvbox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

/**
 * A small test area in the app: move a finger, the mouse or the remote arrows inside it
 * to see the cursor (animated), its trail, the click effects and the resting character.
 * Tap = left click, long press = right click, OK on the remote = left click.
 */
public class PreviewView extends View {

    private final float density;
    private final Effects effects = new Effects();

    private Bitmap[] frames;
    private int[] durations;
    private float hotX, hotY;
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

    private float px = -1, py = -1;
    private long animStart;

    // neon trail + ring (used when no effects pack covers them)
    private int trailMs;
    private boolean neonRing = true;
    private int neonColor = 0xFF00E5FF;
    private static final int TRAIL_MAX = 40;
    private final float[] tx = new float[TRAIL_MAX], ty = new float[TRAIL_MAX];
    private final long[] tt = new long[TRAIL_MAX];
    private int tHead, tCount;
    private final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long ringStart = -1;
    private float ringX, ringY;

    private final Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean touched;

    // touch tracking
    private long downAt;
    private float downX, downY;
    private boolean moved, longFired;
    private final Runnable longPress = () -> {
        if (!moved) {
            longFired = true;
            click(1);
        }
    };

    public PreviewView(Context c) { this(c, null); }

    public PreviewView(Context c, AttributeSet a) {
        super(c, a);
        density = c.getResources().getDisplayMetrics().density;
        setFocusable(true);
        setClickable(true);
        trailPaint.setStyle(Paint.Style.STROKE);
        trailPaint.setStrokeCap(Paint.Cap.ROUND);
        ringPaint.setStyle(Paint.Style.STROKE);
        hint.setColor(0x889AA3C7);
        hint.setTextAlign(Paint.Align.CENTER);
        hint.setTextSize(13f * density);
    }

    public void setCursor(CursorRenderer.Result r, int alpha) {
        frames = r.frames;
        durations = r.durations;
        hotX = r.hotX;
        hotY = r.hotY;
        bmp.setAlpha(alpha);
        animStart = SystemClock.uptimeMillis();
        invalidate();
    }

    public void setNeon(int color, int trailMs, boolean ring) {
        neonColor = color;
        this.trailMs = trailMs;
        neonRing = ring;
        if (trailMs <= 0) tCount = 0;
        invalidate();
    }

    public void setEffects(EffectPack p, EffectPacks.Frames f, boolean trail, boolean click, boolean idle, float k) {
        if (p == null || f == null) effects.clear();
        else effects.set(p, f, trail, click, idle, k);
        invalidate();
    }

    // ------------------------------------------------------------------ input

    private void moveTo(float x, float y) {
        x = Math.max(0, Math.min(getWidth() - 1, x));
        y = Math.max(0, Math.min(getHeight() - 1, y));
        px = x;
        py = y;
        touched = true;
        long now = SystemClock.uptimeMillis();
        effects.onMove(x, y, now, true);
        if (trailMs > 0 && !effects.hasTrail()) {
            int last = (tHead - 1 + TRAIL_MAX) % TRAIL_MAX;
            if (tCount == 0 || Math.hypot(x - tx[last], y - ty[last]) > 1.5f) {
                tx[tHead] = x;
                ty[tHead] = y;
                tt[tHead] = now;
                tHead = (tHead + 1) % TRAIL_MAX;
                if (tCount < TRAIL_MAX) tCount++;
            }
        }
        invalidate();
    }

    /** which: 0 left, 1 right, 2 middle. */
    private void click(int which) {
        long now = SystemClock.uptimeMillis();
        if (!effects.onClick(which, px, py, now) && which == 0 && neonRing) {
            ringStart = now;
            ringX = px;
            ringY = py;
        }
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);   // don't scroll the page
                downAt = e.getEventTime();
                downX = x;
                downY = y;
                moved = false;
                longFired = false;
                moveTo(x, y);
                int bs = e.getButtonState();
                if ((bs & MotionEvent.BUTTON_SECONDARY) != 0) { longFired = true; click(1); }
                else if ((bs & MotionEvent.BUTTON_TERTIARY) != 0) { longFired = true; click(2); }
                else postDelayed(longPress, 450);
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - downX, y - downY) > 10 * density) {
                    moved = true;
                    removeCallbacks(longPress);
                }
                moveTo(x, y);
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                moveTo(x, y);
                if (!moved && !longFired) click(0);
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean onHoverEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_HOVER_MOVE) moveTo(e.getX(), e.getY());
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (px < 0) {
            px = getWidth() / 2f;
            py = getHeight() / 2f;
        }
        float step = (8f + Math.min(e.getRepeatCount(), 20)) * density;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (px <= 1) return false;                   // let focus leave the box
                moveTo(px - step, py);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (px >= getWidth() - 2) return false;
                moveTo(px + step, py);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (py <= 1) return false;
                moveTo(px, py - step);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (py >= getHeight() - 2) return false;
                moveTo(px, py + step);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (e.getRepeatCount() == 5) click(1);      // held = right click
                return true;
            default:
                return super.onKeyDown(code, e);
        }
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            if (e.getEventTime() - e.getDownTime() < 400) click(0);
            return true;
        }
        return super.onKeyUp(code, e);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (px < 0 || px >= w || py >= h) {
            px = w / 2f;
            py = h / 2f;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        long next = Long.MAX_VALUE;
        if (px < 0) {
            px = getWidth() / 2f;
            py = getHeight() / 2f;
        }
        if (!touched) c.drawText("حرّك إصبعك أو الماوس هنا • ضغطة = كلك • مطوّل = كلك يمين",
                getWidth() / 2f, getHeight() - 12f * density, hint);

        // neon trail
        if (trailMs > 0 && tCount > 1) {
            boolean alive = false;
            int start = (tHead - tCount + TRAIL_MAX) % TRAIL_MAX;
            for (int k = 1; k < tCount; k++) {
                int a = (start + k - 1) % TRAIL_MAX, b = (start + k) % TRAIL_MAX;
                float age = (now - tt[b]) / (float) trailMs;
                if (age >= 1f) continue;
                alive = true;
                float life = 1f - age, w = (1.5f + 5f * life) * density;
                trailPaint.setColor(neonColor);
                trailPaint.setAlpha(Math.round(60 * life));
                trailPaint.setStrokeWidth(w * 2.6f);
                c.drawLine(tx[a], ty[a], tx[b], ty[b], trailPaint);
                trailPaint.setAlpha(Math.round(220 * life));
                trailPaint.setStrokeWidth(w);
                c.drawLine(tx[a], ty[a], tx[b], ty[b], trailPaint);
            }
            if (alive) next = 16;
            else tCount = 0;
        }

        // effects pack
        if (effects.active()) {
            long n = effects.draw(c, 0, 0, now, true, true);
            if (n >= 0) next = Math.min(next, n);
        }

        // neon click ring
        if (ringStart >= 0) {
            float t = (now - ringStart) / 350f;
            if (t >= 1f) {
                ringStart = -1;
            } else {
                ringPaint.setColor(neonColor);
                ringPaint.setStrokeWidth(3f * density);
                ringPaint.setAlpha(Math.round((1f - t) * 255));
                c.drawCircle(ringX, ringY, density * (6f + 26f * t), ringPaint);
                next = 16;
            }
        }

        // the cursor (animated .ani steps play here too)
        if (frames != null && frames.length > 0) {
            Bitmap f = frames[0];
            if (durations != null && frames.length > 1) {
                long total = 0;
                for (int d : durations) total += Math.max(16, d);
                long t = (now - animStart) % total;
                int i = 0;
                while (i < durations.length - 1 && t >= Math.max(16, durations[i])) {
                    t -= Math.max(16, durations[i]);
                    i++;
                }
                f = frames[i];
                next = Math.min(next, Math.max(16, durations[i]) - t);
            }
            c.drawBitmap(f, px - hotX, py - hotY, bmp);
        }
        if (next != Long.MAX_VALUE) postInvalidateDelayed(Math.max(8, next));
    }
}
