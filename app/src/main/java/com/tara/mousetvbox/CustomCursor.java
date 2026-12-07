package com.tara.mousetvbox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;

/** Saves and loads the user's own cursor (static or animated) in app storage. */
public final class CustomCursor {

    public static final class Loaded {
        public final Bitmap[] steps;
        public final int[] durations;     // null when static
        public final float hotFx, hotFy;  // -1 when the file had no click point

        Loaded(Bitmap[] s, int[] d, float x, float y) { steps = s; durations = d; hotFx = x; hotFy = y; }
    }

    private CustomCursor() {}

    private static File dir(Context c) { return new File(c.getFilesDir(), "custom"); }

    private static File legacy(Context c) { return new File(c.getFilesDir(), "custom_cursor.png"); }

    public static boolean exists(Context c) {
        return new File(dir(c), "meta.txt").exists() || legacy(c).exists();
    }

    public static boolean isAnimated(Context c) {
        Loaded l = load(c);
        return l != null && l.durations != null;
    }

    public static void save(Context c, CursorFormats.Decoded dec) throws IOException {
        File dir = dir(c);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("mkdir");
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
            f.delete();
        //noinspection ResultOfMethodCallIgnored
        legacy(c).delete();

        IdentityHashMap<Bitmap, Integer> index = new IdentityHashMap<>();
        StringBuilder meta = new StringBuilder("v1\n");
        meta.append(String.format(Locale.US, "%f %f\n", dec.hotFx, dec.hotFy));
        meta.append(dec.steps.size()).append('\n');
        for (int s = 0; s < dec.steps.size(); s++) {
            Bitmap b = dec.steps.get(s);
            Integer fi = index.get(b);
            if (fi == null) {
                fi = index.size();
                index.put(b, fi);
                writePng(limit(b, 256), new File(dir, "frame_" + fi + ".png"));
            }
            int dur = dec.durations != null && s < dec.durations.length ? dec.durations[s] : 0;
            meta.append(fi).append(' ').append(dur).append('\n');
        }
        try (FileWriter w = new FileWriter(new File(dir, "meta.txt"))) {
            w.write(meta.toString());
        }
    }

    private static Bitmap limit(Bitmap b, int max) {
        int m = Math.max(b.getWidth(), b.getHeight());
        if (m <= max) return b;
        float s = max / (float) m;
        return Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)),
                Math.max(1, Math.round(b.getHeight() * s)), true);
    }

    private static void writePng(Bitmap b, File f) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    public static Loaded load(Context c) {
        File dir = dir(c);
        File meta = new File(dir, "meta.txt");
        if (!meta.exists()) {
            Bitmap b = BitmapFactory.decodeFile(legacy(c).getAbsolutePath());
            return b == null ? null : new Loaded(new Bitmap[]{b}, null, -1f, -1f);
        }
        try (BufferedReader r = new BufferedReader(new FileReader(meta))) {
            r.readLine(); // version
            String[] hot = r.readLine().trim().split(" ");
            float hx = Float.parseFloat(hot[0]);
            float hy = Float.parseFloat(hot[1]);
            int n = Integer.parseInt(r.readLine().trim());
            List<Bitmap> cache = new ArrayList<>();
            Bitmap[] steps = new Bitmap[n];
            int[] dur = new int[n];
            for (int s = 0; s < n; s++) {
                String[] parts = r.readLine().trim().split(" ");
                int fi = Integer.parseInt(parts[0]);
                dur[s] = Integer.parseInt(parts[1]);
                while (cache.size() <= fi) cache.add(null);
                Bitmap b = cache.get(fi);
                if (b == null) {
                    b = BitmapFactory.decodeFile(new File(dir, "frame_" + fi + ".png").getAbsolutePath());
                    if (b == null) return null;
                    cache.set(fi, b);
                }
                steps[s] = b;
            }
            if (n == 0) return null;
            return new Loaded(steps, n > 1 ? dur : null, hx, hy);
        } catch (Exception e) {
            return null;
        }
    }
}
