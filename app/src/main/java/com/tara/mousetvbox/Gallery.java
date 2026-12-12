package com.tara.mousetvbox;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Ready-made cursors kept in the repository's cursors/ folder. */
public final class Gallery {

    public static final String BASE = "https://raw.githubusercontent.com/" + Updater.REPO + "/main/cursors/";

    public static final class Item {
        public String name;
        public String file;
        public String preview;
        public boolean animated;
    }

    private Gallery() {}

    public static List<Item> fetchIndex() throws IOException {
        try {
            byte[] data = Net.get(BASE + "index.json", 512 * 1024);
            JSONArray arr = new JSONObject(new String(data, "UTF-8")).getJSONArray("cursors");
            List<Item> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.name = o.optString("name", "?");
                it.file = o.getString("file");
                it.preview = o.optString("preview", null);
                it.animated = o.optBoolean("animated", false);
                out.add(it);
            }
            return out;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    public static Bitmap fetchPreview(Item it) {
        if (it.preview == null) return null;
        try {
            byte[] d = Net.get(BASE + it.preview, 512 * 1024);
            return BitmapFactory.decodeByteArray(d, 0, d.length);
        } catch (Exception e) {
            return null;
        }
    }

    public static String fileUrl(Item it) { return BASE + it.file; }
}
