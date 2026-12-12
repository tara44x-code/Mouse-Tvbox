package com.tara.mousetvbox;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Colour themes for the app's own screen. */
public final class Theme {

    public static final String K_THEME = "ui_theme";

    public static final String[] NAMES = {"أزرق", "أحمر", "أخضر", "بنفسجي", "ذهبي"};
    private static final int[] PRIMARY = {0xFF00E5FF, 0xFFFF1744, 0xFF39FF14, 0xFFB026FF, 0xFFFFC400};
    private static final int[] SECONDARY = {0xFFFF00E5, 0xFFFFC400, 0xFF00E5FF, 0xFFFF4FD8, 0xFFFF6A00};
    private static final int[] BG_END = {0xFF1A0B2E, 0xFF2A0810, 0xFF06240C, 0xFF1E0833, 0xFF2A1A00};

    private Theme() {}

    public static int index(SharedPreferences sp) {
        return Math.max(0, Math.min(NAMES.length - 1, sp.getInt(K_THEME, 0)));
    }

    public static int primary(SharedPreferences sp) { return PRIMARY[index(sp)]; }
    public static int secondary(SharedPreferences sp) { return SECONDARY[index(sp)]; }
    public static int primaryOf(int i) { return PRIMARY[i]; }

    private static int withAlpha(int color, int alpha) { return (color & 0x00FFFFFF) | (alpha << 24); }

    private static float dp(Context c) { return c.getResources().getDisplayMetrics().density; }

    private static GradientDrawable box(Context c, int fill, int stroke, float strokeDp, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(radiusDp * dp(c));
        g.setColor(fill);
        if (strokeDp > 0) g.setStroke(Math.max(1, Math.round(strokeDp * dp(c))), stroke);
        return g;
    }

    public static Drawable button(Context c, SharedPreferences sp) {
        int p = primary(sp), s = secondary(sp);
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_focused}, box(c, withAlpha(p, 0x40), p, 2, 12));
        d.addState(new int[]{android.R.attr.state_pressed}, box(c, withAlpha(p, 0x60), p, 2, 12));
        d.addState(new int[]{android.R.attr.state_selected}, box(c, withAlpha(s, 0x40), s, 2, 12));
        d.addState(new int[]{}, box(c, 0x14FFFFFF, withAlpha(p, 0x66), 1, 12));
        return d;
    }

    public static Drawable tile(Context c, SharedPreferences sp) {
        int p = primary(sp), s = secondary(sp);
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_focused}, box(c, withAlpha(p, 0x33), p, 3, 14));
        d.addState(new int[]{android.R.attr.state_selected}, box(c, withAlpha(s, 0x33), s, 3, 14));
        d.addState(new int[]{}, box(c, 0x0FFFFFFF, 0x33FFFFFF, 1, 14));
        return d;
    }

    public static Drawable row(Context c, SharedPreferences sp) {
        int p = primary(sp);
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_focused}, box(c, withAlpha(p, 0x26), p, 2, 10));
        d.addState(new int[]{}, box(c, 0x00000000, 0, 0, 10));
        return d;
    }

    public static Drawable card(Context c, SharedPreferences sp) {
        return box(c, 0xD9101026, withAlpha(primary(sp), 0x55), 1, 18);
    }

    public static Drawable background(SharedPreferences sp) {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF07070F, 0xFF0C0A1E, BG_END[index(sp)]});
    }

    /** Recolours a whole view tree according to the chosen theme. */
    public static void apply(Context c, SharedPreferences sp, View root) {
        int p = primary(sp), s = secondary(sp);
        Object tag = root.getTag();
        if ("card".equals(tag)) {
            root.setBackground(card(c, sp));
        } else if ("title".equals(tag) && root instanceof TextView) {
            ((TextView) root).setTextColor(p);
            ((TextView) root).setShadowLayer(12, 0, 0, p);
        } else if ("tile".equals(tag)) {
            root.setBackground(tile(c, sp));
        }
        if (root instanceof Switch) {
            Switch sw = (Switch) root;
            int[][] states = {{android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new ColorStateList(states, new int[]{p, 0xFFB0B4C8}));
            sw.setTrackTintList(new ColorStateList(states, new int[]{withAlpha(p, 0x88), 0x55FFFFFF}));
            sw.setBackground(row(c, sp));
        } else if (root instanceof Button && !"keep".equals(tag)) {
            root.setBackground(button(c, sp));
        } else if (root instanceof SeekBar) {
            SeekBar sb = (SeekBar) root;
            sb.setProgressTintList(ColorStateList.valueOf(p));
            sb.setThumbTintList(ColorStateList.valueOf(s));
            sb.setBackground(row(c, sp));
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) apply(c, sp, g.getChildAt(i));
        }
    }
}
