package com.tvoynatici.app;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;

/** GitHub'daki son sürüm etiketine (apk-N, versionCode 100+N) bakar. */
class Update {
    private static final String REPO = "cemrehesaptora-stack/tv-oynatici";

    static Intent download() {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(
                "https://github.com/" + REPO + "/releases/latest/download/app-debug.apk"));
    }

    static boolean available(Context c) {
        try {
            int installed = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
            int latest = Store.prefs(c).getInt("latest", 0);
            return latest > 0 && 100 + latest > installed;
        } catch (Exception e) {
            Log.e("tv", "version", e);
            return false;
        }
    }

    /** Arka plan iş parçacığından çağrılır; en çok 15 dakikada bir internete çıkar. */
    static void check(Context c) {
        if (System.currentTimeMillis() - Store.prefs(c).getLong("asked", 0) < 15 * 60 * 1000) return;
        try {
            HttpURLConnection http = (HttpURLConnection) new URL(
                    "https://api.github.com/repos/" + REPO + "/releases/latest").openConnection();
            http.setConnectTimeout(5000);
            http.setReadTimeout(5000);
            try (InputStream in = http.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] part = new byte[4096];
                for (int n = in.read(part); n >= 0; n = in.read(part)) body.write(part, 0, n);
                String tag = new JSONObject(body.toString("UTF-8")).getString("tag_name");
                Store.prefs(c).edit().putInt("latest", Integer.parseInt(tag.replace("apk-", "")))
                        .putLong("asked", System.currentTimeMillis()).apply();
            } finally {
                http.disconnect();
            }
        } catch (Exception e) {
            Log.e("tv", "update", e);
        }
    }
}
