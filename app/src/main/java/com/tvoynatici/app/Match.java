package com.tvoynatici.app;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Yedek yayın, sesle arama ve alışkanlık hesapları (Android'e bağlı değil). */
class Match {
    private static final Locale TR = new Locale("tr", "TR");
    private static final String QUALITY =
            "(?<= )(hd|fhd|uhd|sd|4k|8k|hevc|h265|h 265|h264|raw|yedek|backup|1080p|720p|1080|720)(?= )";
    private static final Set<String> FILLER = new HashSet<>(java.util.Arrays.asList(
            "aç", "açar", "açsana", "mısın", "misin", "kanal", "kanalı", "kanalını", "kanalları",
            "izle", "izlet", "göster", "oynat", "bana", "lütfen"));

    /** Küçük harf, noktalama yok; İ/I farkı aramada önemsiz olsun diye ı → i. */
    static String plain(String text) {
        return text.toLowerCase(TR).replace('ı', 'i')
                .replaceAll("[^\\p{L}\\p{N}+]+", " ").trim();
    }

    /** Aynı kanalın HD/FHD/yedek kopyaları aynı anahtarı verir. */
    static String key(String name) {
        String s = " " + plain(name).replace(" ", "  ") + " ";
        return s.replaceAll(QUALITY, "").trim().replaceAll(" +", " ");
    }

    static List<Channel> backups(List<Channel> all, Channel broken) {
        List<Channel> result = new ArrayList<>();
        String key = key(broken.name);
        if (key.isEmpty()) return result;
        for (Channel ch : all) {
            if (ch.kind == broken.kind && !ch.url.equals(broken.url) && key(ch.name).equals(key)) {
                result.add(ch);
            }
        }
        return result;
    }

    /** Söylenen her sözcüğü adında ya da grubunda taşıyanlar; en uygunu başta. */
    static List<Channel> search(List<Channel> all, String spoken) {
        List<String> words = new ArrayList<>();
        for (String word : spoken.toLowerCase(TR).split("\\s+")) {
            if (!FILLER.contains(word) && !plain(word).isEmpty()) words.add(plain(word));
        }
        List<Channel> result = new ArrayList<>();
        if (words.isEmpty()) return result;
        String wanted = String.join(" ", words);
        final Map<Channel, Integer> score = new HashMap<>();
        for (Channel ch : all) {
            String name = " " + plain(ch.name) + " ";
            String both = name + plain(ch.group) + " ";
            boolean every = true;
            for (String word : words) every &= both.contains(" " + word);
            if (!every) continue;
            int points = key(ch.name).equals(wanted) ? 0
                    : name.contains(" " + wanted + " ") ? 1 : 2;
            score.put(ch, points * 10 + ch.kind);
            result.add(ch);
        }
        result.sort((a, b) -> score.get(a) - score.get(b));
        return result;
    }

    /** Bu saatlerde (±1) en az iki ayrı günde izlenen kanallardan en sık olanı; yoksa null. */
    static String habit(long[] times, String[] urls, long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int hour = c.get(Calendar.HOUR_OF_DAY);
        int today = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR);
        Map<String, Set<Integer>> days = new HashMap<>();
        String best = null;
        int most = 1;
        for (int i = 0; i < times.length; i++) {
            c.setTimeInMillis(times[i]);
            int gap = Math.abs(c.get(Calendar.HOUR_OF_DAY) - hour);
            int day = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR);
            if (Math.min(gap, 24 - gap) > 1 || day == today) continue;
            Set<Integer> set = days.computeIfAbsent(urls[i], k -> new HashSet<>());
            set.add(day);
            if (set.size() > most) {
                most = set.size();
                best = urls[i];
            }
        }
        return best;
    }
}
