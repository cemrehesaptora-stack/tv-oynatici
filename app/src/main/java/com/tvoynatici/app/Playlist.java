package com.tvoynatici.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** M3U listesini okur. Android'e bağlı değildir. */
class Playlist {
    private static final Pattern GROUP = Pattern.compile("group-title=\"([^\"]*)\"");
    private static final Pattern KIND = Pattern.compile("kind=\"(live|movie|series)\"");
    static final String OTHER = "Diğer";
    private static final Pattern LOGO = Pattern.compile("tvg-logo=\"([^\"]*)\"");

    /** İsim, tırnak dışındaki ilk virgülden sonra gelir. */
    private static int comma(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') quoted = !quoted;
            else if (c == ',' && !quoted) return i;
        }
        return line.lastIndexOf(',');
    }

    private static int kind(String declared, String url) {
        if ("movie".equals(declared)) return Channel.MOVIE;
        if ("series".equals(declared)) return Channel.SERIES;
        if ("live".equals(declared)) return Channel.LIVE;
        String path = url.split("\\?")[0].toLowerCase(java.util.Locale.ROOT);
        if (path.contains("/series/")) return Channel.SERIES;
        if (path.contains("/movie/") || path.endsWith(".mp4") || path.endsWith(".mkv")
                || path.endsWith(".avi")) return Channel.MOVIE;
        return Channel.LIVE;
    }

    static List<Channel> parse(Reader source) throws IOException {
        List<Channel> channels = new ArrayList<>();
        BufferedReader in = new BufferedReader(source);
        String name = null;
        String group = null;
        String declared = null;
        String logo = "";
        for (String line = in.readLine(); line != null; line = in.readLine()) {
            line = line.replace("\uFEFF", "").trim();
            if (line.startsWith("#EXTINF")) {
                Matcher m = GROUP.matcher(line);
                group = m.find() ? m.group(1).trim() : null;
                Matcher k = KIND.matcher(line);
                declared = k.find() ? k.group(1) : null;
                int comma = comma(line);
                Matcher l = LOGO.matcher(line);
                logo = l.find() ? l.group(1).trim() : "";
                name = comma < 0 ? "" : line.substring(comma + 1).trim();
            } else if (line.startsWith("#EXTGRP:")) {
                group = line.substring(8).trim();
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                if (name != null && line.contains("://")) {
                    channels.add(new Channel(name.isEmpty() ? "Kanal " + (channels.size() + 1) : name,
                            group == null || group.isEmpty() ? OTHER : group, line,
                            kind(declared, line), logo));
                }
                name = null;
                group = null;
                declared = null;
                logo = "";
            }
        }
        return channels;
    }
}
