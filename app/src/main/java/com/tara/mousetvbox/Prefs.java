package com.tara.mousetvbox;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** All user settings in one place. The service and the screen share them. */
public final class Prefs {

    public static final String NAME = "mouse_prefs";

    public static final String K_ENABLED = "enabled";
    public static final String K_CURSOR = "cursor";
    public static final String K_SIZE = "size_dp";
    public static final String K_OPACITY = "opacity";
    public static final String K_COLOR = "color";
    public static final String K_GLOW = "glow";
    public static final String K_CLICK_FX = "click_fx";
    public static final String K_SPEED = "speed";
    public static final String K_ACCEL = "accel";
    public static final String K_TOGGLE_KEY = "toggle_key";
    public static final String K_MODE = "mode";
    public static final String K_HOTSPOT_CENTER = "hotspot_center";
    public static final String K_CUSTOM_VER = "custom_ver";
    public static final String K_NATIVE = "native_pointer";
    public static final String K_HIDE_SECS = "hide_secs";
    public static final String K_DOUBLE_CLICK = "double_click";
    public static final String K_CLICK_SPEED = "click_speed";
    public static final int SPEED_FAST = 0, SPEED_NORMAL = 1, SPEED_STRONG = 2;
    public static final String K_HIDE_APPS = "hide_apps";
    public static final String K_TRAIL = "trail";
    public static final int[] TRAIL_MS = {0, 150, 300, 500};
    public static final String K_SCROLL_SPEED = "scroll_speed";
    public static final String K_SCROLL_REVERSE = "scroll_reverse";
    public static final String K_SCROLL_SMOOTH = "scroll_smooth";

    /** Video apps that hide the cursor straight away (only matters if installed). */
    public static final Set<String> DEFAULT_HIDE_APPS = new HashSet<>(Arrays.asList(
            "com.google.android.youtube", "com.google.android.youtube.tv", "com.google.android.youtube.tvkids",
            "com.netflix.ninja", "com.netflix.mediaclient", "org.xbmc.kodi", "org.videolan.vlc",
            "com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.pro", "com.nst.iptvsmarterstvbox",
            "com.amazon.avod.thirdpartyclient", "com.disney.disneyplus", "net.mbc.shahid",
            "com.google.android.videos", "com.plexapp.android", "is.xyz.mpv"));
    public static final int[] HIDE_CHOICES = {0, 3, 5, 10, 30};

    public static final String MODE_AUTO = "auto";
    public static final String MODE_MOUSE = "mouse";
    public static final String MODE_REMOTE = "remote";

    public static final int SIZE_MIN = 12;
    public static final int OPACITY_MIN = 20;
    public static final int SPEED_MIN = 1;

    private Prefs() {}

    public static SharedPreferences get(Context c) {
        return c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static boolean enabled(SharedPreferences sp) { return sp.getBoolean(K_ENABLED, true); }
    public static String cursor(SharedPreferences sp) { return sp.getString(K_CURSOR, "arrow_white"); }
    public static int sizeDp(SharedPreferences sp) { return sp.getInt(K_SIZE, 32); }
    public static int opacity(SharedPreferences sp) { return sp.getInt(K_OPACITY, 100); }
    public static int color(SharedPreferences sp) { return sp.getInt(K_COLOR, 0xFF00E5FF); }
    public static boolean glow(SharedPreferences sp) { return sp.getBoolean(K_GLOW, true); }
    public static boolean clickFx(SharedPreferences sp) { return sp.getBoolean(K_CLICK_FX, true); }
    public static int speed(SharedPreferences sp) { return sp.getInt(K_SPEED, 8); }
    public static boolean accel(SharedPreferences sp) { return sp.getBoolean(K_ACCEL, true); }
    public static int toggleKey(SharedPreferences sp) { return sp.getInt(K_TOGGLE_KEY, KeyEvent.KEYCODE_MENU); }
    public static String mode(SharedPreferences sp) { return sp.getString(K_MODE, MODE_AUTO); }
    public static boolean hotspotCenter(SharedPreferences sp) { return sp.getBoolean(K_HOTSPOT_CENTER, false); }
    public static boolean nativePointer(SharedPreferences sp) { return sp.getBoolean(K_NATIVE, true); }
    /** Seconds without movement before the cursor hides; 0 = never. */
    public static int hideSecs(SharedPreferences sp) { return sp.getInt(K_HIDE_SECS, 5); }
    /** Off = one click (default). On = every click becomes a double click. */
    public static boolean doubleClick(SharedPreferences sp) { return sp.getBoolean(K_DOUBLE_CLICK, false); }
    /** 0 = fast, 1 = normal, 2 = strong (slower but never missed). */
    public static int clickSpeed(SharedPreferences sp) { return sp.getInt(K_CLICK_SPEED, SPEED_NORMAL); }
    public static Set<String> hideApps(SharedPreferences sp) {
        return new HashSet<>(sp.getStringSet(K_HIDE_APPS, DEFAULT_HIDE_APPS));
    }
    /** Index into TRAIL_MS: 0 = off. */
    public static int trail(SharedPreferences sp) { return Math.max(0, Math.min(3, sp.getInt(K_TRAIL, 0))); }
    /** 1..10, 5 = normal. */
    public static int scrollSpeed(SharedPreferences sp) { return Math.max(1, Math.min(10, sp.getInt(K_SCROLL_SPEED, 5))); }
    public static boolean scrollReverse(SharedPreferences sp) { return sp.getBoolean(K_SCROLL_REVERSE, false); }
    public static boolean scrollSmooth(SharedPreferences sp) { return sp.getBoolean(K_SCROLL_SMOOTH, false); }

    public static String keyName(int code) {
        String s = KeyEvent.keyCodeToString(code);
        if (s.startsWith("KEYCODE_")) s = s.substring(8);
        return s.replace('_', ' ');
    }
}
