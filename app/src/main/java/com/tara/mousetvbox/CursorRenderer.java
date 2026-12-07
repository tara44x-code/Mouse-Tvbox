package com.tara.mousetvbox;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import java.io.File;

/** Draws every cursor style into a bitmap, with its click point (hotspot). */
public final class CursorRenderer {

    public static final String[] IDS = {
            "arrow_white", "arrow_black", "arrow_neon", "arrow_neon_fill",
            "ring", "crosshair", "dot", "custom"
    };
    public static final String[] NAMES = {
            "أبيض كلاسيكي", "أسود كلاسيكي", "نيون مفرّغ", "نيون مملوء",
            "حلقة", "تصويب", "نقطة", "مخصص"
    };

    public static final class Result {
        public final Bitmap bitmap;
        public final float hotX, hotY;

        Result(Bitmap b, float x, float y) { bitmap = b; hotX = x; hotY = y; }
    }

    // Classic PC arrow, on a 20-unit-tall grid.
    private static final float[][] ARROW = {
            {0f, 0f}, {0f, 17f}, {4.2f, 13.2f}, {6.9f, 19.4f},
            {9.4f, 18.3f}, {6.7f, 12.3f}, {12.2f, 12.3f}
    };

    private CursorRenderer() {}

    public static File customFile(Context c) {
        return new File(c.getFilesDir(), "custom_cursor.png");
    }

    /** Render using the saved settings. */
    public static Result render(Context c, SharedPreferences sp) {
        float d = c.getResources().getDisplayMetrics().density;
        int px = Math.max(8, Math.round(Prefs.sizeDp(sp) * d));
        return render(c, Prefs.cursor(sp), px, Prefs.color(sp), Prefs.glow(sp), Prefs.hotspotCenter(sp));
    }

    public static Result render(Context c, String id, int sizePx, int color, boolean glow, boolean hotspotCenter) {
        int pad = glow ? Math.round(sizePx * 0.35f) + 2 : Math.max(2, Math.round(sizePx * 0.08f));
        Result base;
        switch (id) {
            case "arrow_black":
                base = arrow(sizePx, pad, Color.BLACK, Color.WHITE, 1.1f);
                break;
            case "arrow_neon":
                base = arrow(sizePx, pad, (color & 0x00FFFFFF) | 0x33000000, color, 1.5f);
                break;
            case "arrow_neon_fill":
                base = arrow(sizePx, pad, color, Color.WHITE, 0.9f);
                break;
            case "ring":
                base = ring(sizePx, pad, color);
                break;
            case "crosshair":
                base = crosshair(sizePx, pad, color);
                break;
            case "dot":
                base = dot(sizePx, pad, color);
                break;
            case "custom":
                base = custom(c, sizePx, pad, hotspotCenter);
                if (base == null) base = arrow(sizePx, pad, Color.WHITE, Color.BLACK, 1.1f);
                break;
            case "arrow_white":
            default:
                base = arrow(sizePx, pad, Color.WHITE, Color.BLACK, 1.1f);
                break;
        }
        if (!glow) return base;
        return new Result(addGlow(base.bitmap, color, pad), base.hotX, base.hotY);
    }

    private static Paint fill(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        return p;
    }

    private static Paint stroke(int color, float w) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(w);
        p.setColor(color);
        return p;
    }

    private static Result arrow(int size, int pad, int fillColor, int strokeColor, float strokeUnits) {
        float s = size / 20f;
        int w = Math.round(13f * s) + pad * 2;
        int h = size + pad * 2;
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Path p = new Path();
        for (int i = 0; i < ARROW.length; i++) {
            float x = pad + ARROW[i][0] * s;
            float y = pad + ARROW[i][1] * s;
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.close();
        cv.drawPath(p, fill(fillColor));
        cv.drawPath(p, stroke(strokeColor, Math.max(1f, strokeUnits * s)));
        return new Result(b, pad, pad);
    }

    private static Result ring(int size, int pad, int color) {
        int dim = size + pad * 2;
        Bitmap b = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float c = dim / 2f;
        cv.drawCircle(c, c, size * 0.38f, stroke(color, Math.max(2f, size * 0.1f)));
        cv.drawCircle(c, c, size * 0.38f, stroke(0x88FFFFFF, Math.max(1f, size * 0.03f)));
        cv.drawCircle(c, c, Math.max(1.5f, size * 0.07f), fill(Color.WHITE));
        return new Result(b, c, c);
    }

    private static Result crosshair(int size, int pad, int color) {
        int dim = size + pad * 2;
        Bitmap b = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float c = dim / 2f;
        float r = size / 2f;
        float gap = size * 0.14f;
        Paint outline = stroke(0xAA000000, Math.max(3f, size * 0.11f));
        Paint line = stroke(color, Math.max(1.5f, size * 0.06f));
        for (Paint p : new Paint[]{outline, line}) {
            cv.drawLine(c - r, c, c - gap, c, p);
            cv.drawLine(c + gap, c, c + r, c, p);
            cv.drawLine(c, c - r, c, c - gap, p);
            cv.drawLine(c, c + gap, c, c + r, p);
            cv.drawCircle(c, c, size * 0.3f, p);
        }
        cv.drawCircle(c, c, Math.max(1.2f, size * 0.035f), fill(Color.WHITE));
        return new Result(b, c, c);
    }

    private static Result dot(int size, int pad, int color) {
        int dim = size + pad * 2;
        Bitmap b = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float c = dim / 2f;
        float r = Math.max(3f, size * 0.22f);
        cv.drawCircle(c, c, r, fill(color));
        cv.drawCircle(c, c, r, stroke(Color.WHITE, Math.max(1f, size * 0.05f)));
        return new Result(b, c, c);
    }

    private static Result custom(Context ctx, int size, int pad, boolean center) {
        File f = customFile(ctx);
        if (!f.exists()) return null;
        Bitmap src = BitmapFactory.decodeFile(f.getAbsolutePath());
        if (src == null) return null;
        int max = Math.max(src.getWidth(), src.getHeight());
        float sc = size / (float) max;
        int w = Math.max(1, Math.round(src.getWidth() * sc));
        int h = Math.max(1, Math.round(src.getHeight() * sc));
        Bitmap scaled = Bitmap.createScaledBitmap(src, w, h, true);
        Bitmap b = Bitmap.createBitmap(w + pad * 2, h + pad * 2, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawBitmap(scaled, pad, pad, new Paint(Paint.FILTER_BITMAP_FLAG));
        if (center) return new Result(b, pad + w / 2f, pad + h / 2f);
        return new Result(b, pad, pad);
    }

    /** Neon glow: a blurred copy of the shape, tinted, drawn behind it. */
    private static Bitmap addGlow(Bitmap src, int color, int pad) {
        float radius = Math.max(2f, pad * 0.55f);
        Paint blur = new Paint();
        blur.setMaskFilter(new BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL));
        int[] off = new int[2];
        Bitmap alpha = src.extractAlpha(blur, off);
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
        tint.setColor(color);
        cv.drawBitmap(alpha, off[0], off[1], tint);
        cv.drawBitmap(alpha, off[0], off[1], tint);
        cv.drawBitmap(src, 0, 0, null);
        alpha.recycle();
        return out;
    }
}
