package com.tara.mousetvbox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a Windows AutoHotkey mouse-effects script (like FrogEffects.ahk) and turns it
 * into an EffectPack: which picture sequences play behind the pointer, on each click
 * and while the mouse rests, with their timing and movement.
 * Anything it cannot find falls back to sensible defaults. Plain Java, testable off-device.
 */
public final class AhkConverter {

    private AhkConverter() {}

    private static final Pattern SETTING = Pattern.compile("(?m)^\\s*([A-Z_][A-Z0-9_]*)\\s*:=\\s*([^;\\r\\n]+)");
    private static final Pattern SEQ_VAR = Pattern.compile(
            "(?m)^\\s*(\\w+)\\s*:=\\s*Seq\\(\\s*\"(\\w+)\"\\s*,\\s*(\\d+)");
    private static final Pattern SEQ_CALL = Pattern.compile("Seq\\(\\s*\"(\\w+)\"\\s*,\\s*(\\d+)");
    private static final Pattern CLICK = Pattern.compile(
            "~?(LButton|RButton|MButton)\\s*::\\s*\\w+\\(\\s*(\\w+)\\s*,\\s*(\\d+)");
    private static final Pattern RAND = Pattern.compile(
            "(-?)\\s*Random\\(\\s*(-?\\d+)\\s*,\\s*(-?\\d+)\\s*\\)\\s*(?:/\\s*(\\d+))?");

    public static boolean looksLikeEffects(String ahk) {
        return ahk != null && ahk.contains("Seq(") && (ahk.contains("LButton") || ahk.contains("Trail"));
    }

    private static String setting(Map<String, String> s, String k, String def) {
        String v = s.get(k);
        return v == null ? def : v.trim();
    }

