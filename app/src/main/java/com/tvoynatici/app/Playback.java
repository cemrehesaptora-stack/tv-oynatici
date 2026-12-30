package com.tvoynatici.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

/** Oynatıcı ekranla servis arasında ortaktır; ekran kapansa da yaşar. */
class Playback {
    private static ExoPlayer player;
    private static final Handler clock = new Handler(Looper.getMainLooper());
    private static Runnable sleeper;
    private static long sleepAt;

    /** Ekran kapalıyken de çalışır; 0 zamanlayıcıyı kapatır. */
    static void sleep(int minutes, Runnable stop) {
        if (sleeper != null) clock.removeCallbacks(sleeper);
        sleeper = null;
        sleepAt = 0;
        if (minutes <= 0) return;
        sleepAt = System.currentTimeMillis() + minutes * 60_000L;
        sleeper = () -> {
            sleeper = null;
            sleepAt = 0;
            stop.run();
        };
        clock.postDelayed(sleeper, minutes * 60_000L);
    }

    static int sleepMinutesLeft() {
        return sleepAt == 0 ? 0 : (int) Math.ceil((sleepAt - System.currentTimeMillis()) / 60_000.0);
    }

    static ExoPlayer player(Context context) {
        if (player != null) return player;
        Context app = context.getApplicationContext();
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true);
        // Telefonda çözücüsü olmayan sesler (AC-3, E-AC-3, DTS, MP2) FFmpeg ile çözülür.
        player = new ExoPlayer.Builder(app, new DefaultRenderersFactory(app)
                        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                        .setEnableDecoderFallback(true))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(
                        new DefaultDataSource.Factory(app, http)))
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        // Yayında altyazı varsa kendiliğinden açılır; Türkçesi tercih edilir.
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setPreferredTextLanguage("tr")
                .setSelectUndeterminedTextLanguage(true)
                .build());
        return player;
    }
}
