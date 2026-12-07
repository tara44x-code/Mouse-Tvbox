package com.tara.mousetvbox;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads Windows cursor files: .cur / .ico (static, with hotspot) and .ani (animated).
 * Handles PNG-compressed entries and classic BMP entries (1, 4, 8, 16, 24, 32 bit).
 */
public final class CursorFormats {

    /** One picture with its click point in pixels (-1 when the file has none). */
    public static final class Frame {
        public final Bitmap bmp;
        public final float hotX, hotY;

        Frame(Bitmap b, float x, float y) { bmp = b; hotX = x; hotY = y; }
    }

    /** A decoded cursor: one or more steps, durations in ms (null if static). */
    public static final class Decoded {
        public final List<Bitmap> steps;
        public final int[] durations;
        public final float hotFx, hotFy;   // hotspot as a fraction of the first frame, -1 if unknown

        public Decoded(List<Bitmap> steps, int[] durations, float hotFx, float hotFy) {
            this.steps = steps;
            this.durations = durations;
            this.hotFx = hotFx;
            this.hotFy = hotFy;
        }
    }

    private CursorFormats() {}

    private static int u16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }

    private static int s32(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | (b[o + 3] << 24);
    }

    public static boolean isIcoCur(byte[] d, int off, int len) {
        if (len < 6 || off + 6 > d.length) return false;
        int type = u16(d, off + 2);
        return u16(d, off) == 0 && (type == 1 || type == 2) && u16(d, off + 4) > 0 && u16(d, off + 4) < 256;
    }

    public static boolean isAni(byte[] d) {
        return d.length >= 12 && d[0] == 'R' && d[1] == 'I' && d[2] == 'F' && d[3] == 'F'
                && d[8] == 'A' && d[9] == 'C' && d[10] == 'O' && d[11] == 'N';
    }

    private static boolean isPng(byte[] d, int o) {
        return o + 4 <= d.length && (d[o] & 0xff) == 0x89 && d[o + 1] == 'P' && d[o + 2] == 'N' && d[o + 3] == 'G';
    }

    /** Static .cur / .ico file. */
    public static Decoded decodeIcoCurFile(byte[] d) {
        Frame f = decodeIcoCur(d, 0, d.length);
        if (f == null) return null;
        List<Bitmap> one = new ArrayList<>();
        one.add(f.bmp);
        return new Decoded(one, null, frac(f.hotX, f.bmp.getWidth()), frac(f.hotY, f.bmp.getHeight()));
    }

    private static float frac(float v, int size) {
        if (v < 0 || size <= 0) return -1f;
        return Math.max(0f, Math.min(1f, v / size));
    }

    /** Picks the biggest image inside an ICO/CUR container. */
    public static Frame decodeIcoCur(byte[] d, int off, int len) {
        if (!isIcoCur(d, off, len)) return null;
        int end = Math.min(d.length, off + len);
        int type = u16(d, off + 2);
        int count = u16(d, off + 4);
        int best = -1;
        long bestScore = -1;
        for (int i = 0; i < count; i++) {
            int e = off + 6 + 16 * i;
            if (e + 16 > end) break;
            int w = d[e] & 0xff;
            if (w == 0) w = 256;
            int h = d[e + 1] & 0xff;
            if (h == 0) h = 256;
            int bpp = type == 1 ? u16(d, e + 6) : 0;
            long score = (long) w * h * 64 + bpp;
            if (score > bestScore) {
                bestScore = score;
                best = e;
            }
        }
        if (best < 0) return null;
        int entryW = d[best] & 0xff;
        if (entryW == 0) entryW = 256;
        int entryH = d[best + 1] & 0xff;
        if (entryH == 0) entryH = 256;
        int size = s32(d, best + 8);
        int img = off + s32(d, best + 12);
        if (img < off || size <= 0 || img >= end) return null;
        size = Math.min(size, end - img);

        Bitmap bmp;
        if (isPng(d, img)) {
            bmp = BitmapFactory.decodeByteArray(d, img, size);
        } else {
            bmp = decodeDib(d, img, img + size);
        }
        if (bmp == null) return null;

        float hx = -1, hy = -1;
        if (type == 2) {
            hx = u16(d, best + 4) * (bmp.getWidth() / (float) entryW);
            hy = u16(d, best + 6) * (bmp.getHeight() / (float) entryH);
        }
        return new Frame(bmp, hx, hy);
    }

    /** A BMP without file header, as stored inside ICO/CUR (height is doubled: color + mask). */
    private static Bitmap decodeDib(byte[] d, int o, int end) {
        if (o + 40 > end) return null;
        int hs = s32(d, o);
        int w = s32(d, o + 4);
        int h2 = s32(d, o + 8);
        int bpp = u16(d, o + 14);
        int comp = s32(d, o + 16);
        int clrUsed = s32(d, o + 32);
        if (comp != 0 && comp != 3) return null;
        int h = Math.abs(h2) / 2;
        boolean bottomUp = h2 > 0;
        if (w <= 0 || h <= 0 || w > 1024 || h > 1024) return null;
        if (bpp != 1 && bpp != 4 && bpp != 8 && bpp != 16 && bpp != 24 && bpp != 32) return null;

        int p = o + hs;
        if (comp == 3 && hs == 40) p += 12;

        int[] pal = null;
        if (bpp <= 8) {
            int n = clrUsed > 0 && clrUsed <= 256 ? clrUsed : (1 << bpp);
            if (p + n * 4 > end) return null;
            pal = new int[n];
            for (int i = 0; i < n; i++) {
                pal[i] = 0xFF000000 | ((d[p + 2] & 0xff) << 16) | ((d[p + 1] & 0xff) << 8) | (d[p] & 0xff);
                p += 4;
            }
        }

        int stride = ((w * bpp + 31) / 32) * 4;
        int xorStart = p;
        if (xorStart + stride * h > end) return null;
        int maskStride = ((w + 31) / 32) * 4;
        int andStart = xorStart + stride * h;
        boolean hasMask = andStart + maskStride * h <= end;

        int[] px = new int[w * h];
        boolean anyAlpha = false;
        for (int y = 0; y < h; y++) {
            int row = bottomUp ? (h - 1 - y) : y;
            int rp = xorStart + row * stride;
            for (int x = 0; x < w; x++) {
                int c;
                switch (bpp) {
                    case 32: {
                        int q = rp + x * 4;
                        int a = d[q + 3] & 0xff;
                        if (a != 0) anyAlpha = true;
                        c = (a << 24) | ((d[q + 2] & 0xff) << 16) | ((d[q + 1] & 0xff) << 8) | (d[q] & 0xff);
                        break;
                    }
                    case 24: {
                        int q = rp + x * 3;
                        c = 0xFF000000 | ((d[q + 2] & 0xff) << 16) | ((d[q + 1] & 0xff) << 8) | (d[q] & 0xff);
                        break;
                    }
                    case 16: {
                        int v = u16(d, rp + x * 2);
                        int r = ((v >> 10) & 31) * 255 / 31;
                        int g = ((v >> 5) & 31) * 255 / 31;
                        int b = (v & 31) * 255 / 31;
                        c = 0xFF000000 | (r << 16) | (g << 8) | b;
                        break;
                    }
                    case 8:
                        c = palette(pal, d[rp + x] & 0xff);
                        break;
                    case 4:
                        c = palette(pal, ((d[rp + x / 2] & 0xff) >> ((x % 2 == 0) ? 4 : 0)) & 0x0F);
                        break;
                    default: // 1
                        c = palette(pal, ((d[rp + x / 8] & 0xff) >> (7 - x % 8)) & 1);
                        break;
                }
                px[y * w + x] = c;
            }
        }

        boolean useMask = bpp != 32 || !anyAlpha;
        if (useMask) {
            for (int y = 0; y < h; y++) {
                int row = bottomUp ? (h - 1 - y) : y;
                for (int x = 0; x < w; x++) {
                    int i = y * w + x;
                    int c = px[i] | 0xFF000000;
                    if (hasMask) {
                        int bit = ((d[andStart + row * maskStride + x / 8] & 0xff) >> (7 - x % 8)) & 1;
                        if (bit == 1) c = 0;   // transparent (inverted pixels are shown as transparent)
                    }
                    px[i] = c;
                }
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    private static int palette(int[] pal, int i) {
        if (pal == null || i < 0 || i >= pal.length) return 0xFF000000;
        return pal[i];
    }

    /** Animated .ani (RIFF ACON). */
    public static Decoded decodeAni(byte[] d) {
        if (!isAni(d)) return null;
        int nSteps = 0, rate = 10;
        int[] rates = null, seq = null;
        List<Frame> frames = new ArrayList<>();

        int p = 12;
        while (p + 8 <= d.length) {
            String id = new String(d, p, 4, StandardCharsets.US_ASCII);
            int sz = s32(d, p + 4);
            int body = p + 8;
            if (sz < 0 || body + sz > d.length) sz = d.length - body;

            if (id.equals("anih") && sz >= 36) {
                nSteps = s32(d, body + 8);
                rate = s32(d, body + 28);
            } else if (id.equals("rate")) {
                rates = new int[sz / 4];
                for (int i = 0; i < rates.length; i++) rates[i] = s32(d, body + i * 4);
            } else if (id.equals("seq ")) {
                seq = new int[sz / 4];
                for (int i = 0; i < seq.length; i++) seq[i] = s32(d, body + i * 4);
            } else if (id.equals("LIST") && sz >= 4
                    && new String(d, body, 4, StandardCharsets.US_ASCII).equals("fram")) {
                int q = body + 4;
                int listEnd = body + sz;
                while (q + 8 <= listEnd) {
                    String sid = new String(d, q, 4, StandardCharsets.US_ASCII);
                    int ssz = s32(d, q + 4);
                    if (ssz < 0 || q + 8 + ssz > listEnd) ssz = listEnd - q - 8;
                    if (sid.equals("icon") && ssz > 0) {
                        Frame f = decodeIcoCur(d, q + 8, ssz);
                        if (f == null) {
                            Bitmap b = BitmapFactory.decodeByteArray(d, q + 8, ssz);
                            if (b != null) f = new Frame(b, -1, -1);
                        }
                        if (f != null) frames.add(f);
                    }
                    q += 8 + ssz + (ssz & 1);
                    if (frames.size() > 300) break;
                }
            }
            p = body + sz + (sz & 1);
        }
        if (frames.isEmpty()) return null;

        int n = seq != null ? seq.length : (nSteps > 0 ? nSteps : frames.size());
        n = Math.max(1, Math.min(n, 240));
        List<Bitmap> steps = new ArrayList<>();
        int[] dur = new int[n];
        for (int s = 0; s < n; s++) {
            int fi = seq != null ? seq[s] : s % frames.size();
            if (fi < 0 || fi >= frames.size()) fi = 0;
            steps.add(frames.get(fi).bmp);
            int r = rates != null && s < rates.length ? rates[s] : rate;
            if (r <= 0) r = 10;
            dur[s] = Math.max(16, r * 1000 / 60);   // jiffies (1/60 s) to ms
        }
        Frame first = frames.get(0);
        float hx = frac(first.hotX, first.bmp.getWidth());
        float hy = frac(first.hotY, first.bmp.getHeight());
        return new Decoded(steps, steps.size() > 1 ? dur : null, hx, hy);
    }
}
