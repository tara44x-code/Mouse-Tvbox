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
import android.graphics.Bitmap;
import android.view.InputDevice;
import android.view.PointerIcon;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.content.Intent;
import android.media.AudioManager;

import java.util.Set;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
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

    // current cursor (all animation steps) and the matching system pointers
    private CursorRenderer.Result cur;
    private PointerIcon[] icons;
    private int step;
    private boolean nativeActive;
    private boolean animRunning;
    private PointerIcon appliedIcon;   // what the system pointer currently shows over our layer (null = hidden)

    // auto-hide when the mouse/remote is idle (e.g. while watching a video)
    private boolean idleHidden;
    private final Runnable idleHide = new Runnable() {
        @Override
        public void run() {
            if (view != null && view.isMenuOpen()) {   // never hide while the quick menu is up
                h.postDelayed(this, 2000);
                return;
            }
            idleHidden = true;
            applyState();
        }
    };
    private final Runnable animator = new Runnable() {
        @Override
        public void run() { nextStep(); }
    };

    // gesture queue
    /** A gesture waiting to be sent; lastDownMs = when its last finger goes down. */
    private static final class Pending {
        final GestureDescription g;
        final long lastDownMs;
        final boolean retried;

        Pending(GestureDescription g, long lastDownMs, boolean retried) {
            this.g = g;
            this.lastDownMs = lastDownMs;
            this.retried = retried;
        }
    }

    private final ArrayDeque<Pending> queue = new ArrayDeque<>();
    private Pending current;
    private boolean missed;   // the current gesture hit our layer instead of the app
    private boolean busy;
    private boolean passThrough;   // layer briefly lets touches fall through to the app
    private final Runnable endPassThrough = new Runnable() {
        @Override
        public void run() {
            if (!passThrough) return;
            passThrough = false;
            applyState();
            // The pointer may have shown the app's arrow while we were see-through:
            // put our cursor back straight away, without waiting for the mouse to move.
            h.postDelayed(CursorService.this::refreshPointer, 30);
            h.postDelayed(CursorService.this::refreshPointer, 120);
        }
    };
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
        poke();
        reloadEffects();
        h.postDelayed(updateTick, 60_000);
    }

    // ------------------------------------------------------------------ effects pack

    private int effectsGen;

    /** Loads the chosen effects pack in the background and hands it to the layer. */
    private void reloadEffects() {
        final int gen = ++effectsGen;
        final String id = EffectPacks.active(sp);
        if (id.isEmpty()) {
            view.setEffects(null, null, false, false, false, 1f);
            return;
        }
        final boolean trail = EffectPacks.trailOn(sp), click = EffectPacks.clickOn(sp), idle = EffectPacks.idleOn(sp);
        final float user = EffectPacks.scale(sp) / 100f;
        final float k = Math.min(screen.x, screen.y) / 1080f;
        final java.io.File dir = EffectPacks.dir(this, id);
        new Thread(() -> {
            EffectPack p = EffectPacks.load(dir);
            EffectPacks.Frames f = null;
            try {
                if (p != null) f = EffectPacks.loadFrames(dir, p, k, user);
            } catch (OutOfMemoryError e) {
                f = null;
            }
            final EffectPack pack = p;
            final EffectPacks.Frames frames = f;
            h.post(() -> {
                if (gen != effectsGen || view == null) return;   // a newer choice came in meanwhile
                view.setEffects(pack, frames, trail, click, idle, k);
            });
        }).start();
    }

    /** Looks for a new version (at most once a day; see Updater). */
    private final Runnable updateTick = new Runnable() {
        @Override
        public void run() {
            Updater.backgroundCheck(CursorService.this);
            h.postDelayed(this, 6L * 60 * 60 * 1000);
        }
    };

    /** Any mouse or remote activity: show the cursor and restart the hide timer. */
    private void poke() {
        h.removeCallbacks(idleHide);
        if (idleHidden) {
            idleHidden = false;
            applyState();
        }
        int secs = Prefs.hideSecs(sp);
        if (inHideApp) secs = secs > 0 ? Math.min(secs, 2) : 2;   // video apps: hide fast
        if (secs > 0) h.postDelayed(idleHide, secs * 1000L);
    }

    // ------------------------------------------------------------------ per-app hiding

    private Set<String> hideApps;
    private boolean inHideApp;
    private String foregroundPkg;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || sp == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence p = event.getPackageName();
        if (p == null) return;
        String pkg = p.toString();
        // system pop-ups (volume bar, notifications) are not a new app
        if (pkg.equals("com.android.systemui")) return;
        if (pkg.equals(foregroundPkg)) return;
        foregroundPkg = pkg;
        updateHideApp(true);
    }

    private void updateHideApp(boolean appChanged) {
        if (view == null) return;
        if (hideApps == null) hideApps = Prefs.hideApps(sp);
        boolean now = foregroundPkg != null && hideApps.contains(foregroundPkg);
        if (now != inHideApp || appChanged) {
            inHideApp = now;
            h.removeCallbacks(idleHide);
            applyState();
            if (inHideApp && !view.isMenuOpen()) {
                h.postDelayed(idleHide, 700);           // entering a video app: hide right away
            } else if (!idleHidden) {
                int secs = Prefs.hideSecs(sp);
                if (secs > 0) h.postDelayed(idleHide, secs * 1000L);
            }
        }
    }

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
        h.removeCallbacksAndMessages(null);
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
        boolean nat = mouse && Prefs.nativePointer(sp) && icons != null;
        nativeActive = nat;
        PointerIcon want = (nat && !idleHidden) ? icons[Math.min(step, icons.length - 1)] : null;
        if (want != appliedIcon) {
            appliedIcon = want;
            view.setNativeIcon(want);
        }
        view.setDrawCursor(!nativeActive);
        view.setCursorVisible(en && !idleHidden && (remoteActive || (mouse && view.hasPosition())));
        view.setEffectsAllowed(en && !inHideApp && (remoteActive || mouseAllowed()));
        setTouchable(mouse && !passThrough);
        view.setIgnoreFingers(busy);
        updateAnimation();
    }

    private void refreshPointer() {
        if (view != null && nativeActive && touchable) view.refreshPointerIcon();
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
        cur = CursorRenderer.render(this, sp);
        step = 0;
        int alpha = Math.max(0, Math.min(255, Math.round(Prefs.opacity(sp) * 2.55f)));
        view.setCursor(cur.bitmap, cur.hotX, cur.hotY, alpha);
        view.setFxColor(Prefs.color(sp));
        view.setTrailMs(Prefs.TRAIL_MS[Prefs.trail(sp)]);
        icons = buildIcons(cur, alpha);
        appliedIcon = null;         // force applyState to push the new pointer
        view.setNativeIcon(null);
        applyState();
    }

    /** One system pointer per distinct animation picture. */
    private static PointerIcon[] buildIcons(CursorRenderer.Result r, int alpha) {
        try {
            IdentityHashMap<Bitmap, PointerIcon> made = new IdentityHashMap<>();
            PointerIcon[] out = new PointerIcon[r.frames.length];
            for (int i = 0; i < out.length; i++) {
                Bitmap f = r.frames[i];
                PointerIcon pi = made.get(f);
                if (pi == null) {
                    float hx = Math.max(0f, Math.min(f.getWidth() - 1f, r.hotX));
                    float hy = Math.max(0f, Math.min(f.getHeight() - 1f, r.hotY));
                    pi = PointerIcon.create(CursorRenderer.withAlpha(f, alpha), hx, hy);
                    made.put(f, pi);
                }
                out[i] = pi;
            }
            return out;
        } catch (RuntimeException e) {
            return null;   // fall back to drawing the cursor on the layer
        }
    }

    // ------------------------------------------------------------------ animation (.ani)

    private void updateAnimation() {
        h.removeCallbacks(animator);
        animRunning = false;
        if (cur == null || !cur.animated() || !Prefs.enabled(sp) || idleHidden) return;
        boolean shown = nativeActive || remoteActive || (touchable && view.hasPosition());
        if (shown) {
            h.postDelayed(animator, cur.durations[step % cur.durations.length]);
            animRunning = true;
        }
    }

    private void nextStep() {
        if (cur == null || !cur.animated()) return;
        step = (step + 1) % cur.frames.length;
        if (idleHidden) return;
        if (nativeActive && icons != null) {
            if (touchable) {
                appliedIcon = icons[step];
                view.setNativeIcon(appliedIcon);
            }
        } else {
            view.setCursorBitmap(cur.frames[step]);
        }
        h.postDelayed(animator, cur.durations[step]);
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
            case Prefs.K_DOUBLE_CLICK:
            case Prefs.K_CLICK_SPEED:
                break;
            case Prefs.K_NATIVE:
                applyState();
                break;
            case Prefs.K_HIDE_SECS:
                poke();
                break;
            case Prefs.K_HIDE_APPS:
                hideApps = Prefs.hideApps(sp);
                updateHideApp(false);
                break;
            case EffectPacks.K_PACK:
            case EffectPacks.K_TRAIL:
            case EffectPacks.K_CLICK:
            case EffectPacks.K_IDLE:
            case EffectPacks.K_SCALE:
                reloadEffects();
                break;
            case Prefs.K_TRAIL:
                view.setTrailMs(Prefs.TRAIL_MS[Prefs.trail(sp)]);
                break;
            case Prefs.K_CURSOR:
            case Prefs.K_SIZE:
            case Prefs.K_OPACITY:
            case Prefs.K_COLOR:
            case Prefs.K_GLOW:
            case Prefs.K_CLICK_FX:
            case Prefs.K_HOTSPOT_CENTER:
            case Prefs.K_CUSTOM_VER:
                reloadCursor();
                break;
            default:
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

    private void enqueue(GestureDescription g) { enqueue(g, 0); }

    private void enqueue(GestureDescription g, long lastDownMs) {
        queue.add(new Pending(g, lastDownMs, false));
        if (!busy) runNext();
    }

    // Timings per click-speed choice: fast / normal / strong
    private int speedIdx() { return Math.max(0, Math.min(2, Prefs.clickSpeed(sp))); }
    private long preDelay() { return new long[]{25, 50, 90}[speedIdx()]; }   // wait for the layer to turn see-through
    private long tapMs() { return new long[]{30, 60, 100}[speedIdx()]; }     // how long the finger stays down
    private long gapMs() { return new long[]{50, 70, 90}[speedIdx()]; }      // pause between the two taps

    private void runNext() {
        Pending p = queue.poll();
        if (p == null && (pendV != 0f || pendH != 0f)) {
            p = new Pending(buildScroll(pendX, pendY, pendV, pendH), 0, false);
            pendV = 0f;
            pendH = 0f;
        }
        if (p == null) {
            busy = false;
            current = null;
            applyState();
            return;
        }
        current = p;
        missed = false;
        busy = true;
        passThrough = true;   // let the gesture reach the app below
        applyState();
        final GestureDescription gesture = p.g;
        // Give the layer back only after the LAST tap has gone down, so a double
        // click's second tap can never land on our layer.
        final long restoreAfter = p.lastDownMs + 90 + (p.retried ? 60 : 0);
        h.postDelayed(() -> {
            boolean ok = false;
            try {
                ok = dispatchGesture(gesture, new GestureResultCallback() {
                    @Override
                    public void onCompleted(GestureDescription d) { finishGesture(); }

                    @Override
                    public void onCancelled(GestureDescription d) { finishGesture(); }
                }, h);
            } catch (RuntimeException ignored) { }
            if (ok) {
                // The app has received the touch-down by now and keeps the rest of the
                // gesture, so the layer can take the mouse back early (shorter arrow flash).
                h.postDelayed(endPassThrough, restoreAfter);
            } else {
                finishGesture();
            }
        }, preDelay() + (p.retried ? 80 : 0));
    }

    private void finishGesture() {
        h.removeCallbacks(endPassThrough);
        Pending done = current;
        current = null;
        if (missed && done != null && !done.retried) {
            // A tap was swallowed by our own layer: send it again, a bit slower.
            queue.addFirst(new Pending(done.g, done.lastDownMs, true));
        }
        missed = false;
        endPassThrough.run();
        h.postDelayed(this::runNext, 20);
    }

    @Override
    public void onInjectedTouchCaught() {
        if (busy) missed = true;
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
        float step = Math.min(screen.x, screen.y) * 0.16f * (Prefs.scrollSpeed(sp) / 5f);
        float sx = Math.max(screen.x * 0.15f, Math.min(screen.x * 0.85f, x));
        float sy = Math.max(screen.y * 0.25f, Math.min(screen.y * 0.75f, y));
        float dy = Math.max(-screen.y * 0.45f, Math.min(screen.y * 0.45f, v * step));
        float dx = Math.max(-screen.x * 0.45f, Math.min(screen.x * 0.45f, -hz * step));
        Path p = new Path();
        p.moveTo(sx, sy);
        p.lineTo(clampX(sx + dx), clampY(sy + dy));
        return new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, Prefs.scrollSmooth(sp) ? 420 : 220))
                .build();
    }

    private void click(float x, float y, long holdMs) {
        view.clickEffect(0, x, y, Prefs.clickFx(sp));
        if (holdMs >= 500) {                       // long press stays a long press
            enqueue(buildTap(x, y, Math.min(holdMs, 6000)));
        } else if (Prefs.doubleClick(sp)) {
            enqueue(buildDoubleTap(x, y), tapMs() + gapMs());
        } else {
            enqueue(buildTap(x, y, tapMs()));
        }
    }

    /** Two quick taps in one gesture, so the app sees a real double click. */
    private GestureDescription buildDoubleTap(float x, float y) {
        Path p1 = new Path();
        p1.moveTo(clampX(x), clampY(y));
        Path p2 = new Path();
        p2.moveTo(clampX(x), clampY(y));
        return new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p1, 0, tapMs()))
                .addStroke(new GestureDescription.StrokeDescription(p2, tapMs() + gapMs(), tapMs()))
                .build();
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
        if (!view.hasPosition()) return;
        poke();
        view.setCursorVisible(Prefs.enabled(sp));
        if (!animRunning) updateAnimation();
    }

    @Override
    public void onMouseScroll(float x, float y, float vertical, float horizontal) {
        poke();
        if (Prefs.scrollReverse(sp)) {
            vertical = -vertical;
            horizontal = -horizontal;
        }
        scroll(x, y, vertical, horizontal);
    }

    @Override
    public void onMouseClick(float x, float y, long durationMs) {
        poke();
        click(x, y, durationMs);
    }

    @Override
    public void onMouseDrag(List<float[]> points, long durationMs) {
        poke();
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

        // Quick menu open: the remote drives it.
        if (view.isMenuOpen()) {
            if (code == toggle && toggle != 0) {
                if (e.getAction() == KeyEvent.ACTION_UP) {
                    if (toggleHeldForMenu) toggleHeldForMenu = false;
                    else view.closeMenu();
                }
                return true;
            }
            if (e.getAction() != KeyEvent.ACTION_DOWN) {
                return isMenuKey(code);
            }
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_UP:
                    view.menuRotate(-1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    view.menuRotate(1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    view.menuPick();
                    return true;
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_ESCAPE:
                    view.closeMenu();
                    return true;
                default:
                    return false;
            }
        }

        if (toggle != 0 && code == toggle) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) {
                    toggleDownTime = e.getEventTime();
                    toggleHeldForMenu = false;
                } else if (!toggleHeldForMenu && e.getEventTime() - toggleDownTime >= 500) {
                    openQuickMenu();                     // hold the button = quick menu
                }
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                if (toggleHeldForMenu) {
                    toggleHeldForMenu = false;
                } else if (e.getEventTime() - toggleDownTime >= 600) {
                    openQuickMenu();                     // remotes that do not repeat keys
                    toggleHeldForMenu = false;
                } else {
                    poke();
                    remoteActive = !remoteActive;
                    if (remoteActive && !view.hasPosition()) view.setCursorPos(screen.x / 2f, screen.y / 2f);
                    applyState();
                }
            }
            return true;
        }
        if (!remoteActive) return false;

        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (e.getAction() == KeyEvent.ACTION_DOWN) poke();
                break;
            default:
                break;
        }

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

    private long toggleDownTime;
    private boolean toggleHeldForMenu;

    private static boolean isMenuKey(int code) {
        return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BACK
                || code == KeyEvent.KEYCODE_ESCAPE;
    }

    private void openQuickMenu() {
        toggleHeldForMenu = true;
        poke();
        view.openMenu(view.hasPosition() ? view.getCursorX() : -1, view.hasPosition() ? view.getCursorY() : -1);
    }

    // ------------------------------------------------------------------ quick menu actions

    @Override
    public void onMenuAction(int index) {
        poke();
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        switch (index) {
            case 0: performGlobalAction(GLOBAL_ACTION_BACK); break;
            case 1: performGlobalAction(GLOBAL_ACTION_HOME); break;
            case 2: performGlobalAction(GLOBAL_ACTION_RECENTS); break;
            case 3: performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); break;
            case 4: if (am != null) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); break;
            case 5: if (am != null) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); break;
            case 6: if (am != null) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI); break;
            case 7: {
                Intent i = new Intent(this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                try { startActivity(i); } catch (RuntimeException ignored) { }
                break;
            }
            default: break;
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