    private static int num(Map<String, String> s, String k, int def) {
        try {
            return (int) Math.round(Double.parseDouble(setting(s, k, String.valueOf(def))));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static boolean bool(Map<String, String> s, String k, boolean def) {
        String v = setting(s, k, String.valueOf(def)).toLowerCase();
        return v.startsWith("true") || v.equals("1");
    }

    /** Body of a function such as "Trail() { ... }" (by brace counting). */
    private static String function(String src, String name) {
        Matcher m = Pattern.compile("(?m)^\\s*" + name + "\\s*\\([^)]*\\)\\s*\\{").matcher(src);
        if (!m.find()) return "";
        int depth = 1, i = m.end();
        int start = i;
        while (i < src.length() && depth > 0) {
            char c = src.charAt(i++);
            if (c == '{') depth++;
            else if (c == '}') depth--;
        }
        return src.substring(start, Math.max(start, i - 1));
    }

    /** A "Random(a, b) / d" range with optional minus sign in front. */
    private static float[] range(Matcher r) {
        float d = r.group(4) != null ? Float.parseFloat(r.group(4)) : 1f;
        float a = Float.parseFloat(r.group(2)) / d, b = Float.parseFloat(r.group(3)) / d;
        if (!r.group(1).isEmpty()) {
            float t = -a;
            a = -b;
            b = t;
        }
        return new float[]{Math.min(a, b), Math.max(a, b)};
    }

    public static EffectPack convert(String ahk, String fallbackName) {
        Map<String, String> s = new HashMap<>();
        Matcher sm = SETTING.matcher(ahk);
        while (sm.find()) s.put(sm.group(1), sm.group(2));

        Map<String, String[]> vars = new LinkedHashMap<>();   // VAR -> {frames, count}
        Matcher vm = SEQ_VAR.matcher(ahk);
        while (vm.find()) vars.put(vm.group(1), new String[]{vm.group(2), vm.group(3)});

        EffectPack p = new EffectPack();
        Matcher tip = Pattern.compile("A_IconTip\\s*:=\\s*\"([^\"]+)\"").matcher(ahk);
        String name = tip.find() ? tip.group(1).replaceAll("(?i)\\s*effects?\\s*$", "").trim() : "";
        p.name = name.isEmpty() ? fallbackName : name;
        p.id = p.name.toLowerCase().replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        if (p.id.isEmpty()) p.id = "pack" + Math.abs(ahk.hashCode());

        // ---------------- clicks
        p.clickSize = num(s, "CLICK_SIZE", 100);
        Matcher cm = CLICK.matcher(ahk);
        while (cm.find()) {
            String[] v = vars.get(cm.group(2));
            if (v == null) continue;
            EffectPack.Seq q = new EffectPack.Seq(v[0], Integer.parseInt(v[1]), Integer.parseInt(cm.group(3)));
            switch (cm.group(1)) {
                case "LButton": p.left = q; break;
                case "RButton": p.right = q; break;
                default: p.middle = q; break;
            }
        }

        // ---------------- trail
        p.trailOn = bool(s, "TRAIL_ON", true);
        p.trailSpacing = num(s, "TRAIL_SPACING", 14);
        p.trailMax = num(s, "TRAIL_MAX", 45);
        p.trailSize = num(s, "TRAIL_SIZE", 100);
        String trail = function(ahk, "Trail");

        // which variables, in what order:  frames := (k = 0 || k = 3) ? A : (k = 1) ? B : C
        List<String> order = new ArrayList<>();
        int n = 1;
        Matcher mod = Pattern.compile("Mod\\(\\s*\\w+\\s*,\\s*(\\d+)\\s*\\)").matcher(trail);
        if (mod.find()) n = Math.max(1, Integer.parseInt(mod.group(1)));
        String[] slot = new String[n];
        Matcher fl = Pattern.compile("(?m)^\\s*frames\\s*:=\\s*(.+)$").matcher(trail);
        if (fl.find()) {
            String expr = fl.group(1);
            Matcher cond = Pattern.compile("\\(([^()]*)\\)\\s*\\?\\s*(\\w+)").matcher(expr);
            while (cond.find()) {
                Matcher ks = Pattern.compile("=\\s*(\\d+)").matcher(cond.group(1));
                while (ks.find()) {
                    int k = Integer.parseInt(ks.group(1));
                    if (k < n && slot[k] == null) slot[k] = cond.group(2);
                }
            }
            Matcher def = Pattern.compile(":\\s*(\\w+)\\s*$").matcher(expr.trim());
            String fallback = def.find() ? def.group(1) : null;
            if (!expr.contains("?")) fallback = expr.trim();
            for (int i = 0; i < n; i++) if (slot[i] == null) slot[i] = fallback;
        }
        for (String v : slot) if (v != null && vars.containsKey(v) && !order.contains(v)) order.add(v);
        if (order.isEmpty()) {                       // no Trail(): use every "trail..." sequence
            for (Map.Entry<String, String[]> e : vars.entrySet()) {
                if (e.getValue()[0].toLowerCase().startsWith("trail")) order.add(e.getKey());
            }
            slot = order.toArray(new String[0]);
        }

        // spawn position, timing and sideways drift: PlayFx(frames, 38, x + 8 + Random(-5, 5), y + 12 + ..., Random(-8, 8) / 10, vy, false)
        float vx0 = -0.8f, vx1 = 0.8f;
        Matcher pf = Pattern.compile("PlayFx\\(\\s*frames\\s*,\\s*(\\d+)\\s*,(.*)\\)").matcher(trail);
        if (pf.find()) {
            p.trailInterval = Integer.parseInt(pf.group(1));
            String[] args = pf.group(2).split(",(?![^()]*\\))");
            if (args.length >= 3) {
                Matcher ox = Pattern.compile("x\\s*\\+\\s*(-?\\d+)").matcher(args[0]);
                if (ox.find()) p.trailOffX = Float.parseFloat(ox.group(1));
                Matcher oy = Pattern.compile("y\\s*\\+\\s*(-?\\d+)").matcher(args[1]);
                if (oy.find()) p.trailOffY = Float.parseFloat(oy.group(1));
                Matcher j = RAND.matcher(args[0]);
                if (j.find()) p.trailJitter = Math.abs(range(j)[1]);
                Matcher vx = RAND.matcher(args[2]);
                if (vx.find()) {
                    float[] r = range(vx);
                    vx0 = r[0];
                    vx1 = r[1];
                }
            }
        }

        // vertical drift per variable:  vy := (frames = A) ? -Random(6, 12) / 10 : (frames = B) ? ... : Random(-5, 5) / 10
        Map<String, float[]> vy = new HashMap<>();
        float[] vyDefault = {-0.5f, 0.5f};
        Matcher vyl = Pattern.compile("(?m)^\\s*vy\\s*:=\\s*(.+)$").matcher(trail);
        if (vyl.find()) {
            String expr = vyl.group(1);
            Matcher part = Pattern.compile("\\(\\s*frames\\s*=\\s*(\\w+)\\s*\\)\\s*\\?\\s*([^:]+)").matcher(expr);
            int lastEnd = 0;
            while (part.find()) {
                Matcher r = RAND.matcher(part.group(2));
                if (r.find()) vy.put(part.group(1), range(r));
                lastEnd = part.end();
            }
            int colon = expr.indexOf(':', lastEnd);
            Matcher r = RAND.matcher(colon >= 0 ? expr.substring(colon + 1) : expr);
            if (r.find()) vyDefault = range(r);
        }

        Map<String, Integer> kindIndex = new HashMap<>();
        for (String v : order) {
            String[] sv = vars.get(v);
            float[] r = vy.containsKey(v) ? vy.get(v) : vyDefault;
            kindIndex.put(v, p.kinds.size());
            p.kinds.add(new EffectPack.Kind(sv[0], Integer.parseInt(sv[1]), vx0, vx1, r[0], r[1]));
        }
        List<Integer> pat = new ArrayList<>();
        for (String v : slot) if (v != null && kindIndex.containsKey(v)) pat.add(kindIndex.get(v));
        if (pat.isEmpty()) for (int i = 0; i < p.kinds.size(); i++) pat.add(i);
        p.pattern = new int[pat.size()];
        for (int i = 0; i < pat.size(); i++) p.pattern[i] = pat.get(i);
        if (p.kinds.isEmpty()) p.trailOn = false;

        // ---------------- resting pointer (SAD_ON / SADF) and name that follows (NAME_ON / SLIDES)
        int tick = 30;
        Matcher nt = Pattern.compile("SetTimer\\s+NameTick\\s*,\\s*(\\d+)").matcher(ahk);
        if (nt.find()) tick = Integer.parseInt(nt.group(1));
        p.idleOffX = num(s, "NAME_OFFSET_X", 46);
        p.idleOffY = num(s, "NAME_OFFSET_Y", 30);
        try {
            p.idleLag = Float.parseFloat(setting(s, "NAME_LAG", "0.2"));
        } catch (NumberFormatException e) {
            p.idleLag = 0.2f;
        }
        String idleVar = vars.containsKey("SADF") ? "SADF" : null;
        if (idleVar == null) {
            for (Map.Entry<String, String[]> e : vars.entrySet()) {
                if (e.getValue()[0].toLowerCase().startsWith("idle")) idleVar = e.getKey();
            }
        }
        if (idleVar != null) {
            String[] v = vars.get(idleVar);
            p.idle = new EffectPack.Seq(v[0], Integer.parseInt(v[1]), tick);
        }
        p.idleOn = p.idle != null && bool(s, "SAD_ON", true);
        p.idleAfter = num(s, "SAD_AFTER_MS", 4000);
        p.idleSize = num(s, "IDLE_SIZE", 100);

        Matcher sl = Pattern.compile("(?m)^\\s*SLIDES\\s*:=\\s*\\[(.*)\\]").matcher(ahk);
        if (sl.find()) {
            Matcher c = SEQ_CALL.matcher(sl.group(1));
            while (c.find()) p.slides.add(new EffectPack.Seq(c.group(1), Integer.parseInt(c.group(2)), tick));
        }
        p.followOn = !p.slides.isEmpty() && bool(s, "NAME_ON", false);
        p.slideMs = num(s, "SLIDE_MS", 1300);
        p.followHideMs = num(s, "NAME_HIDE_IDLE_MS", 2500);
        return p;
    }
}
