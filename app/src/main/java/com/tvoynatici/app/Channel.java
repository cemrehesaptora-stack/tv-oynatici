package com.tvoynatici.app;

class Channel {
    static final int LIVE = 0;
    static final int MOVIE = 1;
    static final int SERIES = 2;

    final String name;
    final String group;
    final String url;
    final int kind;

    Channel(String name, String group, String url, int kind) {
        this.name = name;
        this.group = group;
        this.url = url;
        this.kind = kind;
    }
}
