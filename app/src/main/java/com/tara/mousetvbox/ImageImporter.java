package com.tara.mousetvbox;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Saves a picture (from the device or from a link) as the custom cursor. */
public final class ImageImporter {

    private static final int MAX_BYTES = 10 * 1024 * 1024;

    private ImageImporter() {}

    /** Downloads an image link. Follows redirects, including http to https. */
    public static boolean importUrl(Context ctx, String link) throws IOException {
        String current = link.trim();
        if (!current.startsWith("http://") && !current.startsWith("https://")) {
            current = "https://" + current;
        }
        for (int i = 0; i < 6; i++) {
            HttpURLConnection con = (HttpURLConnection) new URL(current).openConnection();
            con.setConnectTimeout(15000);
            con.setReadTimeout(20000);
            con.setInstanceFollowRedirects(false);
            con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MouseTvbox/1.0");
            con.setRequestProperty("Accept", "image/*,*/*");
            int code = con.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = con.getHeaderField("Location");
                con.disconnect();
                if (loc == null) throw new IOException("redirect without location");
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code != 200) {
                con.disconnect();
                throw new IOException("HTTP " + code);
            }
            try (InputStream in = con.getInputStream()) {
                return importStream(ctx, in);
            } finally {
                con.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }

    public static boolean importStream(Context ctx, InputStream in) throws IOException {
        byte[] data = readAll(in);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;

        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        if (b == null) return false;

        int max = Math.max(b.getWidth(), b.getHeight());
        if (max > 256) {
            float s = 256f / max;
            b = Bitmap.createScaledBitmap(b,
                    Math.max(1, Math.round(b.getWidth() * s)),
                    Math.max(1, Math.round(b.getHeight() * s)), true);
        }
        File f = CursorRenderer.customFile(ctx);
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        return true;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) != -1) {
            bos.write(buf, 0, n);
            if (bos.size() > MAX_BYTES) throw new IOException("image too large");
        }
        return bos.toByteArray();
    }
}
