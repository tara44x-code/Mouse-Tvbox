package com.tara.mousetvbox;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen transparent layer. It draws the custom cursor, its neon trail and
 * the quick menu, hides the system arrow while the mouse is over it, and reports
 * what the real mouse does.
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
        /** An item of the quick menu was chosen. */
        void onMenuAction(int index);
    }

    // ---- quick menu items (order = actions in CursorService.onMenuAction)
    public static final String[] MENU_ICONS = {"↩", "⌂", "▣", "☰", "＋", "－", "✕", "⚙"};
    public static final String[] MENU_LABELS = {"رجوع", "الرئيسية", "الأخيرة", "الإشعارات",
            "صوت +", "صوت −", "كتم", "الإعدادات"};

    private Listener listener;
    private final float density;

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

    // neon trail
    private static final int TRAIL_MAX = 48;
    private final float[] trX = new float[TRAIL_MAX];
    private final float[] trY = new float[TRAIL_MAX];
    private final long[] trT = new long[TRAIL_MAX];
    private int trHead, trCount;
    private int trailMs;
    private final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // effects pack (trail, clicks, resting character)
    private final Effects effects = new Effects();
    private boolean fxAllowed = true;

    // quick menu
    private boolean menuOpen;
    private float menuX, menuY;
    private int menuSel = -1;
    private final Paint menuPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint menuText = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final PointerIcon nullIcon;
    private PointerIcon currentIcon;
    private boolean drawCursor = true;
    private boolean ignoreFingers;
    private final float slop;

    // button tracking
    private final List<float[]> pts = new ArrayList<>();
    private long downTime;
    private float downX, downY;
    private boolean tracking, moved, menuClick;
    private boolean touchSecondary, touchTertiary;
    private boolean secDown, swallowSec, heldOpen, terDown;

    private final Runnable menuTimer = new Runnable() {
        @Override
        public void run() {
            if (secDown && !menuOpen) {
                openMenu(cx, cy);
                heldOpen = true;
            }
        }
    };

    public OverlayView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        nullIcon = PointerIcon.getSystemIcon(c, PointerIcon.TYPE_NULL);
        currentIcon = nullIcon;
        setPointerIcon(nullIcon);
        fxPaint.setStyle(Paint.Style.STROKE);
        trailPaint.setStyle(Paint.Style.STROKE);
        trailPaint.setStrokeCap(Paint.Cap.ROUND);
        menuText.setTextAlign(Paint.Align.CENTER);
        menuText.setTypeface(Typeface.DEFAULT_BOLD);
        slop = 10f * density;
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

    /** Installs (or with null, removes) an effects pack. */
    public void setEffects(EffectPack p, EffectPacks.Frames f, boolean trail, boolean click, boolean idle, float k) {
        if (p == null || f == null) effects.clear();
        else effects.set(p, f, trail, click, idle, k);
        invalidate();
    }

    /** False hides all effects (e.g. inside a video app). */
    public void setEffectsAllowed(boolean allowed) {
        if (fxAllowed != allowed) {
            fxAllowed = allowed;
            invalidate();
        }
    }

    /**
     * A click happened (which: 0 left, 1 right, 2 middle). Plays the pack's animation,
     * or else the neon ring for a left click when neonRing is on.
     */
    public void clickEffect(int which, float x, float y, boolean neonRing) {
        if (fxAllowed && effects.onClick(which, x, y, SystemClock.uptimeMillis())) {
            invalidate();
        } else if (which == 0 && neonRing) {
            showClick(x, y);
        }
    }

    /** 0 = no trail. */
    public void setTrailMs(int ms) {
        trailMs = ms;
        if (ms <= 0) trCount = 0;
        invalidate();
    }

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
            if (!v) trCount = 0;
            invalidate();
        }
    }

    public boolean hasPosition() { return cx >= 0 && cy >= 0; }
    public float getCursorX() { return cx; }
    public float getCursorY() { return cy; }

    public void setCursorPos(float x, float y) {
        cx = x;
        cy = y;
        effects.onMove(x, y, SystemClock.uptimeMillis(), cursorVisible && fxAllowed);
        if (trailMs > 0 && cursorVisible && !effects.hasTrail()) {
            int last = (trHead - 1 + TRAIL_MAX) % TRAIL_MAX;
            if (trCount == 0 || Math.hypot(x - trX[last], y - trY[last]) > 1.5f) {
                trX[trHead] = x;
                trY[trHead] = y;
                trT[trHead] = SystemClock.uptimeMillis();
                trHead = (trHead + 1) % TRAIL_MAX;
                if (trCount < TRAIL_MAX) trCount++;
            }
        }
        if (menuOpen) updateMenuSelection(x, y);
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

    // ------------------------------------------------------------------ quick menu

    private float ringR() { return 112f * density; }
    private float itemR() { return 31f * density; }

    public boolean isMenuOpen() { return menuOpen; }

    public void openMenu(float x, float y) {
        getLocationOnScreen(loc);
        float pad = ringR() + itemR() + 8f * density;
        float w = getWidth() > 0 ? getWidth() : 1920, h = getHeight() > 0 ? getHeight() : 1080;
        float sx = (x < 0 ? w / 2f : x - loc[0]);
        float sy = (y < 0 ? h / 2f : y - loc[1]);
        menuX = Math.max(pad, Math.min(w - pad, sx));
        menuY = Math.max(pad, Math.min(h - pad, sy));
        menuSel = -1;
        menuOpen = true;
        invalidate();
    }

    public void closeMenu() {
        if (!menuOpen) return;
        menuOpen = false;
        menuSel = -1;
        heldOpen = false;
        invalidate();
    }

    /** Remote: move the highlight round the circle. */
    public void menuRotate(int dir) {
        int n = MENU_ICONS.length;
        menuSel = menuSel < 0 ? (dir > 0 ? 0 : n - 1) : (menuSel + dir + n) % n;
        invalidate();
    }

    /** Runs the highlighted item (if any) and closes the menu. */
    public void menuPick() {
        int s = menuSel;
        closeMenu();
        if (s >= 0 && listener != null) listener.onMenuAction(s);
    }

    private float itemX(int i) {
        double a = -Math.PI / 2 + i * 2 * Math.PI / MENU_ICONS.length;
        return menuX + (float) Math.cos(a) * ringR();
    }

    private float itemY(int i) {
        double a = -Math.PI / 2 + i * 2 * Math.PI / MENU_ICONS.length;
        return menuY + (float) Math.sin(a) * ringR();
    }

    private void updateMenuSelection(float screenX, float screenY) {
        getLocationOnScreen(loc);
        float x = screenX - loc[0], y = screenY - loc[1];
        float d = (float) Math.hypot(x - menuX, y - menuY);
        int sel = -1;
        if (d > 45f * density && d < ringR() + itemR() * 1.6f) {
            double a = Math.atan2(y - menuY, x - menuX) + Math.PI / 2;
            if (a < 0) a += 2 * Math.PI;
            int n = MENU_ICONS.length;
            sel = (int) Math.round(a / (2 * Math.PI / n)) % n;
        }
        if (sel != menuSel) {
            menuSel = sel;
            invalidate();
        }
    }

    private void drawMenu(Canvas c) {
        int accent = fxColor;
        // backdrop
        menuPaint.setStyle(Paint.Style.FILL);
        menuPaint.setColor(0xCC0A0A1A);
        c.drawCircle(menuX, menuY, ringR() + itemR() + 10f * density, menuPaint);
        menuPaint.setStyle(Paint.Style.STROKE);
        menuPaint.setStrokeWidth(6f * density);
        menuPaint.setColor((accent & 0x00FFFFFF) | 0x33000000);
        c.drawCircle(menuX, menuY, ringR() + itemR() + 10f * density, menuPaint);
        menuPaint.setStrokeWidth(2f * density);
        menuPaint.setColor(accent);
        c.drawCircle(menuX, menuY, ringR() + itemR() + 10f * density, menuPaint);

        for (int i = 0; i < MENU_ICONS.length; i++) {
            float x = itemX(i), y = itemY(i);
            boolean sel = i == menuSel;
            menuPaint.setStyle(Paint.Style.FILL);
            menuPaint.setColor(sel ? accent : 0xFF1A1A33);
            c.drawCircle(x, y, itemR() * (sel ? 1.12f : 1f), menuPaint);
            menuPaint.setStyle(Paint.Style.STROKE);
            menuPaint.setStrokeWidth((sel ? 3f : 1.5f) * density);
            menuPaint.setColor(sel ? 0xFFFFFFFF : accent);
            c.drawCircle(x, y, itemR() * (sel ? 1.12f : 1f), menuPaint);

            menuText.setColor(sel ? 0xFF0A0A1A : 0xFFFFFFFF);
            menuText.setTextSize(24f * density);
            Paint.FontMetrics fm = menuText.getFontMetrics();
            c.drawText(MENU_ICONS[i], x, y - (fm.ascent + fm.descent) / 2f, menuText);
        }
        // centre: the highlighted item's name
        menuText.setColor(menuSel >= 0 ? accent : 0xFF9AA3C7);
        menuText.setTextSize((menuSel >= 0 ? 20f : 14f) * density);
        String label = menuSel >= 0 ? MENU_LABELS[menuSel] : "اختار";
        Paint.FontMetrics fm = menuText.getFontMetrics();
        c.drawText(label, menuX, menuY - (fm.ascent + fm.descent) / 2f, menuText);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public PointerIcon onResolvePointerIcon(MotionEvent event, int pointerIndex) {
        return currentIcon;
    }

    private void drawTrail(Canvas canvas) {
        if (trailMs <= 0 || trCount < 2) return;
        long now = SystemClock.uptimeMillis();
        boolean alive = false;
        int start = (trHead - trCount + TRAIL_MAX) % TRAIL_MAX;
        for (int k = 1; k < trCount; k++) {
            int a = (start + k - 1) % TRAIL_MAX, b = (start + k) % TRAIL_MAX;
            float age = (now - trT[b]) / (float) trailMs;
            if (age >= 1f) continue;
            alive = true;
            float life = 1f - age;
            float w = (1.5f + 5f * life) * density;
            trailPaint.setColor(fxColor);
            trailPaint.setAlpha(Math.round(60 * life));
            trailPaint.setStrokeWidth(w * 2.6f);
            canvas.drawLine(trX[a] - loc[0], trY[a] - loc[1], trX[b] - loc[0], trY[b] - loc[1], trailPaint);
            trailPaint.setAlpha(Math.round(220 * life));
            trailPaint.setStrokeWidth(w);
            canvas.drawLine(trX[a] - loc[0], trY[a] - loc[1], trX[b] - loc[0], trY[b] - loc[1], trailPaint);
        }
        if (alive) postInvalidateOnAnimation();
        else trCount = 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        getLocationOnScreen(loc);
        if (cursorVisible) drawTrail(canvas);
        if (effects.active()) {
            long next = effects.draw(canvas, loc[0], loc[1], SystemClock.uptimeMillis(), fxAllowed && !menuOpen, cursorVisible);
            if (next >= 0) postInvalidateDelayed(next);
        }
        if (fxProgress >= 0f) {
            fxPaint.setColor(fxColor);
            fxPaint.setStrokeWidth(3f * density);
            fxPaint.setAlpha(Math.round((1f - fxProgress) * 255));
            canvas.drawCircle(fxX - loc[0], fxY - loc[1], density * (6f + 26f * fxProgress), fxPaint);
        }
        if (menuOpen) drawMenu(canvas);
        if (drawCursor && cursorVisible && cursor != null && hasPosition()) {
            canvas.drawBitmap(cursor, cx - loc[0] - hotX, cy - loc[1] - hotY, bmpPaint);
        }
    }

    // ------------------------------------------------------------------ input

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
            if (menuOpen) {                       // wheel turns the menu
                if (v != 0f) menuRotate(v > 0 ? -1 : 1);
                return true;
            }
            if (listener != null && (v != 0f || h != 0f)) listener.onMouseScroll(sx(e), sy(e), v, h);
            return true;
        }
        if (a == MotionEvent.ACTION_BUTTON_PRESS) {
            int b = e.getActionButton();
            if (b == MotionEvent.BUTTON_SECONDARY) secondaryDown();
            else if (b == MotionEvent.BUTTON_TERTIARY) tertiaryDown();
            return true;
        }
        if (a == MotionEvent.ACTION_BUTTON_RELEASE) {
            int b = e.getActionButton();
            if (b == MotionEvent.BUTTON_SECONDARY) secondaryUp();
            else if (b == MotionEvent.BUTTON_TERTIARY) tertiaryUp();
            return true;
        }
        return super.onGenericMotionEvent(e);
    }

    /** Right button: short press = back, hold = quick menu. Safe to call twice. */
    private void secondaryDown() {
        if (secDown) return;
        secDown = true;
        if (menuOpen) {
            closeMenu();
            swallowSec = true;
            return;
        }
        removeCallbacks(menuTimer);
        postDelayed(menuTimer, 450);
        clickEffect(1, cx, cy, false);
    }

    private void secondaryUp() {
        if (!secDown) return;
        secDown = false;
        removeCallbacks(menuTimer);
        if (swallowSec) {
            swallowSec = false;
            return;
        }
        if (heldOpen) {               // released while the menu is open
            heldOpen = false;
            if (menuSel >= 0) menuPick();
            return;
        }
        if (listener != null) listener.onMouseBack();
    }

    private void tertiaryDown() {
        if (terDown) return;
        terDown = true;
        clickEffect(2, cx, cy, false);
    }

    private void tertiaryUp() {
        if (!terDown) return;
        terDown = false;
        if (listener != null) listener.onMouseHome();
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
                    menuClick = false;
                    return true;
                }
                int bs = e.getButtonState();
                touchSecondary = (bs & MotionEvent.BUTTON_SECONDARY) != 0;
                touchTertiary = !touchSecondary && (bs & MotionEvent.BUTTON_TERTIARY) != 0;
                if (touchSecondary) { secondaryDown(); tracking = false; return true; }
                if (touchTertiary) { tertiaryDown(); tracking = false; return true; }
                if (menuOpen) {                     // left click while the menu is open
                    menuClick = true;
                    tracking = false;
                    setCursorPos(x, y);
                    return true;
                }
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
                if (touchSecondary) { touchSecondary = false; secondaryUp(); return true; }
                if (touchTertiary) { touchTertiary = false; tertiaryUp(); return true; }
                if (menuClick) {
                    menuClick = false;
                    if (menuSel >= 0) menuPick(); else closeMenu();
                    return true;
                }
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
                menuClick = false;
                return true;
            default:
                return true;
        }
    }
}
