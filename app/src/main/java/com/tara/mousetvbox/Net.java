package com.tara.mousetvbox;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Small HTTP helper: GET with redirects (http and https) and a size limit. */
public final class Net {

    private Net() {}

    public static byte[] get(String url, int maxBytes) throws IOException {
        String current = url;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection con = (HttpURLConnection) new URL(current).openConnection();
            con.setConnectTimeout(15000);
            con.setReadTimeout(25000);
            con.setInstanceFollowRedirects(false);
            con.setRequestProperty("User-Agent", "MouseTvbox");
            try {
                int code = con.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = con.getHeaderField("Location");
                    if (loc == null) throw new IOException("bad redirect");
                    current = new URL(new URL(current), loc).toString();
                    continue;
                }
                if (code != 200) throw new IOException("HTTP " + code);
                try (InputStream in = con.getInputStream()) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        bos.write(buf, 0, n);
                        if (bos.size() > maxBytes) throw new IOException("too large");
                    }
                    return bos.toByteArray();
                }
            } finally {
                con.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }
}
