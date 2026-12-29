package com.tvoynatici.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;

public class MainActivity extends AppCompatActivity {
    private static final String ALL = "Tümü";
    private static final String FAVORITES = "⭐ Favoriler";
    private static final String RECENT = "🕘 Son izlenenler";
    private static final Locale TR = new Locale("tr", "TR");

    private List<Channel> channels = new ArrayList<>();
    private final List<Channel> shown = new ArrayList<>();
    private ArrayAdapter<Channel> adapter;
    private ArrayAdapter<String> groups;
    private Spinner group;
    private EditText search;
    private TextView info;
    private Button update;
    private final Button[] tabs = new Button[3];
    private int kind;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column();
        root.setPadding(dp(12), dp(12), dp(12), 0);

        TextView title = new TextView(this);
        title.setText("📺 TV Oynatıcı");
        title.setTextSize(24);
        root.addView(title);

        update = button("⬇️ Yeni sürüm hazır, indir", v -> open(Update.download()));
        update.setVisibility(View.GONE);
        root.addView(update);
        LinearLayout actions = new LinearLayout(this);
        actions.addView(button("➕ Liste ekle", v -> chooseSource()),
                new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(button("🔄 Yenile", v -> load(() -> Store.refresh(this), true)));
        root.addView(actions);

        LinearLayout kinds = new LinearLayout(this);
        String[] labels = {"Canlı TV", "Filmler", "Diziler"};
        for (int i = 0; i < 3; i++) {
            int value = i;
            tabs[i] = button(labels[i], v -> pickKind(value));
            tabs[i].setAlpha(i == 0 ? 1f : 0.45f);
            kinds.addView(tabs[i], new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(kinds);

        group = new Spinner(this);
        groups = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item);
        group.setAdapter(groups);
        group.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int i, long id) { filter(); }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        root.addView(group);

        search = new EditText(this);
        search.setHint("🔍 Kanal ara");
        search.setSingleLine();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { filter(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        root.addView(search);

        info = new TextView(this);
        root.addView(info);

        adapter = new ArrayAdapter<Channel>(this, android.R.layout.simple_list_item_2,
                android.R.id.text1, shown) {
            @Override
            public View getView(int i, View old, ViewGroup parent) {
                View row = super.getView(i, old, parent);
                Channel ch = shown.get(i);
                boolean favorite = Store.favorites(getContext()).contains(ch.url);
                ((TextView) row.findViewById(android.R.id.text1))
                        .setText((favorite ? "⭐ " : "") + ch.name);
                ((TextView) row.findViewById(android.R.id.text2)).setText(ch.group);
                return row;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            Channel ch = shown.get(i);
            if (ch.url.startsWith("xtream-series://")) openSeries(ch);
            else play(shown, i);
        });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            toast(Store.toggleFavorite(this, shown.get(i).url)
                    ? "Favorilere eklendi" : "Favorilerden çıkarıldı");
            filter();
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        load(() -> Store.load(this), false);
        // Liste bir günden eskiyse arka planda tazelenir.
        if (System.currentTimeMillis() - Store.prefs(this).getLong("fetched", 0) > 86_400_000L
                && Store.prefs(this).getString("source", "").matches("link|xtream")) {
            load(() -> Store.refresh(this), false);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        UpdateJob.schedule(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        filter();
        new Thread(() -> {
            Update.check(this);
            runOnUiThread(() -> update.setVisibility(
                    Update.available(this) ? View.VISIBLE : View.GONE));
        }).start();
    }

    private void chooseSource() {
        new AlertDialog.Builder(this)
                .setTitle("Liste ekle")
                .setItems(new String[]{"Xtream Codes girişi", "M3U linki", "Telefondan dosya seç",
                        "Kayıtlı bilgileri sil"}, (d, which) -> {
                    if (which == 0) askAccount();
                    else if (which == 1) askLink();
                    else if (which == 2) startActivityForResult(
                            new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2);
                    else confirmForget();
                })
                .show();
    }

    private EditText field(LinearLayout form, String hint, String value, int type) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setInputType(type);
        input.setText(value);
        form.addView(input);
        return input;
    }

    private void askAccount() {
        LinearLayout form = column();
        form.setPadding(dp(20), 0, dp(20), 0);
        int url = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
        EditText server = field(form, "Sunucu adresi (http://...)",
                Store.prefs(this).getString("server", ""), url);
        EditText user = field(form, "Kullanıcı adı", Store.prefs(this).getString("user", ""),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        EditText pass = field(form, "Şifre", Store.prefs(this).getString("pass", ""),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle("Xtream Codes")
                .setView(form)
                .setPositiveButton("Giriş yap", (d, w) -> {
                    String s = server.getText().toString().trim();
                    String u = user.getText().toString().trim();
                    String p = pass.getText().toString().trim();
                    if (s.isEmpty() || u.isEmpty() || p.isEmpty()) {
                        toast("Üç alanı da doldur");
                        return;
                    }
                    Store.prefs(this).edit().putString("server", Xtream.clean(s))
                            .putString("user", u).putString("pass", p).apply();
                    fetch("xtream");
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void askLink() {
        LinearLayout form = column();
        form.setPadding(dp(20), 0, dp(20), 0);
        EditText input = field(form, "http://...", Store.prefs(this).getString("link", ""),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setTitle("M3U linki")
                .setView(form)
                .setPositiveButton("Yükle", (d, w) -> {
                    String link = input.getText().toString().trim();
                    if (!link.startsWith("http://") && !link.startsWith("https://")) {
                        toast("Link http ile başlamalı");
                        return;
                    }
                    Store.prefs(this).edit().putString("link", link).apply();
                    fetch("link");
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void fetch(String source) {
        Store.prefs(this).edit().putString("source", source).apply();
        load(() -> Store.refresh(this), true);
    }

    private void confirmForget() {
        new AlertDialog.Builder(this)
                .setMessage("Kayıtlı giriş bilgileri, liste ve favoriler silinsin mi?")
                .setPositiveButton("Sil", (d, w) -> {
                    Store.forget(this);
                    channels = new ArrayList<>();
                    fillGroups();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != 2 || result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        load(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                List<Channel> list = Store.save(this, in);
                Store.prefs(this).edit().putString("source", "file").apply();
                return list;
            }
        }, true);
    }

    private void openSeries(Channel series) {
        toast("Bölümler yükleniyor…");
        new Thread(() -> {
            try {
                List<Channel> episodes = Store.account(this).episodes(series);
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    if (episodes.isEmpty()) {
                        toast("Bölüm bulunamadı");
                        return;
                    }
                    String[] names = new String[episodes.size()];
                    for (int i = 0; i < names.length; i++) names[i] = episodes.get(i).name;
                    new AlertDialog.Builder(this)
                            .setTitle(series.name)
                            .setItems(names, (d, i) -> play(episodes, i))
                            .show();
                });
            } catch (Exception e) {
                android.util.Log.e("tv", "series", e);
                runOnUiThread(() -> toast("Bölümler alınamadı"));
            }
        }).start();
    }

    private void play(List<Channel> list, int i) {
        PlayerActivity.queue = new ArrayList<>(list);
        startActivity(new Intent(this, PlayerActivity.class).putExtra("index", i));
    }

    private void pickKind(int value) {
        kind = value;
        for (int i = 0; i < tabs.length; i++) tabs[i].setAlpha(i == kind ? 1f : 0.45f);
        fillGroups();
    }

    private void load(Callable<List<Channel>> source, boolean announce) {
        info.setText("Yükleniyor…");
        new Thread(() -> {
            try {
                List<Channel> result = source.call();
                runOnUiThread(() -> {
                    channels = result;
                    fillGroups();
                    if (announce) toast(result.size() + " içerik yüklendi");
                });
            } catch (Exception e) {
                android.util.Log.e("tv", "load", e);
                runOnUiThread(() -> {
                    filter();
                    toast("Liste yüklenemedi: " + e.getMessage());
                });
            }
        }).start();
    }

    private void fillGroups() {
        Set<String> names = new LinkedHashSet<>();
        names.add(ALL);
        names.add(FAVORITES);
        names.add(RECENT);
        for (Channel ch : channels) if (ch.kind == kind) names.add(ch.group);
        groups.clear();
        groups.addAll(names);
        group.setSelection(0);
        filter();
    }

    private void filter() {
        if (adapter == null) return;
        String selected = group.getSelectedItem() == null ? ALL : (String) group.getSelectedItem();
        String text = search.getText().toString().trim().toLowerCase(TR);
        Set<String> favorites = Store.favorites(this);
        List<String> recent = Store.recent(this);
        shown.clear();
        for (Channel ch : channels) {
            boolean in = selected.equals(ALL)
                    || (selected.equals(FAVORITES) ? favorites.contains(ch.url)
                    : selected.equals(RECENT) ? recent.contains(ch.url) : ch.group.equals(selected));
            if (in && ch.kind == kind && ch.name.toLowerCase(TR).contains(text)) shown.add(ch);
        }
        if (selected.equals(RECENT)) {
            shown.sort((a, b) -> recent.indexOf(a.url) - recent.indexOf(b.url));
        }
        adapter.notifyDataSetChanged();
        info.setText(channels.isEmpty()
                ? "Henüz liste yok. Kendi yasal hesabını ya da M3U listeni ekle."
                : shown.size() + " içerik · favori için basılı tut");
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (Exception e) {
            toast("Açılamadı");
        }
    }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    private Button button(String text, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(action);
        return b;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
