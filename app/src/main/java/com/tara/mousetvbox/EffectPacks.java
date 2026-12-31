package com.tara.mousetvbox;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Installed mouse-effect packs: install from ZIP contents, list, load, delete. */
public final class EffectPacks {

    public static final String K_PACK = "fx_pack";        // id of the active pack, "" = none
    public static final String K_TRAIL = "fx_trail";
    public static final String K_CLICK = "fx_click";
    public static final String K_IDLE = "fx_idle";
    public static final String K_SCALE = "fx_scale";      // percent, 50..150

    private EffectPacks() {}

    public static String active(SharedPreferences sp) { return sp.getString(K_PACK, ""); }
    public static boolean trailOn(SharedPreferences sp) { return sp.getBoolean(K_TRAIL, true); }
    public static boolean clickOn(SharedPreferences sp) { return sp.getBoolean(K_CLICK, true); }
    public static boolean idleOn(SharedPreferences sp) { return sp.getBoolean(K_IDLE, true); }
    public static int scale(SharedPreferences sp) { return Math.max(50, Math.min(150, sp.getInt(K_SCALE, 100))); }

    public static File root(Context c) { return new File(c.getFilesDir(), "effects"); }

    public static File dir(Context c, String id) { return new File(root(c), id); }

    public static final class Installed {
        public final String id, name;

        Installed(String id, String name) { this.id = id; this.name = name; }
    }

    public static List<Installed> list(Context c) {
        List<Installed> out = new ArrayList<>();
        File[] dirs = root(c).listFiles();
        if (dirs == null) return out;
        for (File d : dirs) {
            EffectPack p = load(d);
            if (p != null) out.add(new Installed(d.getName(), p.name));
        }
        return out;
    }

