package com.tvoynatici.app;

import android.content.Context;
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
