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
    static final String OTHER = "Diğer";

    static List<Channel> parse(Reader source) throws IOException {
        List<Channel> channels = new ArrayList<>();
        BufferedReader in = new BufferedReader(source);
        String name = null;
        String group = null;
        for (String line = in.readLine(); line != null; line = in.readLine()) {
            line = line.replace("\uFEFF", "").trim();
            if (line.startsWith("#EXTINF")) {
                Matcher m = GROUP.matcher(line);
                group = m.find() ? m.group(1).trim() : null;
                // İsim, tırnaklı özelliklerden sonraki ilk virgülden sonra gelir.
                int comma = line.indexOf(',', line.lastIndexOf('"') + 1);
                if (comma < 0) comma = line.lastIndexOf(',');
                name = comma < 0 ? "" : line.substring(comma + 1).trim();
            } else if (line.startsWith("#EXTGRP:")) {
                group = line.substring(8).trim();
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                if (name != null && line.contains("://")) {
                    channels.add(new Channel(name.isEmpty() ? "Kanal " + (channels.size() + 1) : name,
                            group == null || group.isEmpty() ? OTHER : group, line));
                }
                name = null;
                group = null;
            }
        }
        return channels;
    }
}
