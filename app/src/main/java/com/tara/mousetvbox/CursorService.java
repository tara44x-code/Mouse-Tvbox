package com.tara.mousetvbox;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Path;
import android.graphics.Point;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.ArrayDeque;
import java.util.List;

/**
 * The heart of the app. Runs as an accessibility service, so it needs only that
 * one switch (no overlay permission): it draws the cursor on an accessibility
 * overlay and turns mouse/remote actions into taps, swipes and drags.
 */
public class CursorService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener,
        InputManager.InputDeviceListener, OverlayView.Listener {

    public static volatile CursorService instance;

    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences sp;
    private WindowManager wm;
    private InputManager im;
    private OverlayView view;
    private WindowManager.LayoutParams lp;
    private boolean attached;

    private boolean mouseConnected;
    private boolean remoteActive;
    private boolean touchable;

    private final Point screen = new Point();
    private float density = 1f;

    // gesture queue
    private final ArrayDeque<GestureDescription> queue = new ArrayDeque<>();
    private boolean busy;
    private float pendX, pendY, pendV, pendH;

    // remote OK button
    private long centerDownTime;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        sp = Prefs.get(this);
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        im = (InputManager) getSystemService(Context.INPUT_SERVICE);
        density = getResources().getDisplayMetrics().density;
        readScreen();

        view = new OverlayView(this);
        view.setListener(this);

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = 0;
        touchable = false;
        try {
            wm.addView(view, lp);
            attached = true;
        } catch (RuntimeException e) {
            attached = false;
        }

        sp.registerOnSharedPreferenceChangeListener(this);
        if (im != null) im.registerInputDeviceListener(this, h);
        mouseConnected = detectMouse();
        remoteActive = Prefs.MODE_REMOTE.equals(Prefs.mode(sp));
        reloadCursor();
        applyState();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        readScreen();
    }

    @Override
    public void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        cleanup();
        return super.onUnbind(intent);
    }

    private void cleanup() {
        if (sp != null) sp.unregisterOnSharedPreferenceChangeListener(this);
        if (im != null) im.unregisterInputDeviceListener(this);
        if (attached && view != null) {
            try { wm.removeView(view); } catch (RuntimeException ignored) { }
        }
        attached = false;
        instance = null;
    }

    private void readScreen() {
        if (wm != null) wm.getDefaultDisplay().getRealSize(screen);
        if (screen.x <= 0 || screen.y <= 0) {
            screen.set(getResources().getDisplayMetrics().widthPixels,
                    getResources().getDisplayMetrics().heightPixels);
        }
    }

    // ------------------------------------------------------------------ state

    public static boolean detectMouse() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;
            int s = d.getSources();
            if ((s & InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
                    || (s & InputDevice.SOURCE_TOUCHPAD) == InputDevice.SOURCE_TOUCHPAD) {
                return true;
            }
        }
        return false;
    }

    private boolean mouseAllowed() {
        String m = Prefs.mode(sp);
        return Prefs.MODE_MOUSE.equals(m) || (Prefs.MODE_AUTO.equals(m) && mouseConnected);
    }

    private void applyState() {
        if (view == null) return;
        boolean en = Prefs.enabled(sp);
        boolean mouse = en && !remoteActive && mouseAllowed();
        view.setCursorVisible(en && (remoteActive || (mouse && view.hasPosition())));
        setTouchable(mouse && !busy);
    }

    private void setTouchable(boolean t) {
        if (!attached || touchable == t) return;
        touchable = t;
        if (t) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try { wm.updateViewLayout(view, lp); } catch (RuntimeException ignored) { }
    }

    private void reloadCursor() {
        if (view == null) return;
        CursorRenderer.Result r = CursorRenderer.render(this, sp);
        int alpha = Math.round(Prefs.opacity(sp) * 2.55f);
        view.setCursor(r.bitmap, r.hotX, r.hotY, Math.max(0, Math.min(255, alpha)));
        view.setFxColor(Prefs.color(sp));
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (key == null) return;
        switch (key) {
            case Prefs.K_MODE:
                remoteActive = Prefs.MODE_REMOTE.equals(Prefs.mode(sp));
                applyState();
                break;
            case Prefs.K_ENABLED:
                if (!Prefs.enabled(sp)) remoteActive = false;
                else remoteActive = Prefs.MODE_REMOTE.equals(Prefs.mode(sp));
                applyState();
                break;
            case Prefs.K_SPEED:
            case Prefs.K_ACCEL:
            case Prefs.K_TOGGLE_KEY:
                break;
            default:
                reloadCursor();
                break;
        }
    }

    @Override
    public void onInputDeviceAdded(int deviceId) { onDevicesChanged(); }

    @Override
    public void onInputDeviceRemoved(int deviceId) { onDevicesChanged(); }

    @Override
    public void onInputDeviceChanged(int deviceId) { onDevicesChanged(); }

    private void onDevicesChanged() {
        boolean now = detectMouse();
        if (now != mouseConnected) {
            mouseConnected = now;
            if (now && Prefs.MODE_AUTO.equals(Prefs.mode(sp))) remoteActive = false;
            applyState();
        }
    }

    // ------------------------------------------------------------------ gestures

    private void enqueue(GestureDescription g) {
        queue.add(g);
        if (!busy) runNext();
    }

    private void runNext() {
        GestureDescription g = queue.poll();
        if (g == null && (pendV != 0f || pendH != 0f)) {
            g = buildScroll(pendX, pendY, pendV, pendH);
            pendV = 0f;
            pendH = 0f;
        }
        if (g == null) {
            busy = false;
            applyState();
            return;
        }
        busy = true;
        setTouchable(false); // let the gesture reach the app below
        final GestureDescription gesture = g;
        h.postDelayed(() -> {
            boolean ok = false;
            try {
                ok = dispatchGesture(gesture, new GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription d) { h.postDelayed(CursorService.this::runNext, 30); }

                    @Override
                    public void onCancelled(GestureDescription d) { h.postDelayed(CursorService.this::runNext, 30); }
                }, h);
            } catch (RuntimeException ignored) { }
            if (!ok) h.post(this::runNext);
        }, 45);
    }

    private float clampX(float x) { return Math.max(1f, Math.min(screen.x - 2f, x)); }
    private float clampY(float y) { return Math.max(1f, Math.min(screen.y - 2f, y)); }

    private GestureDescription buildTap(float x, float y, long dur) {
        Path p = new Path();
        p.moveTo(clampX(x), clampY(y));
        return new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(1, dur)))
                .build();
    }

    private GestureDescription buildScroll(float x, float y, float v, float hz) {
        float step = Math.min(screen.x, screen.y) * 0.16f;
        float sx = Math.max(screen.x * 0.15f, Math.min(screen.x * 0.85f, x));
        float sy = Math.max(screen.y * 0.25f, Math.min(screen.y * 0.75f, y));
        float dy = Math.max(-screen.y * 0.45f, Math.min(screen.y * 0.45f, v * step));
        float dx = Math.max(-screen.x * 0.45f, Math.min(screen.x * 0.45f, -hz * step));
        Path p = new Path();
        p.moveTo(sx, sy);
        p.lineTo(clampX(sx + dx), clampY(sy + dy));
        return new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 220))
                .build();
    }

    private void click(float x, float y, long holdMs) {
        if (Prefs.clickFx(sp)) view.showClick(x, y);
        long dur = holdMs >= 500 ? Math.min(holdMs, 6000) : 40;
        enqueue(buildTap(x, y, dur));
    }

    private void scroll(float x, float y, float v, float hz) {
        if (busy) {
            pendX = x;
            pendY = y;
            pendV += v;
            pendH += hz;
            return;
        }
        enqueue(buildScroll(x, y, v, hz));
    }

    // ------------------------------------------------------------------ real mouse

    @Override
    public void onMouseMove(float x, float y) {
        view.setCursorVisible(Prefs.enabled(sp));
    }

    @Override
    public void onMouseScroll(float x, float y, float vertical, float horizontal) {
        scroll(x, y, vertical, horizontal);
    }

    @Override
    public void onMouseClick(float x, float y, long durationMs) {
        click(x, y, durationMs);
    }

    @Override
    public void onMouseDrag(List<float[]> points, long durationMs) {
        Path p = new Path();
        for (int i = 0; i < points.size(); i++) {
            float x = clampX(points.get(i)[0]);
            float y = clampY(points.get(i)[1]);
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        long max = Math.min(GestureDescription.getMaxGestureDuration(), 10000);
        long dur = Math.max(80, Math.min(max, durationMs));
        enqueue(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, dur))
                .build());
    }

    @Override
    public void onMouseBack() { performGlobalAction(GLOBAL_ACTION_BACK); }

    @Override
    public void onMouseHome() { performGlobalAction(GLOBAL_ACTION_HOME); }

    // ------------------------------------------------------------------ remote

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        if (sp == null || view == null || !Prefs.enabled(sp)) return false;
        int code = e.getKeyCode();
        int toggle = Prefs.toggleKey(sp);

        if (toggle != 0 && code == toggle) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                remoteActive = !remoteActive;
                if (remoteActive && !view.hasPosition()) view.setCursorPos(screen.x / 2f, screen.y / 2f);
                applyState();
            }
            return true;
        }
        if (!remoteActive) return false;

        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (e.getAction() == KeyEvent.ACTION_DOWN) move(0, -1, e.getRepeatCount());
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (e.getAction() == KeyEvent.ACTION_DOWN) move(0, 1, e.getRepeatCount());
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (e.getAction() == KeyEvent.ACTION_DOWN) move(-1, 0, e.getRepeatCount());
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (e.getAction() == KeyEvent.ACTION_DOWN) move(1, 0, e.getRepeatCount());
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                    centerDownTime = e.getEventTime();
                } else if (e.getAction() == KeyEvent.ACTION_UP) {
                    long held = e.getEventTime() - centerDownTime;
                    click(view.getCursorX(), view.getCursorY(), held >= 600 ? held : 0);
                }
                return true;
            default:
                return false;
        }
    }

    private void move(int dx, int dy, int repeat) {
        if (!view.hasPosition()) view.setCursorPos(screen.x / 2f, screen.y / 2f);
        float speed = Prefs.speed(sp);
        float mult = Prefs.accel(sp) ? 1f + Math.min(repeat, 30) * 0.12f : 1f;
        float step = speed * 1.2f * density * mult;
        float x = view.getCursorX(), y = view.getCursorY();
        float nx = Math.max(0f, Math.min(screen.x - 1f, x + dx * step));
        float ny = Math.max(0f, Math.min(screen.y - 1f, y + dy * step));

        // Pushing against an edge scrolls the page.
        if (dy != 0 && ny == y && (y <= 0f || y >= screen.y - 1f)) {
            scroll(x, screen.y / 2f, dy < 0 ? 1f : -1f, 0f);
        } else if (dx != 0 && nx == x && (x <= 0f || x >= screen.x - 1f)) {
            scroll(screen.x / 2f, y, 0f, dx < 0 ? -1f : 1f);
        }
        view.setCursorPos(nx, ny);
        view.setCursorVisible(true);
    }
}
