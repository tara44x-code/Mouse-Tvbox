package com.tara.mousetvbox;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Saves every setting plus the custom cursor into one ZIP file, and restores it. */
public final class Backup {

    public static final String FILE_NAME = "MouseTvbox-backup.zip";

    private Backup() {}

    private static boolean skip(String key) { return key.startsWith("update_"); }

    public static void write(Context c, OutputStream os) throws IOException {
        SharedPreferences sp = Prefs.get(c);
        try (ZipOutputStream zip = new ZipOutputStream(os)) {
            JSONObject root = new JSONObject();
            JSONObject settings = new JSONObject();
            for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
                if (skip(e.getKey()) || e.getValue() == null) continue;
                Object v = e.getValue();
                JSONObject item = new JSONObject();
                if (v instanceof Boolean) item.put("t", "b");
                else if (v instanceof Integer) item.put("t", "i");
                else if (v instanceof Long) item.put("t", "l");
                else if (v instanceof Float) item.put("t", "f");
                else if (v instanceof String) item.put("t", "s");
                else if (v instanceof Set) item.put("t", "set");
                else continue;
                if (v instanceof Set) {
                    JSONArray arr = new JSONArray();
                    for (Object o : (Set<?>) v) arr.put(String.valueOf(o));
                    item.put("v", arr);
                } else {
                    item.put("v", v);
                }
                settings.put(e.getKey(), item);
            }
            root.put("app", "MouseTvbox");
            root.put("version", 1);
            root.put("settings", settings);
            zip.putNextEntry(new ZipEntry("settings.json"));
            zip.write(root.toString(1).getBytes("UTF-8"));
            zip.closeEntry();

            File[] files = CustomCursor.dir(c).listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.isFile()) continue;
                    zip.putNextEntry(new ZipEntry("custom/" + f.getName()));
                    try (InputStream in = new FileInputStream(f)) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) != -1) zip.write(buf, 0, n);
                    }
                    zip.closeEntry();
                }
            }
            addTree(zip, EffectPacks.root(c), "effects/");
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    private static void addTree(ZipOutputStream zip, File dir, String prefix) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                addTree(zip, f, prefix + f.getName() + "/");
                continue;
            }
            zip.putNextEntry(new ZipEntry(prefix + f.getName()));
            try (InputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) zip.write(buf, 0, n);
            }
            zip.closeEntry();
        }
    }

    /** Returns false if the file is not a Mouse Tvbox backup. */
    public static boolean read(Context c, InputStream is) throws IOException {
        String json = null;
        Map<String, byte[]> custom = new HashMap<>();
        Map<String, byte[]> fx = new HashMap<>();
        try (ZipInputStream zin = new ZipInputStream(is)) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String name = e.getName();
                byte[] data = readAll(zin, 8 * 1024 * 1024);
                if (name.equals("settings.json")) {
                    json = new String(data, "UTF-8");
                } else if (name.startsWith("custom/")) {
                    String base = name.substring(7);
                    if (!base.isEmpty() && !base.contains("/") && !base.contains("..")) custom.put(base, data);
                } else if (name.startsWith("effects/") && !name.contains("..")) {
                    fx.put(name.substring(8), data);
                }
            }
        }
        if (json == null) return false;
        try {
            JSONObject root = new JSONObject(json);
            if (!"MouseTvbox".equals(root.optString("app"))) return false;
            JSONObject settings = root.getJSONObject("settings");

            if (!custom.isEmpty()) {
                File dir = CustomCursor.dir(c);
                if (!dir.exists() && !dir.mkdirs()) throw new IOException("mkdir");
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
                    f.delete();
                for (Map.Entry<String, byte[]> en : custom.entrySet()) {
                    try (FileOutputStream out = new FileOutputStream(new File(dir, en.getKey()))) {
                        out.write(en.getValue());
                    }
                }
            }

            for (Map.Entry<String, byte[]> en : fx.entrySet()) {
                File out = new File(EffectPacks.root(c), en.getKey());
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) continue;
                try (FileOutputStream os = new FileOutputStream(out)) {
                    os.write(en.getValue());
                }
            }

            SharedPreferences.Editor ed = Prefs.get(c).edit();
            Iterator<String> keys = settings.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                if (skip(k)) continue;
                JSONObject item = settings.getJSONObject(k);
                String t = item.getString("t");
                switch (t) {
                    case "b": ed.putBoolean(k, item.getBoolean("v")); break;
                    case "i": ed.putInt(k, item.getInt("v")); break;
                    case "l": ed.putLong(k, item.getLong("v")); break;
                    case "f": ed.putFloat(k, (float) item.getDouble("v")); break;
                    case "s": ed.putString(k, item.getString("v")); break;
                    case "set": {
                        JSONArray arr = item.getJSONArray("v");
                        Set<String> set = new HashSet<>();
                        for (int i = 0; i < arr.length(); i++) set.add(arr.getString(i));
                        ed.putStringSet(k, set);
                        break;
                    }
                    default: break;
                }
            }
            ed.putLong(Prefs.K_CUSTOM_VER, System.currentTimeMillis());
            ed.apply();
            return true;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            return false;
        }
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
