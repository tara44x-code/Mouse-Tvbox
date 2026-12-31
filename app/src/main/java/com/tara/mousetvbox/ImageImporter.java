package com.tara.mousetvbox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Turns a file from the device or a link into the custom cursor.
 * Understands PNG, JPG, WEBP, GIF (first frame), BMP, ICO, CUR, ANI, and ZIP packs of cursors.
 */
public final class ImageImporter {

    private static final int MAX_BYTES = 15 * 1024 * 1024;
    private static final int MAX_ENTRY = 5 * 1024 * 1024;

    /** Result of an import. When a pack holds several cursors, names/datas list them to choose from. */
    public static final class Outcome {
        public boolean ok;
        public boolean animated;
        public String error;
        public String packName;   // an effects pack was installed from the ZIP
        public List<String> names;
        public List<byte[]> datas;

        static Outcome ok(boolean animated) { Outcome o = new Outcome(); o.ok = true; o.animated = animated; return o; }
        static Outcome fail(String e) { Outcome o = new Outcome(); o.error = e; return o; }
    }

    private ImageImporter() {}

    public static Outcome importUrl(Context ctx, String link) {
        String current = link.trim();
        if (!current.startsWith("http://") && !current.startsWith("https://")) current = "https://" + current;
        try {
            for (int i = 0; i < 6; i++) {
                HttpURLConnection con = (HttpURLConnection) new URL(current).openConnection();
                con.setConnectTimeout(15000);
                con.setReadTimeout(25000);
                con.setInstanceFollowRedirects(false);
                con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MouseTvbox/1.1");
                con.setRequestProperty("Accept", "*/*");
                int code = con.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = con.getHeaderField("Location");
                    con.disconnect();
                    if (loc == null) return Outcome.fail("الرابط ما يوصل لملف");
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code != 200) {
                    con.disconnect();
                    return Outcome.fail("الموقع رد بخطأ " + code);
                }
                try (InputStream in = con.getInputStream()) {
                    String path = new URL(current).getPath();
                    return importBytes(ctx, readAll(in, MAX_BYTES), java.net.URLDecoder.decode(path, "UTF-8"), true);
                } finally {
                    con.disconnect();
                }
            }
            return Outcome.fail("تحويلات كثيرة بالرابط");
        } catch (IOException e) {
            return Outcome.fail("ما كدرت أنزّل الملف — تأكد من الإنترنت والرابط");
        }
    }

    public static Outcome importStream(Context ctx, InputStream in) { return importStream(ctx, in, null); }

    /** fileName = the picked file's name (names the pack folder for a ZIP). */
    public static Outcome importStream(Context ctx, InputStream in, String fileName) {
        try {
            return importBytes(ctx, readAll(in, MAX_BYTES), fileName, true);
        } catch (IOException e) {
            return Outcome.fail("ما كدرت أقرا الملف");
        }
    }

    public static Outcome importBytes(Context ctx, byte[] data) { return importBytes(ctx, data, null, false); }

    /** Activates a cursor that is already in "My cursors" (not saved again). */
    public static Outcome importBytes(Context ctx, byte[] data, String name) { return importBytes(ctx, data, name, false); }

    /**
     * name = the file's name. save = keep a single cursor in "My cursors" (folder "متفرقة").
     * A ZIP always keeps all of its cursors, in a folder named after the pack.
     */
    public static Outcome importBytes(Context ctx, byte[] data, String name, boolean save) {
        if (data == null || data.length < 4) return Outcome.fail("الملف فارغ");

        if (data[0] == 'P' && data[1] == 'K' && data[2] == 3 && data[3] == 4) return fromZip(ctx, data, name);
        if (data[0] == 'R' && data[1] == 'a' && data[2] == 'r' && data[3] == '!') {
            return Outcome.fail("ملفات RAR غير مدعومة — فكّها وارفع ملف .cur أو .ani، أو استخدم ZIP");
        }
        if (looksLikeHtml(data)) {
            return Outcome.fail("هذا رابط صفحة مو ملف — انسخ رابط التحميل المباشر للملف");
        }

        CursorFormats.Decoded dec;
        if (CursorFormats.isAni(data)) {
            dec = CursorFormats.decodeAni(data);
        } else if (CursorFormats.isIcoCur(data, 0, data.length)) {
            dec = CursorFormats.decodeIcoCurFile(data);
        } else {
            dec = fromImage(data);
        }
        if (dec == null || dec.steps.isEmpty()) return Outcome.fail("صيغة الملف مو مدعومة أو الملف تالف");
        try {
            CustomCursor.save(ctx, dec);
            if (save) CursorLibrary.add(ctx, CursorLibrary.MISC, name, data);
        } catch (IOException e) {
            return Outcome.fail("ما كدرت أحفظ المؤشر");
        }
        return Outcome.ok(dec.durations != null);
    }

    private static CursorFormats.Decoded fromImage(byte[] data) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) return null;
        List<Bitmap> one = new ArrayList<>();
        one.add(b);
        return new CursorFormats.Decoded(one, null, -1f, -1f);
    }

    private static boolean looksLikeHtml(byte[] d) {
        int i = 0;
        while (i < d.length && i < 64 && (d[i] == ' ' || d[i] == '\n' || d[i] == '\r' || d[i] == '\t'
                || (d[i] & 0xff) == 0xEF || (d[i] & 0xff) == 0xBB || (d[i] & 0xff) == 0xBF)) i++;
        return i < d.length && d[i] == '<' && !(i + 4 < d.length && d[i + 1] == 's' && d[i + 2] == 'v' && d[i + 3] == 'g');
    }

    private static boolean wanted(String lower) {
        return lower.endsWith(".cur") || lower.endsWith(".ani") || lower.endsWith(".ico")
                || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif");
    }

    private static int rank(String lower) {
        if (lower.contains("normal") || lower.contains("arrow") || lower.contains("pointer")) return 0;
        if (lower.endsWith(".cur")) return 1;
        if (lower.endsWith(".ani")) return 2;
        return 3;
    }

    /** Reads every file of a ZIP (names may be UTF-8 or an old Windows code page). */
    public static Map<String, byte[]> unzip(byte[] data) throws IOException {
        try {
            return unzip(data, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException badNames) {
            return unzip(data, Charset.forName("IBM437"));
        }
    }

    private static Map<String, byte[]> unzip(byte[] data, Charset cs) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        long total = 0;
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data), cs)) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String full = e.getName().replace('\\', '/');
                if (full.contains("__MACOSX") || full.contains("..")) continue;
                byte[] b = readAll(zin, MAX_ENTRY);
                total += b.length;
                if (total > 60L * 1024 * 1024 || out.size() > 3000) break;
                out.put(full, b);
            }
        }
        return out;
    }

    /** The pack's name: the one folder everything sits in, else the ZIP's file name. */
    private static String packName(Map<String, byte[]> all, String zipName) {
        String top = null;
        for (String k : all.keySet()) {
            int i = k.indexOf('/');
            String t = i > 0 ? k.substring(0, i) : "";
            if (top == null) top = t;
            else if (!top.equals(t)) { top = ""; break; }
        }
        if (top != null && !top.isEmpty()) return top;
        if (zipName != null) {
            String b = zipName.substring(Math.max(zipName.lastIndexOf('/'), zipName.lastIndexOf('\\')) + 1);
            int dot = b.lastIndexOf('.');
            if (dot > 0) b = b.substring(0, dot);
            if (!b.trim().isEmpty()) return b;
        }
        return "حزمة " + new java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(new java.util.Date());
    }

    private static Outcome fromZip(Context ctx, byte[] data, String zipName) {
        Map<String, byte[]> all;
        try {
            all = unzip(data);
        } catch (IOException ex) {
            return Outcome.fail("ملف ZIP تالف");
        }

        // 1) an effects pack inside? install it and switch it on
        String packName = null;
        if (EffectPacks.contains(all)) {
            EffectPack fx = EffectPacks.install(ctx, all, "Effects");
            if (fx != null) {
                packName = fx.name;
                Prefs.get(ctx).edit().putString(EffectPacks.K_PACK, fx.id).apply();
            }
        }

        // 2) cursors inside? (with an effects pack, its PNG frames are not cursors)
        List<String> names = new ArrayList<>();
        List<byte[]> datas = new ArrayList<>();
        for (Map.Entry<String, byte[]> e : all.entrySet()) {
            String full = e.getKey();
            String name = full.substring(full.lastIndexOf('/') + 1);
            String lower = name.toLowerCase(Locale.US);
            if (name.startsWith(".") || !wanted(lower)) continue;
            if (packName != null && !(lower.endsWith(".cur") || lower.endsWith(".ani") || lower.endsWith(".ico"))) continue;
            // keep the list sorted: the normal arrow first, then .cur, then .ani
            int at = 0;
            while (at < names.size() && rank(names.get(at).toLowerCase(Locale.US)) <= rank(lower)) at++;
            names.add(at, name);
            datas.add(at, e.getValue());
            if (names.size() >= 60) break;
        }

        // keep every cursor of the ZIP in "My cursors", in the pack's own folder
        String pack = CursorLibrary.clean(packName(all, zipName), CursorLibrary.MISC);
        for (int i = 0; i < names.size(); i++) CursorLibrary.add(ctx, pack, names.get(i), datas.get(i));

        Outcome o;
        if (names.isEmpty()) {
            if (packName == null) return Outcome.fail("ما لكيت مؤشرات أو تأثيرات داخل ملف ZIP");
            o = new Outcome();                     // effects only
        } else if (names.size() == 1) {
            o = importBytes(ctx, datas.get(0), names.get(0));
        } else {
            o = new Outcome();
            o.names = names;
            o.datas = datas;
        }
        o.packName = packName;
        return o;
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) != -1) {
            bos.write(buf, 0, n);
            if (bos.size() > max) throw new IOException("too large");
        }
        return bos.toByteArray();
    }
}
