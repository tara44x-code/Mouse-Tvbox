package com.tara.mousetvbox;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Plays an effects pack: particles behind the moving pointer, an animation on each
 * click, a character next to the resting pointer, and pictures that follow it.
 * Positions are screen pixels; the caller passes the layer's screen offset when drawing.
 */
final class Effects {

    private static final class Particle {
        Bitmap[] frames;
        long start;
        int interval;
        float x, y, vx, vy;
        boolean trail;
    }

    private EffectPack pack;
    private EffectPacks.Frames fr;
    private boolean trailOn, clickOn, idleOn;
    private float k = 1f;               // distance scale (screen vs 1080p)

    private final List<Particle> parts = new ArrayList<>();
    private int trailCount;
    private final Random rnd = new Random();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

    private float lastX, lastY, acc;
    private boolean hasLast;
    private int spawnN;

    private long lastMove;
    private float curX = -1, curY = -1;
    private float folX, folY;

    boolean active() { return pack != null; }

    boolean hasTrail() { return pack != null && trailOn && pack.trailOn && fr != null && fr.kinds.length > 0; }

    boolean hasIdle() { return pack != null && idleOn && pack.idleOn && fr != null && fr.idle != null; }

    int idleAfter() { return pack != null ? pack.idleAfter : 4000; }

    void set(EffectPack p, EffectPacks.Frames f, boolean trail, boolean click, boolean idle, float k) {
        pack = p;
        fr = f;
        trailOn = trail;
        clickOn = click;
        idleOn = idle;
        this.k = k;
        parts.clear();
        trailCount = 0;
        hasLast = false;
    }

    void clear() { set(null, null, false, false, false, 1f); }

    private float rand(float a, float b) { return a + rnd.nextFloat() * (b - a); }

    /** Pointer moved to (x, y). spawn = may leave a trail. */
    void onMove(float x, float y, long now, boolean spawn) {
        lastMove = now;
        curX = x;
        curY = y;
        if (pack != null && !pack.slides.isEmpty()) {
            if (folX == 0 && folY == 0) {
                folX = x;
                folY = y;
            }
            folX += (x + pack.idleOffX * k - folX) * pack.idleLag;
            folY += (y + pack.idleOffY * k - folY) * pack.idleLag;
        }
        if (!hasTrail() || !spawn) {
            hasLast = false;
            return;
        }
        if (!hasLast) {
            lastX = x;
            lastY = y;
            hasLast = true;
            return;
        }
        float dx = x - lastX, dy = y - lastY;
        float dist = (float) Math.hypot(dx, dy);
        lastX = x;
        lastY = y;
        if (dist > 400f * k) {                  // jumped: skip
            acc = 0;
            return;
        }
        acc += dist;
        float spacing = Math.max(2f, pack.trailSpacing * k);
        int spawned = 0;
        while (acc >= spacing && spawned < 3) {
            acc -= spacing;
            if (trailCount >= pack.trailMax) break;
            int ki = pack.pattern[spawnN++ % pack.pattern.length];
            if (ki >= fr.kinds.length || fr.kinds[ki] == null) continue;
            EffectPack.Kind kd = pack.kinds.get(ki);
            Particle pt = new Particle();
            pt.frames = fr.kinds[ki];
            pt.start = now;
            pt.interval = pack.trailInterval;
            pt.x = x + (pack.trailOffX + rand(-pack.trailJitter, pack.trailJitter)) * k;
            pt.y = y + (pack.trailOffY + rand(-pack.trailJitter, pack.trailJitter)) * k;
            pt.vx = rand(kd.vx0, kd.vx1) * k;
            pt.vy = rand(kd.vy0, kd.vy1) * k;
            pt.trail = true;
            parts.add(pt);
            trailCount++;
            spawned++;
        }
    }

    /** which: 0 left, 1 right, 2 middle. Returns true if the pack played something. */
    boolean onClick(int which, float x, float y, long now) {
        if (pack == null || !clickOn || fr == null) return false;
        Bitmap[] f = which == 0 ? fr.left : which == 1 ? fr.right : fr.middle;
        EffectPack.Seq s = which == 0 ? pack.left : which == 1 ? pack.right : pack.middle;
        if (f == null || s == null) return false;
        Particle pt = new Particle();
        pt.frames = f;
        pt.start = now;
        pt.interval = s.interval;
        pt.x = x;
        pt.y = y;
        parts.add(pt);
        lastMove = now;
        return true;
    }

    private void blit(Canvas c, Bitmap b, float x, float y, int ox, int oy, int alpha) {
        paint.setAlpha(alpha);
        c.drawBitmap(b, x - ox - b.getWidth() / 2f, y - oy - b.getHeight() / 2f, paint);
    }

    /**
     * Draws everything for time now. allowIdle = the resting character may show.
     * Returns ms until the next frame is needed, or -1 when nothing is animating.
     */
    long draw(Canvas c, int ox, int oy, long now, boolean allowed, boolean pointerShown) {
        if (pack == null) return -1;
        long next = Long.MAX_VALUE;

        Iterator<Particle> it = parts.iterator();
        while (it.hasNext()) {
            Particle p = it.next();
            int i = (int) ((now - p.start) / p.interval);
            if (i >= p.frames.length || !allowed) {
                if (p.trail) trailCount--;
                it.remove();
                continue;
            }
            blit(c, p.frames[i], p.x + p.vx * i, p.y + p.vy * i, ox, oy, 255);
            next = Math.min(next, p.interval - (now - p.start) % p.interval);
        }

        // pictures that follow the moving pointer (e.g. a name)
        if (allowed && pointerShown && pack.followOn && fr != null && !fr.slides.isEmpty()
                && now - lastMove < pack.followHideMs && curX >= 0) {
            Bitmap[] s = fr.slides.get((int) ((now / pack.slideMs) % fr.slides.size()));
            int interval = Math.max(10, pack.slides.get(0).interval);
            blit(c, s[(int) ((now / interval) % s.length)], folX, folY, ox, oy, 255);
            next = Math.min(next, interval);
        }

        // the resting pointer's companion
        if (allowed && hasIdle() && curX >= 0) {
            long still = now - lastMove;
            if (still >= pack.idleAfter) {
                long t = still - pack.idleAfter;
                int alpha = (int) Math.min(255, t * 255 / 450);
                int i = (int) ((t / pack.idle.interval) % fr.idle.length);
                blit(c, fr.idle[i], curX + pack.idleOffX * k, curY + pack.idleOffY * k, ox, oy, alpha);
                next = Math.min(next, pack.idle.interval);
            } else {
                next = Math.min(next, pack.idleAfter - still + 5);
            }
        }
        return next == Long.MAX_VALUE ? -1 : Math.max(8, next);
    }
}
