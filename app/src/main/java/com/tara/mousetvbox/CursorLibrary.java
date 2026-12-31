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

/**
 * "My cursors": every cursor the user imports is kept here, one folder per pack
 * (each ZIP becomes its own folder; single files go to "متفرقة").
 */
public final class CursorLibrary {

    public static final String MISC = "متفرقة";

    private CursorLibrary() {}

    public static File dir(Context c) { return new File(c.getFilesDir(), "library"); }

    public static final class Pack {
        public final String name;
        public final File dir;
        public final List<File> files;

        Pack(String name, File dir, List<File> files) {
            this.name = name;
            this.dir = dir;
            this.files = files;
        }
    }

    /** A name that is safe as a folder or file name (Arabic is fine). */
    public static String clean(String s, String fallback) {
        if (s == null) s = "";
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0 && slash == s.length() - 1) s = s.substring(0, slash);
        s = s.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "_").trim();
        while (s.startsWith(".")) s = s.substring(1);
        if (s.length() > 60) s = s.substring(0, 60).trim();
        return s.isEmpty() ? fallback : s;
    }

    private static String ext(byte[] d) {
        if (CursorFormats.isAni(d)) return ".ani";
        if (CursorFormats.isIcoCur(d, 0, d.length)) return d.length > 2 && d[2] == 2 ? ".cur" : ".ico";
        if (d.length > 4 && (d[0] & 0xff) == 0x89 && d[1] == 'P') return ".png";
        if (d.length > 3 && (d[0] & 0xff) == 0xFF && (d[1] & 0xff) == 0xD8) return ".jpg";
        if (d.length > 12 && d[0] == 'R' && d[8] == 'W' && d[9] == 'E') return ".webp";
        if (d.length > 3 && d[0] == 'G' && d[1] == 'I' && d[2] == 'F') return ".gif";
        return ".img";
    }

    /** Saves a cursor file into a pack folder (skips an identical copy there). */
    public static void add(Context c, String pack, String name, byte[] data) {
        if (data == null || data.length == 0) return;
        File dir = new File(dir(c), clean(pack, MISC));
        if (!dir.exists() && !dir.mkdirs()) return;
        String ext = ext(data);
        String base = name == null ? "" : name;
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) base = base.substring(slash + 1);
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        base = clean(base, "cursor");

        File[] existing = dir.listFiles();
        if (existing != null) {
            for (File f : existing) {
                if (f.length() == data.length && sameBytes(f, data)) {
                    //noinspection ResultOfMethodCallIgnored
                    dir.setLastModified(System.currentTimeMillis());
                    return;
                }
            }
        }
        File out = new File(dir, base + ext);
        for (int i = 2; out.exists(); i++) out = new File(dir, base + "_" + i + ext);
        try (FileOutputStream os = new FileOutputStream(out)) {
            os.write(data);
        } catch (IOException ignored) { }
        //noinspection ResultOfMethodCallIgnored
        dir.setLastModified(System.currentTimeMillis());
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

    /** Older versions kept files straight in library/: move them into "متفرقة". */
    private static void migrate(Context c) {
        File root = dir(c);
        File[] files = root.listFiles();
        if (files == null) return;
        File misc = new File(root, MISC);
        for (File f : files) {
            if (!f.isFile()) continue;
            if (!misc.exists() && !misc.mkdirs()) return;
            //noinspection ResultOfMethodCallIgnored
            f.renameTo(new File(misc, f.getName()));
        }
    }

    private static int rank(String lower) {
        if (lower.contains("normal") || lower.contains("arrow") || lower.contains("pointer")) return 0;
        if (lower.endsWith(".ani")) return 1;
        if (lower.endsWith(".cur")) return 2;
        return 3;
    }

    /** Packs, newest first; inside a pack the main arrow comes first. */
    public static List<Pack> packs(Context c) {
        migrate(c);
        List<Pack> out = new ArrayList<>();
        File[] dirs = dir(c).listFiles();
        if (dirs == null) return out;
        Arrays.sort(dirs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            File[] files = d.listFiles();
            if (files == null || files.length == 0) continue;
            List<File> list = new ArrayList<>(Arrays.asList(files));
            list.sort((a, b) -> {
                int r = Integer.compare(rank(a.getName().toLowerCase(Locale.US)), rank(b.getName().toLowerCase(Locale.US)));
                return r != 0 ? r : a.getName().compareToIgnoreCase(b.getName());
            });
            out.add(new Pack(d.getName(), d, list));
        }
        return out;
    }

    public static void deletePack(Pack p) {
        for (File f : p.files) //noinspection ResultOfMethodCallIgnored
            f.delete();
        //noinspection ResultOfMethodCallIgnored
        p.dir.delete();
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
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(d, 0, d.length, bounds);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / o.inSampleSize > 256) o.inSampleSize *= 2;
            return BitmapFactory.decodeByteArray(d, 0, d.length, o);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }
}
