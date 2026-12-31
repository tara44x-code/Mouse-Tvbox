package com.tara.mousetvbox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** "My cursors": every cursor file the user imports is kept here so they can switch any time. */
public final class CursorLibrary {

    private CursorLibrary() {}

    public static File dir(Context c) { return new File(c.getFilesDir(), "library"); }

    private static String ext(byte[] d) {
        if (CursorFormats.isAni(d)) return ".ani";
        if (CursorFormats.isIcoCur(d, 0, d.length)) return d.length > 2 && d[2] == 2 ? ".cur" : ".ico";
        if (d.length > 4 && (d[0] & 0xff) == 0x89 && d[1] == 'P') return ".png";
        if (d.length > 3 && (d[0] & 0xff) == 0xFF && (d[1] & 0xff) == 0xD8) return ".jpg";
        if (d.length > 12 && d[0] == 'R' && d[8] == 'W' && d[9] == 'E') return ".webp";
        if (d.length > 3 && d[0] == 'G' && d[1] == 'I' && d[2] == 'F') return ".gif";
        return ".img";
    }

    /** Saves a cursor file (skips an identical copy). name may be null. */
    public static void add(Context c, String name, byte[] data) {
        if (data == null || data.length == 0) return;
        File dir = dir(c);
        if (!dir.exists() && !dir.mkdirs()) return;
        String ext = ext(data);
        String base = name == null ? "" : name;
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) base = base.substring(slash + 1);
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        base = base.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "_").trim();
        if (base.isEmpty()) base = "cursor";
        if (base.length() > 60) base = base.substring(0, 60);

        File[] existing = dir.listFiles();
        if (existing != null) {
            for (File f : existing) {
                if (f.length() == data.length && sameBytes(f, data)) {
                    //noinspection ResultOfMethodCallIgnored
                    f.setLastModified(System.currentTimeMillis());
                    return;
                }
            }
        }
        File out = new File(dir, base + ext);
        for (int i = 2; out.exists(); i++) out = new File(dir, base + "_" + i + ext);
        try (FileOutputStream os = new FileOutputStream(out)) {
            os.write(data);
        } catch (IOException ignored) { }
    }

    private static boolean sameBytes(File f, byte[] data) {
        try {
            return Arrays.equals(read(f), data);
        } catch (IOException e) {
            return false;
        }
    }

    public static byte[] read(File f) throws IOException {
        byte[] b = new byte[(int) f.length()];
        try (InputStream in = new FileInputStream(f)) {
            int off = 0, n;
            while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
        }
        return b;
    }

    /** Newest first. */
    public static List<File> list(Context c) {
        List<File> out = new ArrayList<>();
        File[] files = dir(c).listFiles();
        if (files == null) return out;
        out.addAll(Arrays.asList(files));
        out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    public static String displayName(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    public static boolean isAnimated(File f) {
        return f.getName().toLowerCase(Locale.US).endsWith(".ani");
    }

    /** First picture of the cursor, for the gallery. */
    public static Bitmap preview(File f) {
        try {
            byte[] d = read(f);
            CursorFormats.Decoded dec = null;
            if (CursorFormats.isAni(d)) dec = CursorFormats.decodeAni(d);
            else if (CursorFormats.isIcoCur(d, 0, d.length)) dec = CursorFormats.decodeIcoCurFile(d);
            if (dec != null && !dec.steps.isEmpty()) return dec.steps.get(0);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(d, 0, d.length, bounds);
            while (Math.max(bounds.outWidth, bounds.outHeight) / o.inSampleSize > 256) o.inSampleSize *= 2;
            return BitmapFactory.decodeByteArray(d, 0, d.length, o);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }
}
