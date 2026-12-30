package com.tvoynatici.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Liste dosyası, favoriler ve son izlenenler; hepsi yalnız telefonda. */
class Store {
    private static final int LIMIT = 80 * 1024 * 1024;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("tv", Context.MODE_PRIVATE);
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "liste.m3u");
    }

    static List<Channel> load(Context c) throws IOException {
        if (!file(c).exists()) return new ArrayList<>();
        try (InputStreamReader in = new InputStreamReader(
                Files.newInputStream(file(c).toPath()), StandardCharsets.UTF_8)) {
            return Playlist.parse(in);
        }
    }

    /** Geçerli kanal yoksa eski liste korunur. */
    static List<Channel> save(Context c, InputStream source) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] part = new byte[16384];
        for (int n = source.read(part); n >= 0; n = source.read(part)) {
            body.write(part, 0, n);
            if (body.size() > LIMIT) throw new IOException("Liste çok büyük");
        }
        File temp = new File(c.getFilesDir(), "yeni.m3u");
        Files.write(temp.toPath(), body.toByteArray());
        List<Channel> channels = Playlist.parse(
                new java.io.StringReader(new String(body.toByteArray(), StandardCharsets.UTF_8)));
        if (channels.isEmpty()) throw new IOException("Bu dosyada kanal bulunamadı");
        Files.move(temp.toPath(), file(c).toPath(), StandardCopyOption.REPLACE_EXISTING);
        return channels;
    }

    static List<Channel> download(Context c, String address) throws IOException {
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection http = (HttpURLConnection) new URL(address).openConnection();
            http.setConnectTimeout(15000);
            http.setReadTimeout(30000);
            try {
                int code = http.getResponseCode();
                String next = http.getHeaderField("Location");
                if (code >= 300 && code < 400 && next != null) {
                    address = new URL(new URL(address), next).toString();
                    continue;
                }
                if (code != 200) throw new IOException("Sunucu " + code + " hatası verdi");
                try (InputStream in = http.getInputStream()) {
                    return save(c, in);
                }
            } finally {
                http.disconnect();
            }
        }
        throw new IOException("Çok fazla yönlendirme");
    }

    /** source: "link", "xtream" ya da "file". */
    static List<Channel> refresh(Context c) throws Exception {
        SharedPreferences p = prefs(c);
        String source = p.getString("source", "");
        List<Channel> result;
        if (source.equals("xtream")) {
            String text = account(c).playlist();
            result = save(c, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        } else if (source.equals("link")) {
            result = download(c, p.getString("link", ""));
        } else {
            return load(c);
        }
        p.edit().putLong("fetched", System.currentTimeMillis()).apply();
        return result;
    }

    static Xtream account(Context c) {
        SharedPreferences p = prefs(c);
        return new Xtream(p.getString("server", ""), p.getString("user", ""),
                p.getString("pass", ""));
    }

    static void forget(Context c) {
        prefs(c).edit().remove("source").remove("server").remove("user").remove("pass")
                .remove("link").remove("fav").remove("recent2").apply();
        file(c).delete();
    }

    /** Film ve bölümlerde kalınan yer (ms); yoksa 0. */
    static long position(Context c, String url) {
        return c.getSharedPreferences("resume", Context.MODE_PRIVATE).getLong(url, 0);
    }

    /** Baştaki ilk 10 saniye ve sona yakın kısım saklanmaz. */
    static void position(Context c, String url, long at, long length) {
        android.content.SharedPreferences.Editor edit =
                c.getSharedPreferences("resume", Context.MODE_PRIVATE).edit();
        if (at < 10_000 || length > 0 && at > length * 95 / 100) edit.remove(url);
        else edit.putLong(url, at);
        edit.apply();
    }

    /** Canlı kanal en az bir dakika izlenince not edilir; yalnız bu telefonda kalır. */
    static void habit(Context c, String url) {
        try {
            JSONArray old = new JSONArray(prefs(c).getString("habit", "[]"));
            JSONArray out = new JSONArray();
            for (int i = Math.max(0, old.length() - 299); i < old.length(); i++) out.put(old.get(i));
            out.put(new JSONObject().put("t", System.currentTimeMillis()).put("u", url));
            prefs(c).edit().putString("habit", out.toString()).apply();
        } catch (JSONException e) {
            android.util.Log.e("tv", "habit", e);
        }
    }

    static String suggestion(Context c) {
        try {
            JSONArray saved = new JSONArray(prefs(c).getString("habit", "[]"));
            long[] times = new long[saved.length()];
            String[] urls = new String[saved.length()];
            for (int i = 0; i < times.length; i++) {
                times[i] = saved.getJSONObject(i).getLong("t");
                urls[i] = saved.getJSONObject(i).getString("u");
            }
            return Match.habit(times, urls, System.currentTimeMillis());
        } catch (JSONException e) {
            return null;
        }
    }

    static Set<String> favorites(Context c) {
        return new HashSet<>(prefs(c).getStringSet("fav", new HashSet<>()));
    }

    static boolean toggleFavorite(Context c, String url) {
        Set<String> set = favorites(c);
        boolean added = set.add(url);
        if (!added) set.remove(url);
        prefs(c).edit().putStringSet("fav", set).apply();
        return added;
    }

    /** En son oynatılan 20 içerik, en yenisi başta. */
    static List<Channel> recent(Context c) {
        List<Channel> list = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs(c).getString("recent2", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject o = saved.getJSONObject(i);
                list.add(new Channel(o.getString("name"), o.getString("group"),
                        o.getString("url"), o.getInt("kind"), o.optString("logo")));
            }
        } catch (JSONException e) {
            android.util.Log.e("tv", "recent", e);
        }
        return list;
    }

    static void watched(Context c, Channel channel) {
        List<Channel> list = recent(c);
        list.removeIf(x -> x.url.equals(channel.url));
        list.add(0, channel);
        keep(c, list.subList(0, Math.min(20, list.size())));
    }

    static void unwatched(Context c, String url) {
        List<Channel> list = recent(c);
        list.removeIf(x -> x.url.equals(url));
        keep(c, list);
    }

    private static void keep(Context c, List<Channel> list) {
        JSONArray out = new JSONArray();
        try {
            for (Channel ch : list) {
                out.put(new JSONObject().put("name", ch.name).put("group", ch.group)
                        .put("url", ch.url).put("kind", ch.kind).put("logo", ch.logo));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs(c).edit().putString("recent2", out.toString()).apply();
    }
}
