package com.tara.mousetvbox;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Self-update from the public GitHub releases of this repository.
 * No keys or tokens: the GitHub API serves public releases to anyone.
 */
public final class Updater {

    public static final String REPO = "tara44x-code/Mouse-Tvbox";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    public static final String RELEASES_PAGE = "https://github.com/" + REPO + "/releases/latest";

    public static final String K_AUTO = "auto_update";
    private static final String K_LAST_CHECK = "update_last_check";
    private static final String K_NOTIFIED = "update_notified_code";
    public static final String EXTRA_SHOW_UPDATE = "show_update";

    private static final String CHANNEL = "updates";
    private static final long DAY = 24L * 60 * 60 * 1000;

    public static final class Info {
        public int code;
        public String name;
        public String notes;
        public String apkUrl;
    }

    public interface Progress { void on(int percent); }

    private Updater() {}

    public static boolean autoEnabled(SharedPreferences sp) { return sp.getBoolean(K_AUTO, true); }

    public static int currentCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public static String currentName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** Checks GitHub (network: call off the main thread). */
    public static Info fetchLatest() throws IOException {
        HttpURLConnection con = open(API);
        con.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            int code = con.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            String body;
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                body = bos.toString("UTF-8");
            }
            JSONObject o = new JSONObject(body);
            Info info = new Info();
            String tag = o.optString("tag_name", "");
            info.name = tag.startsWith("v") ? tag.substring(1) : tag;
            int dot = tag.lastIndexOf('.');
            info.code = Integer.parseInt(tag.substring(dot + 1).replaceAll("[^0-9]", ""));
            info.notes = cleanNotes(o.optString("body", ""));
            JSONArray assets = o.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    if (a.optString("name", "").toLowerCase().endsWith(".apk")) {
                        info.apkUrl = a.optString("browser_download_url", null);
                        break;
                    }
                }
            }
            if (info.apkUrl == null) throw new IOException("no apk");
            return info;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        } finally {
            con.disconnect();
        }
    }

    /** Keeps only the first part of the commit message (drops sign-off lines). */
    private static String cleanNotes(String s) {
        StringBuilder out = new StringBuilder();
        for (String line : s.split("\n")) {
            String t = line.trim();
            if (t.startsWith("Co-Authored-By") || t.startsWith("Claude-Session")) continue;
            out.append(line).append('\n');
        }
        String r = out.toString().trim();
        return r.length() > 900 ? r.substring(0, 900) + "…" : r;
    }

    public static boolean isNewer(Context c, Info info) {
        return info != null && info.code > currentCode(c);
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(15000);
        con.setReadTimeout(30000);
        con.setInstanceFollowRedirects(false);
        con.setRequestProperty("User-Agent", "MouseTvbox-Updater");
        return con;
    }

    /** Downloads the APK into app storage, following GitHub's redirects. */
    public static File download(Context c, String url, Progress progress) throws IOException {
        String current = url;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection con = open(current);
            int code = con.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = con.getHeaderField("Location");
                con.disconnect();
                if (loc == null) throw new IOException("bad redirect");
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code != 200) {
                con.disconnect();
                throw new IOException("HTTP " + code);
            }
            long total = con.getContentLength();
            File out = UpdateProvider.file(c);
            File tmp = new File(out.getParentFile(), "download.tmp");
            try (InputStream in = con.getInputStream(); OutputStream os = new FileOutputStream(tmp)) {
                byte[] buf = new byte[32768];
                long done = 0;
                int n, last = -1;
                while ((n = in.read(buf)) != -1) {
                    os.write(buf, 0, n);
                    done += n;
                    if (total > 0 && progress != null) {
                        int pct = (int) (done * 100 / total);
                        if (pct != last) {
                            last = pct;
                            progress.on(pct);
                        }
                    }
                }
            } finally {
                con.disconnect();
            }
            if (tmp.length() < 10_000) throw new IOException("file too small");
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            if (!tmp.renameTo(out)) throw new IOException("rename");
            return out;
        }
        throw new IOException("too many redirects");
    }

    /**
     * Opens the system installer. Returns false if Android 8+ first needs the
     * "install unknown apps" switch for this app (the settings page is opened instead).
     */
    public static boolean install(Activity a) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (RuntimeException ignored) { }
            return false;
        }
        Intent i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
        i.setDataAndType(UpdateProvider.uri(), "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        i.putExtra(Intent.EXTRA_RETURN_RESULT, false);
        try {
            a.startActivity(i);
        } catch (RuntimeException e) {
            Intent v = new Intent(Intent.ACTION_VIEW);
            v.setDataAndType(UpdateProvider.uri(), "application/vnd.android.package-archive");
            v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(v);
        }
        return true;
    }

    // ------------------------------------------------------------------ background check (from the service)

    /** At most once a day: if a newer version exists, show one notification for it. */
    public static void backgroundCheck(final Context c) {
        final SharedPreferences sp = Prefs.get(c);
        if (!autoEnabled(sp)) return;
        long last = sp.getLong(K_LAST_CHECK, 0);
        if (System.currentTimeMillis() - last < DAY) return;
        new Thread(() -> {
            try {
                Info info = fetchLatest();
                sp.edit().putLong(K_LAST_CHECK, System.currentTimeMillis()).apply();
                if (isNewer(c, info) && sp.getInt(K_NOTIFIED, 0) != info.code) {
                    sp.edit().putInt(K_NOTIFIED, info.code).apply();
                    notifyUpdate(c, info);
                }
            } catch (Exception ignored) { }
        }).start();
    }

    public static void markChecked(SharedPreferences sp) {
        sp.edit().putLong(K_LAST_CHECK, System.currentTimeMillis()).apply();
    }

    private static void notifyUpdate(Context c, Info info) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "التحديثات",
                    NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(c, CHANNEL);
        } else {
            b = new Notification.Builder(c);
        }
        Intent open = new Intent(c, MainActivity.class);
        open.putExtra(EXTRA_SHOW_UPDATE, true);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getActivity(c, 7, open, flags);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("يتوفر تحديث لـ Mouse Tvbox")
                .setContentText("الإصدار " + info.name + " — اضغط للتحديث")
                .setContentIntent(pi)
                .setAutoCancel(true);
        try {
            nm.notify(41, b.build());
        } catch (RuntimeException ignored) { }
    }
}
