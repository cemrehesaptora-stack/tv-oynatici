package com.tvoynatici.app;

import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Kullanıcının kendi Xtream Codes hesabı (player_api.php). */
class Xtream {
    private static final int LIMIT = 80 * 1024 * 1024;

    private final String server;
    private final String user;
    private final String password;

    Xtream(String server, String user, String password) {
        this.server = clean(server);
        this.user = user;
        this.password = password;
    }

    static String clean(String server) {
        String s = server.trim();
        if (!s.contains("://")) s = "http://" + s;
        s = s.replaceFirst("/(player_api|get)\\.php.*$", "");
        return s.replaceAll("/+$", "");
    }

    /** Hesaptaki her şeyi, uygulamanın okuduğu M3U biçimine çevirir. */
    String playlist() throws IOException, JSONException {
        Object login = call("");
        if (!(login instanceof JSONObject) || ((JSONObject) login).optJSONObject("user_info") == null
                || ((JSONObject) login).getJSONObject("user_info").optInt("auth", 0) != 1) {
            throw new IOException("Kullanıcı adı ya da şifre kabul edilmedi");
        }
        StringBuilder out = new StringBuilder("#EXTM3U\n");
        add(out, "live", "get_live_categories", "get_live_streams");
        add(out, "movie", "get_vod_categories", "get_vod_streams");
        add(out, "series", "get_series_categories", "get_series");
        return out.toString();
    }

    private void add(StringBuilder out, String kind, String categories, String items)
            throws IOException, JSONException {
        Map<String, String> names = new HashMap<>();
        JSONArray groups = array(call(categories));
        for (int i = 0; i < groups.length(); i++) {
            JSONObject g = groups.getJSONObject(i);
            names.put(g.optString("category_id"), g.optString("category_name"));
        }
        JSONArray list = array(call(items));
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            String url;
            if (kind.equals("series")) {
                url = "xtream-series://" + item.optString("series_id");
            } else if (kind.equals("movie")) {
                url = stream("movie", item.optString("stream_id"),
                        item.optString("container_extension", "mp4"));
            } else {
                url = stream("live", item.optString("stream_id"), "ts");
            }
            String group = names.get(item.optString("category_id"));
            String logo = item.optString(kind.equals("series") ? "cover" : "stream_icon");
            out.append("#EXTINF:-1 tvg-logo=\"")
                    .append(logo.equals("null") ? "" : oneLine(logo).replace("\"", "%22"))
                    .append("\" kind=\"").append(kind).append("\" group-title=\"")
                    .append(oneLine(group == null ? "" : group).replace('"', '\''))
                    .append("\",").append(oneLine(item.optString("name")))
                    .append('\n').append(url).append('\n');
        }
    }

    /** Bir dizinin bölümleri; yalnız diziye dokunulunca istenir. */
    List<Channel> episodes(Channel series) throws IOException, JSONException {
        String id = series.url.substring("xtream-series://".length());
        Object reply = call("get_series_info&series_id=" + encode(id));
        List<Channel> result = new ArrayList<>();
        JSONObject seasons = reply instanceof JSONObject
                ? ((JSONObject) reply).optJSONObject("episodes") : null;
        if (seasons == null) return result;
        List<String> numbers = new ArrayList<>();
        seasons.keys().forEachRemaining(numbers::add);
        numbers.sort((a, b) -> a.length() != b.length() ? a.length() - b.length() : a.compareTo(b));
        for (String season : numbers) {
            JSONArray list = seasons.getJSONArray(season);
            for (int i = 0; i < list.length(); i++) {
                JSONObject e = list.getJSONObject(i);
                String name = "S" + season + " B" + e.optString("episode_num") + " · "
                        + e.optString("title");
                result.add(new Channel(name, series.name, stream("series", e.optString("id"),
                        e.optString("container_extension", "mp4")), Channel.SERIES, series.logo));
            }
        }
        return result;
    }

    /** Canlı kanalda şu anki ve sıradaki program; sağlayıcı vermiyorsa boş. */
    String guide(Channel channel) throws IOException, JSONException {
        String prefix = server + "/live/" + encode(user) + "/" + encode(password) + "/";
        if (!channel.url.startsWith(prefix)) return "";
        String id = channel.url.substring(prefix.length()).replaceFirst("\\..*$", "");
        Object reply = call("get_short_epg&limit=2&stream_id=" + encode(id));
        JSONArray list = reply instanceof JSONObject
                ? ((JSONObject) reply).optJSONArray("epg_listings") : null;
        if (list == null) return "";
        SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.getDefault());
        long now = System.currentTimeMillis() / 1000;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < list.length() && i < 2; i++) {
            JSONObject e = list.getJSONObject(i);
            String name;
            try {
                name = new String(Base64.decode(e.optString("title"), Base64.DEFAULT), "UTF-8");
            } catch (IllegalArgumentException bad) {
                name = e.optString("title");
            }
            long start = e.optLong("start_timestamp");
            if (text.length() > 0) text.append('\n');
            text.append(start <= now ? "Şimdi: " : "Sonra: ");
            if (start > 0) text.append(clock.format(new Date(start * 1000))).append(' ');
            text.append(oneLine(name));
        }
        return text.toString();
    }

    private String stream(String kind, String id, String extension) throws IOException {
        return server + "/" + kind + "/" + encode(user) + "/" + encode(password) + "/"
                + id + "." + extension;
    }

    private static String encode(String text) throws IOException {
        return URLEncoder.encode(text, "UTF-8").replace("+", "%20");
    }

    private static String oneLine(String text) {
        return text.replace('\r', ' ').replace('\n', ' ').trim();
    }

    private static JSONArray array(Object value) {
        return value instanceof JSONArray ? (JSONArray) value : new JSONArray();
    }

    private Object call(String action) throws IOException, JSONException {
        String address = server + "/player_api.php?username=" + encode(user)
                + "&password=" + encode(password)
                + (action.isEmpty() ? "" : "&action=" + action);
        HttpURLConnection http = (HttpURLConnection) new URL(address).openConnection();
        http.setConnectTimeout(15000);
        http.setReadTimeout(60000);
        try {
            int code = http.getResponseCode();
            if (code != 200) throw new IOException("Sunucu " + code + " hatası verdi");
            try (InputStream in = http.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] part = new byte[16384];
                for (int n = in.read(part); n >= 0; n = in.read(part)) {
                    body.write(part, 0, n);
                    if (body.size() > LIMIT) throw new IOException("Liste çok büyük");
                }
                return new JSONTokener(body.toString("UTF-8")).nextValue();
            }
        } finally {
            http.disconnect();
        }
    }
}
