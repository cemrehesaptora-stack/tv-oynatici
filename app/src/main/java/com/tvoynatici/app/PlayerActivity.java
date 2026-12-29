package com.tvoynatici.app;

import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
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
import java.util.List;

public class PlayerActivity extends AppCompatActivity {
    /** Listede görünen kanallar; ileri/geri bunların içinde dolaşır. */
    static List<Channel> queue = new ArrayList<>();

    private int index;
    private ExoPlayer local;
    private CastPlayer cast;
    private PlayerView view;
    private TextView title;
    private boolean triedHls;
    private LinearLayout top;
    private Player.Listener errors;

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
            public void onPlayerError(PlaybackException error) {
                android.util.Log.e("tv", "play", error);
                // Uzantısız yayınlar çoğunlukla HLS'tir; bir kez öyle dene.
                if (!triedHls) {
                    triedHls = true;
                    start(local, MimeTypes.APPLICATION_M3U8, current().url);
                } else {
                    toast("Bu kanal açılamadı");
                }
            }
        };
        local.addListener(errors);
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
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(button("⏮", v -> step(-1)));
        top.addView(button("⏭", v -> step(1)));
        top.addView(button("HD", v -> quality()));
        MediaRouteButton route = new MediaRouteButton(this);
        top.addView(route, new LinearLayout.LayoutParams(-2, -2));
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        view.setControllerVisibilityListener(
                (PlayerView.ControllerVisibilityListener) visibility -> top.setVisibility(visibility));
        setContentView(root);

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
        return queue.get(index);
    }

    private boolean casting() {
        return cast != null && cast.isCastSessionAvailable();
    }

    private void play() {
        Channel ch = current();
        triedHls = false;
        Store.watched(this, ch);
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
        index = Math.max(0, Math.min(intent.getIntExtra("index", 0), queue.size() - 1));
        play();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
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
