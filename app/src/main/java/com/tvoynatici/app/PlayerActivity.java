package com.tvoynatici.app;

import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import androidx.appcompat.app.AlertDialog;
import androidx.media3.ui.AspectRatioFrameLayout;
import android.util.Rational;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.Lifecycle;
import androidx.media3.cast.CastPlayer;
import androidx.media3.cast.SessionAvailabilityListener;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.TrackSelectionDialogBuilder;
import androidx.mediarouter.app.MediaRouteButton;
import com.google.android.gms.cast.framework.CastButtonFactory;
import com.google.android.gms.cast.framework.CastContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;

public class PlayerActivity extends AppCompatActivity {
    /** Listede görünen kanallar; ileri/geri bunların içinde dolaşır. */
    static List<Channel> queue = new ArrayList<>();

    /** Yedek yayın aranan liste. */
    static List<Channel> all = new ArrayList<>();

    private int index;
    private Channel backup;
    private final Set<String> tried = new HashSet<>();
    private ExoPlayer local;
    private CastPlayer cast;
    private PlayerView view;
    private TextView title;
    private boolean triedHls;
    private LinearLayout top;
    private Player.Listener errors;
    private Channel playing;
    private TextView guide;
    private TextView hint;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideHint = () -> hint.setVisibility(View.GONE);
    private final Runnable stalled = () -> {
        if (local.getPlayWhenReady() && local.getPlaybackState() == Player.STATE_BUFFERING) rescue();
    };
    private final Runnable note = () -> {
        if ((casting() ? cast : local).isPlaying()) Store.habit(this, queue.get(index).url);
    };
    private final Runnable remember = new Runnable() {
        @Override
        public void run() {
            savePosition();
            handler.postDelayed(this, 5000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (queue.isEmpty()) {
            finish();
            return;
        }
        index = state != null ? state.getInt("index") : getIntent().getIntExtra("index", 0);
        index = Math.max(0, Math.min(index, queue.size() - 1));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat bars =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.hide(WindowInsetsCompat.Type.systemBars());
        bars.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);

        local = Playback.player(this);
        errors = new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_BUFFERING) watchStall();
                else handler.removeCallbacks(stalled);
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                android.util.Log.e("tv", "play", error);
                // Uzantısız yayınlar çoğunlukla HLS'tir; bir kez öyle dene.
                if (!triedHls) {
                    triedHls = true;
                    start(local, MimeTypes.APPLICATION_M3U8, current().url);
                } else if (!rescue()) {
                    toast("Bu kanal açılamadı");
                }
            }
        };
        local.addListener(errors);
        if (local.getPlaybackState() == Player.STATE_BUFFERING) watchStall();
        startService(new Intent(this, PlaybackService.class));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        view = new PlayerView(this);
        view.setPlayer(local);
        view.setShowNextButton(false);
        view.setShowPreviousButton(false);
        view.setShowSubtitleButton(true);
        root.addView(view);

        top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(0x99000000);
        top.setPadding(24, 8, 24, 8);
        title = new TextView(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setMaxLines(2);
        guide = new TextView(this);
        guide.setTextColor(0xFFCCCCCC);
        guide.setTextSize(13);
        guide.setVisibility(View.GONE);
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(title);
        names.addView(guide);
        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(button("⏮", v -> step(-1)));
        top.addView(button("⏭", v -> step(1)));
        top.addView(button("HD", v -> quality()));
        top.addView(button("⛶", v -> aspect()));
        top.addView(button("⏰", v -> sleepTimer()));
        MediaRouteButton route = new MediaRouteButton(this);
        top.addView(route, new LinearLayout.LayoutParams(-2, -2));
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        view.setControllerVisibilityListener(
                (PlayerView.ControllerVisibilityListener) visibility -> top.setVisibility(visibility));
        hint = new TextView(this);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(20);
        hint.setPadding(40, 20, 40, 20);
        hint.setBackgroundColor(0xB3000000);
        hint.setVisibility(View.GONE);
        root.addView(hint, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        view.setResizeMode(Store.prefs(this).getInt("aspect", AspectRatioFrameLayout.RESIZE_MODE_FIT));
        gestures();
        setContentView(root);
        handler.postDelayed(remember, 5000);

        try {
            CastButtonFactory.setUpMediaRouteButton(getApplicationContext(), route);
            cast = new CastPlayer(CastContext.getSharedInstance(getApplicationContext()));
            cast.setSessionAvailabilityListener(new SessionAvailabilityListener() {
                @Override public void onCastSessionAvailable() { play(); }
                @Override public void onCastSessionUnavailable() { play(); }
            });
        } catch (Exception e) {
            // Google Play hizmetleri olmayan cihazlarda TV'ye gönderme kapalı kalır.
            android.util.Log.e("tv", "cast", e);
            route.setVisibility(View.GONE);
        }
        play();
    }

    private Channel current() {
        return backup != null ? backup : queue.get(index);
    }

    /** Canlı yayın 12 saniye takılı kalırsa yedeğe geç. */
    private void watchStall() {
        handler.removeCallbacks(stalled);
        handler.postDelayed(stalled, 12_000);
    }

    /** Aynı kanalın denenmemiş başka kopyası varsa ona geçer. */
    private boolean rescue() {
        if (casting() || current().kind != Channel.LIVE) return false;
        tried.add(current().url);
        for (Channel ch : Match.backups(all, queue.get(index))) {
            if (tried.contains(ch.url)) continue;
            backup = ch;
            show("🛟 Yedek yayın: " + ch.name);
            play();
            return true;
        }
        return false;
    }

    private void forgetBackup() {
        backup = null;
        tried.clear();
    }

    private boolean casting() {
        return cast != null && cast.isCastSessionAvailable();
    }

    private void play() {
        Channel ch = current();
        triedHls = false;
        savePosition();
        playing = ch;
        showGuide(ch);
        // Son oynatılanlarda listeden seçtiğin kanal kalır, yedeği değil.
        Store.watched(this, queue.get(index));
        handler.removeCallbacks(stalled);
        handler.removeCallbacks(note);
        if (ch.kind == Channel.LIVE) handler.postDelayed(note, 60_000);
        String path = ch.url.split("\\?")[0].toLowerCase();
        String type = path.endsWith(".m3u8") ? MimeTypes.APPLICATION_M3U8
                : path.endsWith(".mpd") ? MimeTypes.APPLICATION_MPD
                : path.endsWith(".mp4") ? MimeTypes.VIDEO_MP4 : null;
        if (casting()) {
            local.stop();
            view.setPlayer(cast);
            view.setControllerShowTimeoutMs(0);
            view.showController();
            String url = ch.url;
            // Chromecast ham .ts açamaz; sunucuların çoğu aynı yayını .m3u8 olarak da verir.
            if (path.endsWith(".ts")) url = ch.url.replaceFirst("\\.ts(?=$|\\?)", ".m3u8");
            if (type == null) type = MimeTypes.APPLICATION_M3U8;
            title.setText("📺 TV'de: " + ch.name);
            start(cast, type, url);
        } else {
            if (cast != null) cast.stop();
            view.setPlayer(local);
            view.setControllerShowTimeoutMs(4000);
            title.setText(ch.name);
            start(local, type, ch.url);
        }
        long at = ch.kind == Channel.LIVE ? 0 : Store.position(this, ch.url);
        if (at > 0) {
            (casting() ? cast : local).seekTo(at);
            show("▶ Kaldığın yerden");
        }
    }

    private void savePosition() {
        Player p = casting() ? cast : local;
        if (playing == null || playing.kind == Channel.LIVE || p == null
                || p.getPlaybackState() == Player.STATE_IDLE || p.getCurrentMediaItem() == null) {
            return;
        }
        long length = p.getDuration() == C.TIME_UNSET ? 0 : p.getDuration();
        if (p.getPlaybackState() == Player.STATE_ENDED) Store.position(this, playing.url, 0, 0);
        else if (p.getCurrentPosition() > 0) {
            Store.position(this, playing.url, p.getCurrentPosition(), length);
        }
    }

    private void showGuide(Channel ch) {
        guide.setVisibility(View.GONE);
        Xtream account = Store.account(this);
        if (account == null || ch.kind != Channel.LIVE) return;
        new Thread(() -> {
            try {
                String text = account.guide(ch);
                runOnUiThread(() -> {
                    if (playing != ch || text.isEmpty()) return;
                    guide.setText(text);
                    guide.setVisibility(View.VISIBLE);
                });
            } catch (Exception e) {
                android.util.Log.e("tv", "epg", e);
            }
        }).start();
    }

    private void aspect() {
        int mode = view.getResizeMode();
        String name;
        if (mode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
            mode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM;
            name = "Büyüt (kenarlar kırpılır)";
        } else if (mode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
            mode = AspectRatioFrameLayout.RESIZE_MODE_FILL;
            name = "Ekrana yay";
        } else {
            mode = AspectRatioFrameLayout.RESIZE_MODE_FIT;
            name = "Sığdır";
        }
        view.setResizeMode(mode);
        Store.prefs(this).edit().putInt("aspect", mode).apply();
        show(name);
    }

    private void sleepTimer() {
        int[] minutes = {0, 15, 30, 60, 90};
        String[] names = {"Kapalı", "15 dakika", "30 dakika", "60 dakika", "90 dakika"};
        int left = Playback.sleepMinutesLeft();
        new AlertDialog.Builder(this)
                .setTitle(left > 0 ? "Uyku zamanlayıcısı (" + left + " dk kaldı)" : "Uyku zamanlayıcısı")
                .setItems(names, (dialog, i) -> {
                    ExoPlayer player = local;
                    CastPlayer tv = cast;
                    Playback.sleep(minutes[i], () -> {
                        player.pause();
                        if (tv != null && tv.isCastSessionAvailable()) tv.pause();
                    });
                    show(minutes[i] == 0 ? "Zamanlayıcı kapalı" : names[i] + " sonra duracak");
                })
                .show();
    }

    /** Sağda dikey kaydırma ses, solda parlaklık, canlı yayında yana kaydırma kanal. */
    private void gestures() {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        int slop = ViewConfiguration.get(this).getScaledTouchSlop() * 2;
        view.setOnTouchListener(new View.OnTouchListener() {
            private float x, y, base;
            private int mode; // 0 belli değil, 1 dikey, 2 yatay, 3 yok say

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                float dx = event.getX() - x, dy = event.getY() - y;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = event.getX();
                        y = event.getY();
                        // Ekran kenarındaki sistem hareketlerine karışma.
                        mode = y < v.getHeight() * 0.08f || y > v.getHeight() * 0.92f ? 3 : 0;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (mode == 0 && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                            mode = Math.abs(dy) > Math.abs(dx) ? 1 : 2;
                            if (mode == 1) {
                                base = x > v.getWidth() / 2f
                                        ? audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        / (float) audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                        : brightness();
                            }
                        }
                        if (mode == 1) {
                            float level = Math.max(0, Math.min(1, base - dy / (v.getHeight() * 0.7f)));
                            if (x > v.getWidth() / 2f) {
                                int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * max), 0);
                                show("🔊 %" + Math.round(level * 100));
                            } else {
                                WindowManager.LayoutParams window = getWindow().getAttributes();
                                window.screenBrightness = Math.max(0.02f, level);
                                getWindow().setAttributes(window);
                                show("☀ %" + Math.round(level * 100));
                            }
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (mode == 0) v.performClick();
                        else if (mode == 2 && current().kind == Channel.LIVE
                                && Math.abs(dx) > v.getWidth() * 0.2f) {
                            step(dx < 0 ? 1 : -1);
                            show(current().name);
                        }
                        break;
                }
                return true;
            }
        });
    }

    private float brightness() {
        float now = getWindow().getAttributes().screenBrightness;
        if (now >= 0) return now;
        return Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) / 255f;
    }

    private void show(String text) {
        hint.setText(text);
        hint.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideHint);
        handler.postDelayed(hideHint, 1200);
    }

    private void start(Player player, String type, String url) {
        player.setMediaItem(new MediaItem.Builder()
                .setUri(url)
                .setMimeType(type)
                .setMediaMetadata(new MediaMetadata.Builder().setTitle(current().name).build())
                .build());
        player.prepare();
        player.play();
    }

    private void step(int by) {
        forgetBackup();
        index = (index + by + queue.size()) % queue.size();
        play();
    }

    private void quality() {
        if (casting()) {
            toast("TV'de kaliteyi televizyon seçer");
        } else if (!local.getCurrentTracks().isTypeSupported(C.TRACK_TYPE_VIDEO)) {
            toast("Kalite seçenekleri henüz yok");
        } else {
            new TrackSelectionDialogBuilder(this, "Görüntü kalitesi", local, C.TRACK_TYPE_VIDEO)
                    .build().show();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("index", index);
    }

    @Override
    protected void onStop() {
        super.onStop();
        savePosition();
        // Ana ekrana dönünce ya da ekran kapanınca oynatma sürer; geri tuşu durdurur.
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (casting() || !local.getPlayWhenReady()
                || !getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            return;
        }
        try {
            enterPictureInPictureMode(new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(16, 9)).build());
        } catch (Exception e) {
            android.util.Log.e("tv", "pip", e);
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean small, Configuration config) {
        super.onPictureInPictureModeChanged(small, config);
        view.setUseController(!small);
        if (small) top.setVisibility(View.GONE);
        // Küçük pencere çarpıdan kapatıldı.
        else if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) finish();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        forgetBackup();
        index = Math.max(0, Math.min(intent.getIntExtra("index", 0), queue.size() - 1));
        play();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        savePosition();
        if (isFinishing()) Playback.sleep(0, null);
        if (cast != null) {
            cast.setSessionAvailabilityListener(null);
            cast.release();
        }
        if (local != null) {
            local.removeListener(errors);
            view.setPlayer(null);
            if (isFinishing()) {
                local.stop();
                local.clearMediaItems();
                stopService(new Intent(this, PlaybackService.class));
            }
        }
    }

    private Button button(String text, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(text);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setOnClickListener(action);
        return b;
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