    public static void delete(Context c, String id) {
        deleteTree(dir(c, id));
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    // ------------------------------------------------------------------ pack.json

    public static EffectPack load(File dir) {
        File f = new File(dir, "pack.json");
        if (!f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0, n;
            while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            return fromJson(new String(b, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    private static EffectPack.Seq seq(JSONObject o) {
        if (o == null) return null;
        String fr = o.optString("frames", "");
        int count = o.optInt("count", 0);
        if (fr.isEmpty() || count <= 0) return null;
        return new EffectPack.Seq(fr, count, Math.max(10, o.optInt("interval", 33)));
    }

    public static EffectPack fromJson(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        EffectPack p = new EffectPack();
        p.id = o.optString("id", "pack");
        p.name = o.optString("name", p.id);

        JSONObject t = o.optJSONObject("trail");
        if (t != null) {
            p.trailOn = t.optBoolean("on", true);
            p.trailSpacing = (float) t.optDouble("spacing", 14);
            p.trailMax = t.optInt("max", 45);
            p.trailInterval = Math.max(10, t.optInt("interval", 38));
            JSONArray off = t.optJSONArray("offset");
            if (off != null && off.length() == 2) {
                p.trailOffX = (float) off.optDouble(0, 8);
                p.trailOffY = (float) off.optDouble(1, 12);
            }
            p.trailJitter = (float) t.optDouble("jitter", 5);
            p.trailSize = t.optInt("size", 100);
            JSONArray kinds = t.optJSONArray("kinds");
            if (kinds != null) {
                for (int i = 0; i < kinds.length(); i++) {
                    JSONObject k = kinds.getJSONObject(i);
                    JSONArray vx = k.optJSONArray("vx"), vy = k.optJSONArray("vy");
                    p.kinds.add(new EffectPack.Kind(k.getString("frames"), k.getInt("count"),
                            vx != null ? (float) vx.optDouble(0, 0) : 0f, vx != null ? (float) vx.optDouble(1, 0) : 0f,
                            vy != null ? (float) vy.optDouble(0, 0) : 0f, vy != null ? (float) vy.optDouble(1, 0) : 0f));
                }
            }
            JSONArray pat = t.optJSONArray("pattern");
            if (pat != null && pat.length() > 0) {
                p.pattern = new int[pat.length()];
                for (int i = 0; i < pat.length(); i++) p.pattern[i] = Math.max(0, Math.min(p.kinds.size() - 1, pat.optInt(i, 0)));
            } else {
                p.pattern = new int[p.kinds.size()];
                for (int i = 0; i < p.pattern.length; i++) p.pattern[i] = i;
            }
            if (p.kinds.isEmpty()) p.trailOn = false;
        } else {
            p.trailOn = false;
        }

        JSONObject c = o.optJSONObject("click");
        if (c != null) {
            p.clickSize = c.optInt("size", 100);
            p.left = seq(c.optJSONObject("left"));
            p.right = seq(c.optJSONObject("right"));
            p.middle = seq(c.optJSONObject("middle"));
        }

        JSONObject id = o.optJSONObject("idle");
        if (id != null) {
            p.idle = seq(id.optJSONObject("seq"));
            p.idleOn = p.idle != null && id.optBoolean("on", true);
            p.idleAfter = id.optInt("after", 4000);
            JSONArray off = id.optJSONArray("offset");
            if (off != null && off.length() == 2) {
                p.idleOffX = (float) off.optDouble(0, 46);
                p.idleOffY = (float) off.optDouble(1, 30);
            }
            p.idleLag = (float) id.optDouble("lag", 0.2);
            p.idleSize = id.optInt("size", 100);
        } else {
            p.idleOn = false;
        }

        JSONObject f = o.optJSONObject("follow");
        if (f != null) {
            JSONArray sl = f.optJSONArray("slides");
            if (sl != null) {
                for (int i = 0; i < sl.length(); i++) {
                    EffectPack.Seq s = seq(sl.optJSONObject(i));
                    if (s != null) p.slides.add(s);
                }
            }
            p.followOn = !p.slides.isEmpty() && f.optBoolean("on", false);
            p.slideMs = Math.max(200, f.optInt("slideMs", 1300));
            p.followHideMs = f.optInt("hideMs", 2500);
        }
        return p;
    }

    // ------------------------------------------------------------------ install

    private static String base(String path) {
        String b = path.substring(path.lastIndexOf('/') + 1);
        return b.substring(b.lastIndexOf('\\') + 1);
    }

    private static String parent(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? "" : path.substring(0, i + 1);
    }

    private static String text(byte[] b) {
        if (b.length >= 2 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xFE) {
            return new String(b, 2, b.length - 2, StandardCharsets.UTF_16LE);
        }
        if (b.length >= 3 && (b[0] & 0xff) == 0xEF && (b[1] & 0xff) == 0xBB && (b[2] & 0xff) == 0xBF) {
            return new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    /** True if these ZIP contents hold an effects pack (pack.json or an AHK effects script). */
    public static boolean contains(Map<String, byte[]> entries) {
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String low = e.getKey().toLowerCase(Locale.US);
            if (low.endsWith("pack.json")) return true;
            if (low.endsWith(".ahk") && AhkConverter.looksLikeEffects(text(e.getValue()))) return true;
        }
        return false;
    }

    /**
     * Installs the pack found in ZIP contents (path -> bytes). Returns it, or null if there
     * is no usable pack. Frames are copied into the app's storage.
     */
    public static EffectPack install(Context c, Map<String, byte[]> entries, String fallbackName) {
        EffectPack pack = null;
        String home = "";
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            if (e.getKey().toLowerCase(Locale.US).endsWith("pack.json")) {
                try {
                    pack = fromJson(text(e.getValue()));
                    home = parent(e.getKey());
                    break;
                } catch (Exception ignored) { }
            }
        }
        if (pack == null) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                if (!e.getKey().toLowerCase(Locale.US).endsWith(".ahk")) continue;
                String src = text(e.getValue());
                if (!AhkConverter.looksLikeEffects(src)) continue;
                String name = fallbackName;
                String top = e.getKey().contains("/") ? e.getKey().substring(0, e.getKey().indexOf('/')) : "";
                if (!top.isEmpty() && !top.equalsIgnoreCase("effects")) name = top.replaceAll("(?i)\\s*cursors?\\s*$", "");
                pack = AhkConverter.convert(src, name);
                home = parent(e.getKey());
                break;
            }
        }
        if (pack == null) return null;
        pack.id = pack.id.toLowerCase(Locale.US).replaceAll("[^a-z0-9_]+", "_");
        if (pack.id.isEmpty()) pack.id = "pack";

        // all PNGs by file name; frames next to the pack win over others with the same name
        Map<String, byte[]> pngs = new HashMap<>();
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String k = e.getKey();
            if (!k.toLowerCase(Locale.US).endsWith(".png")) continue;
            String b = base(k).toLowerCase(Locale.US);
            if (!pngs.containsKey(b) || k.startsWith(home)) pngs.put(b, e.getValue());
        }

        File dir = dir(c, pack.id);
        deleteTree(dir);
        File frames = new File(dir, "frames");
        if (!frames.mkdirs()) return null;
        int found = 0;
        try {
            for (EffectPack.Seq s : pack.allSeqs()) {
                for (int i = 1; i <= s.count; i++) {
                    String fn = EffectPack.frameFile(s.frames, i);
                    File out = new File(frames, fn);
                    if (out.exists()) continue;
                    byte[] b = pngs.get(fn.toLowerCase(Locale.US));
                    if (b == null) continue;
                    try (FileOutputStream os = new FileOutputStream(out)) {
                        os.write(b);
                    }
                    found++;
                }
            }
            if (found == 0) {
                deleteTree(dir);
                return null;
            }
            try (FileOutputStream os = new FileOutputStream(new File(dir, "pack.json"))) {
                os.write(pack.toJson().getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            deleteTree(dir);
            return null;
        }
        return pack;
    }

    /** A picture for the gallery: the resting character, else a click or trail frame. */
    public static Bitmap cover(File dir) {
        EffectPack p = load(dir);
        if (p == null) return null;
        List<EffectPack.Seq> order = new ArrayList<>();
        if (p.idle != null) order.add(new EffectPack.Seq(p.idle.frames, p.idle.count, 0));
        if (p.left != null) order.add(new EffectPack.Seq(p.left.frames, Math.max(1, p.left.count / 2), 0));
        if (p.right != null) order.add(new EffectPack.Seq(p.right.frames, Math.max(1, p.right.count / 2), 0));
        for (EffectPack.Kind k : p.kinds) order.add(new EffectPack.Seq(k.frames, 1, 0));
        for (EffectPack.Seq s : order) {
            int i = s.frames.equals(p.idle != null ? p.idle.frames : "") ? 1 : s.count;
            Bitmap b = BitmapFactory.decodeFile(new File(dir, "frames/" + EffectPack.frameFile(s.frames, i)).getAbsolutePath());
            if (b != null) return b;
        }
        return null;
    }

    // ------------------------------------------------------------------ pictures for the engine

    /** Decoded, resized pictures of a pack. Missing frames are left out. */
    public static final class Frames {
        public Bitmap[][] kinds;
        public Bitmap[] left, right, middle, idle;
        public final List<Bitmap[]> slides = new ArrayList<>();
    }

    private static Bitmap[] decode(File dir, EffectPack.Seq s, float scale) {
        if (s == null) return null;
        List<Bitmap> out = new ArrayList<>();
        for (int i = 1; i <= s.count; i++) {
            File f = new File(dir, "frames/" + EffectPack.frameFile(s.frames, i));
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (b == null) continue;
            if (Math.abs(scale - 1f) > 0.02f) {
                int w = Math.max(1, Math.round(b.getWidth() * scale));
                int h = Math.max(1, Math.round(b.getHeight() * scale));
                Bitmap r = Bitmap.createScaledBitmap(b, w, h, true);
                if (r != b) b.recycle();
                b = r;
            }
            out.add(b);
        }
        return out.isEmpty() ? null : out.toArray(new Bitmap[0]);
    }

    /** k = screen size compared with 1080p, user = the user's size setting (1 = 100%). */
    public static Frames loadFrames(File dir, EffectPack p, float k, float user) {
        Frames f = new Frames();
        f.kinds = new Bitmap[p.kinds.size()][];
        for (int i = 0; i < p.kinds.size(); i++) {
            EffectPack.Kind kd = p.kinds.get(i);
            f.kinds[i] = decode(dir, new EffectPack.Seq(kd.frames, kd.count, p.trailInterval), k * user * p.trailSize / 100f);
        }
        float cs = k * user * p.clickSize / 100f;
        f.left = decode(dir, p.left, cs);
        f.right = decode(dir, p.right, cs);
        f.middle = decode(dir, p.middle, cs);
        f.idle = decode(dir, p.idle, k * user * p.idleSize / 100f);
        for (EffectPack.Seq s : p.slides) {
            Bitmap[] b = decode(dir, s, k * user);
            if (b != null) f.slides.add(b);
        }
        return f;
    }
}
