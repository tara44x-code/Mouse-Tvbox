package com.tara.mousetvbox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Description of a mouse-effects pack: what plays behind the pointer, on each click,
 * and while the mouse rests. Frames live next to pack.json as frames/NAME01.png ...
 * Distances are in pixels of a 1080p screen; they are scaled to the real screen.
 * Plain Java (no Android classes) so it can be tested off-device.
 */
public final class EffectPack {

    /** An animation: frames NAME01.png .. NAME{count}.png, one every interval ms. */
    public static final class Seq {
        public String frames;
        public int count;
        public int interval;

        public Seq(String frames, int count, int interval) {
            this.frames = frames;
            this.count = count;
            this.interval = interval;
        }
    }

    /** One kind of trail particle and the speed range it drifts with (px per frame). */
    public static final class Kind {
        public String frames;
        public int count;
        public float vx0, vx1, vy0, vy1;

        public Kind(String frames, int count, float vx0, float vx1, float vy0, float vy1) {
            this.frames = frames;
            this.count = count;
            this.vx0 = vx0;
            this.vx1 = vx1;
            this.vy0 = vy0;
            this.vy1 = vy1;
        }
    }

    public String id = "pack";
    public String name = "Pack";

    // behind the pointer
    public boolean trailOn = true;
    public float trailSpacing = 14f;
    public int trailMax = 45;
    public int trailInterval = 38;
    public float trailOffX = 8f, trailOffY = 12f, trailJitter = 5f;
    public int trailSize = 100;
    public final List<Kind> kinds = new ArrayList<>();
    public int[] pattern = {0};

    // clicks
    public int clickSize = 100;
    public Seq left, right, middle;

    // resting pointer
    public Seq idle;
    public boolean idleOn = true;
    public int idleAfter = 4000;
    public float idleOffX = 46f, idleOffY = 30f, idleLag = 0.2f;
    public int idleSize = 100;

    // pictures (e.g. a name) that follow the moving pointer
    public final List<Seq> slides = new ArrayList<>();
    public boolean followOn = false;
    public int slideMs = 1300;
    public int followHideMs = 2500;

    /** Every animation name this pack uses, with its frame count. */
    public List<Seq> allSeqs() {
        List<Seq> out = new ArrayList<>();
        for (Kind k : kinds) out.add(new Seq(k.frames, k.count, trailInterval));
        if (left != null) out.add(left);
        if (right != null) out.add(right);
        if (middle != null) out.add(middle);
        if (idle != null) out.add(idle);
        out.addAll(slides);
        return out;
    }

    public static String frameFile(String frames, int index1) {
        return String.format(Locale.US, "%s%02d.png", frames, index1);
    }

    // ------------------------------------------------------------------ JSON (written by hand: no org.json here)

    private static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format(Locale.US, "\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    private static String f(float v) { return String.format(Locale.US, "%.3f", v); }

    private static String seq(Seq s) {
        if (s == null) return "null";
        return "{\"frames\":" + q(s.frames) + ",\"count\":" + s.count + ",\"interval\":" + s.interval + "}";
    }

    public String toJson() {
        StringBuilder b = new StringBuilder();
        b.append("{\n \"format\":1,\n \"id\":").append(q(id)).append(",\n \"name\":").append(q(name)).append(",\n");
        b.append(" \"trail\":{\"on\":").append(trailOn).append(",\"spacing\":").append(f(trailSpacing))
                .append(",\"max\":").append(trailMax).append(",\"interval\":").append(trailInterval)
                .append(",\"offset\":[").append(f(trailOffX)).append(',').append(f(trailOffY)).append(']')
                .append(",\"jitter\":").append(f(trailJitter)).append(",\"size\":").append(trailSize)
                .append(",\"pattern\":[");
        for (int i = 0; i < pattern.length; i++) b.append(i > 0 ? "," : "").append(pattern[i]);
        b.append("],\"kinds\":[");
        for (int i = 0; i < kinds.size(); i++) {
            Kind k = kinds.get(i);
            b.append(i > 0 ? "," : "").append("{\"frames\":").append(q(k.frames)).append(",\"count\":").append(k.count)
                    .append(",\"vx\":[").append(f(k.vx0)).append(',').append(f(k.vx1)).append("],\"vy\":[")
                    .append(f(k.vy0)).append(',').append(f(k.vy1)).append("]}");
        }
        b.append("]},\n");
        b.append(" \"click\":{\"size\":").append(clickSize).append(",\"left\":").append(seq(left))
                .append(",\"right\":").append(seq(right)).append(",\"middle\":").append(seq(middle)).append("},\n");
        b.append(" \"idle\":{\"on\":").append(idleOn).append(",\"seq\":").append(seq(idle))
                .append(",\"after\":").append(idleAfter).append(",\"offset\":[").append(f(idleOffX)).append(',')
                .append(f(idleOffY)).append("],\"lag\":").append(f(idleLag)).append(",\"size\":").append(idleSize).append("},\n");
        b.append(" \"follow\":{\"on\":").append(followOn).append(",\"slideMs\":").append(slideMs)
                .append(",\"hideMs\":").append(followHideMs).append(",\"slides\":[");
        for (int i = 0; i < slides.size(); i++) b.append(i > 0 ? "," : "").append(seq(slides.get(i)));
        b.append("]}\n}\n");
        return b.toString();
    }
}
