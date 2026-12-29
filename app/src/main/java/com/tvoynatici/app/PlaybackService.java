package com.tvoynatici.app;

import android.content.Intent;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

/** Bildirimdeki ve kilit ekranındaki oynatma düğmeleri. */
public class PlaybackService extends MediaSessionService {
    private MediaSession session;

    @Override
    public void onCreate() {
        super.onCreate();
        session = new MediaSession.Builder(this, Playback.player(this)).build();
        addSession(session);
    }

    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controller) {
        return session;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        Playback.player(this).stop();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        session.release();
        super.onDestroy();
    }
}
