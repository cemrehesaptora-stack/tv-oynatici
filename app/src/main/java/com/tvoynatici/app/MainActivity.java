package com.tvoynatici.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.bumptech.glide.Glide;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;

public class MainActivity extends AppCompatActivity {
    private static final String ALL = "Tümü";
    private static final int ACCENT = 0xFFE5484D;
    private static final int CARD = 0xFF24243A;
    private static final String FAVORITES = "⭐ Favoriler";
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
    private LinearLayout recentBox;
    private LinearLayout recentRow;
    private LinearLayout actions;
    private Button childButton;
    private Button suggest;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column();
        root.setBackgroundColor(0xFF0F0F17);
        root.setPadding(dp(12), dp(12), dp(12), 0);

        TextView title = new TextView(this);
        title.setText("📺 TV Oynatıcı");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        root.addView(title);

        update = button("⬇️ Yeni sürüm hazır, indir", v -> open(Update.download()));
        update.setVisibility(View.GONE);
        root.addView(update);
        actions = new LinearLayout(this);
        actions.addView(button("➕ Liste ekle", v -> chooseSource()),
                new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(button("🔄 Yenile", v -> load(() -> Store.refresh(this), true)));
        root.addView(actions);
        LinearLayout extras = new LinearLayout(this);
        extras.addView(button("🎤 Sesle aç", v -> listen()),
                new LinearLayout.LayoutParams(0, -2, 1));
        extras.addView(button("🎲 Şansıma", v -> surprise()),
                new LinearLayout.LayoutParams(0, -2, 1));
        childButton = button("👶 Çocuk", v -> childMode());
        extras.addView(childButton, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(extras);
        suggest = button("", null);
        suggest.setVisibility(View.GONE);
        root.addView(suggest);

        LinearLayout kinds = new LinearLayout(this);
        String[] labels = {"Canlı TV", "Filmler", "Diziler"};
        for (int i = 0; i < 3; i++) {
            int value = i;
            tabs[i] = button(labels[i], v -> pickKind(value));
            paint(tabs[i], i == 0 ? ACCENT : CARD);
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(0, -2, 1);
            place.setMargins(dp(3), dp(4), dp(3), dp(4));
            kinds.addView(tabs[i], place);
        }
        recentBox = column();
        TextView heading = new TextView(this);
        heading.setText("🕘 Son oynatılanlar");
        heading.setTextSize(16);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(0, dp(8), 0, dp(6));
        recentBox.addView(heading);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        recentRow = new LinearLayout(this);
        scroll.addView(recentRow);
        recentBox.addView(scroll);
        root.addView(recentBox);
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

        adapter = new ArrayAdapter<Channel>(this, 0, shown) {
            @Override
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout row = old == null ? newRow() : (LinearLayout) old;
                Channel ch = shown.get(i);
                boolean favorite = Store.favorites(getContext()).contains(ch.url);
                ImageView logo = (ImageView) row.getChildAt(0);
                LinearLayout texts = (LinearLayout) row.getChildAt(1);
                ((TextView) texts.getChildAt(0)).setText((favorite ? "⭐ " : "") + ch.name);
                ((TextView) texts.getChildAt(1)).setText(ch.group);
                showLogo(logo, ch);
                return row;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        // Uzun listede sağ kenardan sürükleyerek hızlı kaydırma.
        list.setFastScrollEnabled(true);
        list.setFastScrollAlwaysVisible(true);
        list.setOnItemClickListener((p, v, i, id) -> open(shown, i));
        list.setOnItemLongClickListener((p, v, i, id) -> {
            if (child()) return true;
            toast(Store.toggleFavorite(this, shown.get(i).url)
                    ? "Favorilere eklendi" : "Favorilerden çıkarıldı");
            filter();
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        applyChildMode();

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
        fillRecent();
        fillSuggestion();
        new Thread(() -> {
            Update.check(this);
            runOnUiThread(() -> update.setVisibility(
                    Update.available(this) && !child() ? View.VISIBLE : View.GONE));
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
                    fillRecent();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == 3 && result == RESULT_OK && data != null) {
            List<String> said = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (said != null && !said.isEmpty()) heard(said);
        }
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

    private void open(List<Channel> list, int i) {
        Channel ch = list.get(i);
        if (ch.url.startsWith("xtream-series://")) openSeries(ch);
        else play(list, i);
    }

    private boolean child() {
        return Store.prefs(this).getBoolean("child", false);
    }

    /** Çocuk modunda yalnız favoriler. */
    private List<Channel> visible() {
        if (!child()) return channels;
        Set<String> favorites = Store.favorites(this);
        List<Channel> list = new ArrayList<>();
        for (Channel ch : channels) if (favorites.contains(ch.url)) list.add(ch);
        return list;
    }

    private void listen() {
        Intent ask = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Hangi kanal? Örneğin: spor kanalı aç");
        try {
            startActivityForResult(ask, 3);
        } catch (Exception e) {
            toast("Bu telefonda sesle arama yok");
        }
    }

    private void heard(List<String> options) {
        List<Channel> from = visible();
        for (String text : options) {
            List<Channel> found = Match.search(from, text);
            if (!found.isEmpty()) {
                toast("🎤 " + found.get(0).name);
                open(found, 0);
                return;
            }
        }
        toast("Bulunamadı: " + options.get(0));
    }

    private void surprise() {
        Set<String> favorites = Store.favorites(this);
        List<Channel> pool = new ArrayList<>();
        for (Channel ch : shown) if (favorites.contains(ch.url)) pool.add(ch);
        if (pool.isEmpty()) pool.addAll(shown);
        if (pool.isEmpty()) {
            toast("Seçilecek bir şey yok");
            return;
        }
        int i = new Random().nextInt(pool.size());
        toast("🎲 " + pool.get(i).name);
        open(pool, i);
    }

    private void fillSuggestion() {
        String url = child() ? null : Store.suggestion(this);
        suggest.setVisibility(View.GONE);
        if (url == null) return;
        for (Channel ch : channels) {
            if (!ch.url.equals(url)) continue;
            suggest.setText("✨ Bu saatte genelde: " + ch.name + "  ▶");
            suggest.setOnClickListener(v -> {
                List<Channel> one = new ArrayList<>();
                one.add(ch);
                play(one, 0);
            });
            suggest.setVisibility(View.VISIBLE);
            return;
        }
    }

    private void childMode() {
        boolean on = child();
        if (!on && Store.favorites(this).isEmpty()) {
            toast("Önce çocuğun izleyeceği kanallara basılı tutup ⭐ ekle");
            return;
        }
        EditText pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setHint("4 rakamlı şifre");
        new AlertDialog.Builder(this)
                .setTitle(on ? "Çocuk modundan çık" : "Çocuk modu: sadece ⭐ kanallar")
                .setView(pin)
                .setPositiveButton(on ? "Çık" : "Aç", (d, w) -> {
                    String code = pin.getText().toString();
                    if (on && !code.equals(Store.prefs(this).getString("pin", ""))) {
                        toast("Şifre yanlış");
                        return;
                    }
                    if (!on && code.length() != 4) {
                        toast("Şifre 4 rakam olmalı");
                        return;
                    }
                    Store.prefs(this).edit().putBoolean("child", !on).putString("pin", code).apply();
                    search.setText("");
                    applyChildMode();
                    fillGroups();
                    fillRecent();
                    fillSuggestion();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void applyChildMode() {
        boolean on = child();
        actions.setVisibility(on ? View.GONE : View.VISIBLE);
        childButton.setText(on ? "🔒 Çık" : "👶 Çocuk");
        if (on) update.setVisibility(View.GONE);
    }

    private void play(List<Channel> list, int i) {
        PlayerActivity.all = visible();
        PlayerActivity.queue = new ArrayList<>(list);
        startActivity(new Intent(this, PlayerActivity.class).putExtra("index", i));
    }

    private void pickKind(int value) {
        kind = value;
        for (int i = 0; i < tabs.length; i++) paint(tabs[i], i == kind ? ACCENT : CARD);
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
                    fillSuggestion();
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
        for (Channel ch : visible()) if (ch.kind == kind) names.add(ch.group);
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
        shown.clear();
        for (Channel ch : visible()) {
            boolean in = selected.equals(ALL)
                    || (selected.equals(FAVORITES) ? favorites.contains(ch.url)
                    : ch.group.equals(selected));
            if (in && ch.kind == kind && ch.name.toLowerCase(TR).contains(text)) shown.add(ch);
        }
        adapter.notifyDataSetChanged();
        info.setText(channels.isEmpty()
                ? "Henüz liste yok. Kendi yasal hesabını ya da M3U listeni ekle."
                : shown.size() + " içerik · favori için basılı tut");
    }

    private LinearLayout newRow() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), dp(24), dp(8));
        row.addView(new ImageView(this), new LinearLayout.LayoutParams(dp(56), dp(44)));
        LinearLayout texts = column();
        texts.setPadding(dp(12), 0, 0, 0);
        TextView name = new TextView(this);
        name.setTextSize(17);
        name.setTextColor(Color.WHITE);
        texts.addView(name);
        TextView group = new TextView(this);
        group.setTextSize(13);
        texts.addView(group);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    /** Logo yoksa ya da açılamazsa uygulama simgesi görünür. */
    private void showLogo(ImageView target, Channel ch) {
        Glide.with(this).load(ch.logo.isEmpty() ? null : ch.logo)
                .placeholder(R.drawable.ic).error(R.drawable.ic).fallback(R.drawable.ic)
                .fitCenter().into(target);
    }

    private void fillRecent() {
        List<Channel> recent = child() ? new ArrayList<>() : Store.recent(this);
        recentBox.setVisibility(recent.isEmpty() ? View.GONE : View.VISIBLE);
        recentRow.removeAllViews();
        for (int i = 0; i < recent.size(); i++) {
            Channel ch = recent.get(i);
            int position = i;
            LinearLayout card = column();
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(8), dp(8), dp(8), dp(8));
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(CARD);
            shape.setCornerRadius(dp(14));
            card.setBackground(shape);
            card.setOnClickListener(v -> play(recent, position));
            ImageView logo = new ImageView(this);
            showLogo(logo, ch);
            card.addView(logo, new LinearLayout.LayoutParams(-1, dp(44)));
            TextView name = new TextView(this);
            name.setText(ch.name);
            name.setTextColor(Color.WHITE);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(name);
            card.setOnLongClickListener(v -> {
                Store.unwatched(this, ch.url);
                fillRecent();
                toast("Son oynatılanlardan çıkarıldı");
                return true;
            });
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(dp(130), dp(108));
            place.setMarginEnd(dp(8));
            recentRow.addView(card, place);
        }
    }

    private void paint(Button b, int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(14));
        b.setBackground(shape);
        b.setTextColor(Color.WHITE);
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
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
