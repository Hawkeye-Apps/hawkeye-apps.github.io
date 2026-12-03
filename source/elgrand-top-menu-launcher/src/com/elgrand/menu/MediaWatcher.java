package com.elgrand.menu;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.util.List;

/** Follows whatever is playing (radio app, Spotify, YouTube...) for the bottom bar. */
class MediaWatcher implements MediaSessionManager.OnActiveSessionsChangedListener {
    interface Ui { void nowPlaying(String text, boolean playing); void idle(String hint); }

    private final Context ctx;
    private final Ui ui;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaSessionManager msm;
    private MediaController ctl;
    private boolean listening;
    static final String HINT = "Long-press a button to change it  ·  cog for settings";

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { update(); }
        @Override public void onMetadataChanged(MediaMetadata m) { update(); }
        @Override public void onSessionDestroyed() { refresh(); }
    };

    MediaWatcher(Context c, Ui ui) { this.ctx = c; this.ui = ui; }

    ComponentName comp() { return new ComponentName(ctx, NotifListener.class); }

    boolean hasAccess() {
        String s = android.provider.Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(ctx.getPackageName());
    }

    void start() {
        if (ui != null && !(ui instanceof NowPlayingActivity) && !Prefs.b(ctx, Prefs.NOWPLAYING, true)) { ui.idle(HINT); return; }
        try {
            msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            msm.addOnActiveSessionsChangedListener(this, comp(), h);
            listening = true;
            pick(msm.getActiveSessions(comp()));
        } catch (Throwable t) {
            if (ui != null) ui.idle(hasAccess() ? HINT : "Now playing: allow notification access in Settings › System");
        }
    }

    void stop() {
        if (listening) { try { msm.removeOnActiveSessionsChangedListener(this); } catch (Throwable ignored) { } }
        listening = false;
        setCtl(null);
    }

    private void refresh() {
        try { pick(msm.getActiveSessions(comp())); } catch (Throwable t) { setCtl(null); update(); }
    }

    @Override public void onActiveSessionsChanged(List<MediaController> list) { pick(list); }

    private void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) {
            for (MediaController m : list) {
                PlaybackState s = m.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { best = m; break; }
            }
            if (best == null && !list.isEmpty()) best = list.get(0);
        }
        setCtl(best);
        update();
    }

    private void setCtl(MediaController m) {
        if (ctl != null) try { ctl.unregisterCallback(cb); } catch (Throwable ignored) { }
        ctl = m;
        if (ctl != null) ctl.registerCallback(cb, h);
    }

    private void update() {
        if (ui == null) return;
        if (ctl == null) { ui.idle(HINT); return; }
        MediaMetadata md = ctl.getMetadata();
        String title = null, artist = null;
        if (md != null) {
            title = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            if (title == null) title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
            artist = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
            if (artist == null) artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (artist == null) artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        }
        if (title == null) title = Apps.label(ctx, new ComponentName(ctl.getPackageName(), ""));
        if (title == null) { ui.idle(HINT); return; }
        PlaybackState s = ctl.getPlaybackState();
        boolean playing = s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
        ui.nowPlaying("♪  " + title + (artist != null && artist.length() > 0 ? "  —  " + artist : ""), playing);
    }

    MediaController controller() { return ctl; }

    /** Is this app's player open - a media session that is playing, paused or buffering?
     *  (Needs notification access; without it the answer is no and the app is simply opened.) */
    static boolean active(Context c, String pkg) {
        try {
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            for (MediaController mc : m.getActiveSessions(new ComponentName(c, NotifListener.class))) {
                if (!pkg.equals(mc.getPackageName())) continue;
                PlaybackState s = mc.getPlaybackState();
                int st = s == null ? 0 : s.getState();
                if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_BUFFERING) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    boolean playing() {
        if (ctl == null) return false;
        PlaybackState s = ctl.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    void prev() { if (ctl != null) ctl.getTransportControls().skipToPrevious(); else key(KeyEvent.KEYCODE_MEDIA_PREVIOUS); }
    void next() { if (ctl != null) ctl.getTransportControls().skipToNext(); else key(KeyEvent.KEYCODE_MEDIA_NEXT); }
    void toggle() {
        if (ctl == null) { key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); return; }
        if (playing()) ctl.getTransportControls().pause(); else ctl.getTransportControls().play();
    }

    /** Opens the app that is playing. Returns false if nothing is. */
    boolean openPlayer() {
        if (ctl == null) return false;
        PendingIntent pi = ctl.getSessionActivity();
        if (pi != null) { try { pi.send(); return true; } catch (Exception ignored) { } }
        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(ctl.getPackageName());
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
        return true;
    }

    private void key(int code) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        long t = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
    }
}
