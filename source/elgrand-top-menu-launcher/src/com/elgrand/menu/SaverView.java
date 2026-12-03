package com.elgrand.menu;

import android.content.Context;
import android.graphics.*;
import android.media.MediaPlayer;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The screensaver picture: the chosen video full screen (cropped to fill, muted), with our header on top:
 *  映像, weather icon, temperature, ruled lines and the clock.
 *  The video NEVER asks for audio focus and plays at volume 0, so the radio / music app keeps playing.
 *  If the file is missing or can't be played (USB stick out), it shows the header on black instead. */
class SaverView extends FrameLayout implements SurfaceHolder.Callback {
    static final String VIDEO = "ss_video", MODE = "ss_mode", OVERLAY = "ss_overlay";
    static final int LOOP = 0, ONCE = 1, FOLDER = 2;
    static final String[] EXT = {".mp4", ".m4v", ".mkv", ".webm", ".mov", ".3gp", ".ts"};

    private final SurfaceView surface;
    private final Overlay overlay;
    private MediaPlayer mp;
    private boolean hasSurface, running;
    private List<File> list = new ArrayList<>();
    private int idx;

    SaverView(Context c) {
        super(c);
        setBackgroundColor(0xFF000000);
        surface = new SurfaceView(c);
        surface.getHolder().addCallback(this);
        addView(surface, new LayoutParams(-1, -1, Gravity.CENTER));
        overlay = new Overlay(c);
        addView(overlay, new LayoutParams(-1, -1));
    }

    void start() {
        running = true; errors = 0;
        Context c = getContext();
        boolean show = Prefs.b(c, OVERLAY, true);
        String path = Prefs.s(c, VIDEO, "");
        File f = new File(path);
        list.clear(); idx = 0;
        if (path.length() > 0 && f.isFile()) {
            if (Prefs.i(c, MODE, LOOP) == FOLDER) {
                list.addAll(videos(f.getParentFile()));
                idx = Math.max(0, list.indexOf(f));
            }
            if (list.isEmpty()) list.add(f);
        }
        overlay.setVisibility(show || list.isEmpty() ? VISIBLE : GONE);   // no video: always show the clock and weather
        overlay.start();
        if (list.isEmpty()) { surface.setVisibility(GONE); return; }
        surface.setVisibility(VISIBLE);
        if (hasSurface) play();
    }

    void stop() {
        running = false;
        overlay.stop();
        release();
    }

    static List<File> videos(File dir) {
        List<File> out = new ArrayList<>();
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs == null) return out;
        Arrays.sort(fs, new java.util.Comparator<File>() { public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); } });
        for (File x : fs) if (x.isFile() && isVideo(x.getName())) out.add(x);
        return out;
    }

    static boolean isVideo(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        for (String e : EXT) if (l.endsWith(e)) return true;
        return false;
    }

    private void play() {
        release();
        if (!running || list.isEmpty()) return;
        final File f = list.get(idx);
        try {
            mp = new MediaPlayer();
            mp.setDataSource(f.getPath());
            mp.setDisplay(surface.getHolder());
            mp.setVolume(0f, 0f);                       // silent, and no requestAudioFocus(): the music keeps playing
            mp.setLooping(false);   // v5.7: we loop it ourselves on completion - some TV-box players ignore setLooping
            mp.setScreenOnWhilePlaying(true);
            mp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() { public void onVideoSizeChanged(MediaPlayer p, int w, int h) { fit(w, h); } });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { public void onCompletion(MediaPlayer p) { next(); } });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() { public boolean onError(MediaPlayer p, int what, int extra) { error(); return true; } });
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { public void onPrepared(MediaPlayer p) { if (running) { errors = 0; p.setVolume(0f, 0f); p.start(); } } });
            mp.prepareAsync();
        } catch (Throwable t) { failed(); }
    }

    private void next() {
        if (!running) return;
        int mode = Prefs.i(getContext(), MODE, LOOP);
        if (mode == ONCE) { release(); surface.setVisibility(GONE); overlay.setVisibility(VISIBLE); return; }   // then the clock on black
        if (mode == FOLDER && list.size() > 1) { idx = (idx + 1) % list.size(); play(); return; }
        // LOOP (or a folder with one video): back to the start. If the player won't restart, open the file afresh.
        try { mp.seekTo(0); mp.start(); } catch (Throwable t) { play(); }
    }

    /** A playback error: try again (up to 3 times, half a second apart) before falling back to the clock on black. */
    private int errors;
    private void error() {
        release();
        if (running && ++errors <= 3) { postDelayed(new Runnable() { public void run() { if (running) play(); } }, 500); return; }
        failed();
    }

    private void failed() {
        release();
        surface.setVisibility(GONE);
        overlay.setVisibility(VISIBLE);
    }

    private void release() {
        if (mp != null) { try { mp.reset(); mp.release(); } catch (Throwable ignored) { } mp = null; }
    }

    /** Fill the screen keeping the picture's shape (crop the edges rather than show black bars). */
    private int vidW, vidH;
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); if (vidW > 0) post(new Runnable() { public void run() { fit(vidW, vidH); } }); }
    private void fit(int vw, int vh) {
        vidW = vw; vidH = vh;
        if (vw <= 0 || vh <= 0 || getWidth() <= 0) return;
        float s = Math.max(getWidth() / (float) vw, getHeight() / (float) vh);
        LayoutParams lp = (LayoutParams) surface.getLayoutParams();
        lp.width = Math.round(vw * s); lp.height = Math.round(vh * s); lp.gravity = Gravity.CENTER;
        surface.setLayoutParams(lp);
    }

    @Override public void surfaceCreated(SurfaceHolder h) { hasSurface = true; if (running && !list.isEmpty()) play(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
    @Override public void surfaceDestroyed(SurfaceHolder h) { hasSurface = false; release(); }

    /** Our header over the video. Redraws once a minute (clock) and when the forecast changes. */
    static final class Overlay extends View {
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG), jp = new Paint(Paint.ANTI_ALIAS_FLAG), lp = new Paint(), bp = new Paint(), ip = new Paint();
        private final Rect dst = new Rect();
        private static final SimpleDateFormat F24 = new SimpleDateFormat("HH:mm", Locale.getDefault()), F12 = new SimpleDateFormat("h:mm", Locale.getDefault());
        private final Date now = new Date();
        private final Runnable tick = new Runnable() { public void run() {
            invalidate();
            long t = System.currentTimeMillis();
            postDelayed(this, 60000 - t % 60000 + 50);
        } };

        Overlay(Context c) {
            super(c);
            tp.setTypeface(Style.fontMed(c)); jp.setTypeface(Style.fontMed(c));
            Style.smooth(tp); Style.smooth(jp);
            tp.setLetterSpacing(0.03f);
            ip.setFilterBitmap(false);
        }

        void start() {
            Weather.saver = new Weather.Listener() { public void changed() { invalidate(); } };
            Weather.refresh(getContext(), false);
            removeCallbacks(tick); post(tick);
        }
        void stop() { if (Weather.saver != null) Weather.saver = null; removeCallbacks(tick); }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {   // soft dark band so the header reads over any video
            float u = Style.u(this);
            bp.setShader(new LinearGradient(0, 0, 0, 150 * u, new int[]{0xBE000000, 0x66000000, 0x00000000}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas c) {
            Context ctx = getContext();
            float u = Style.u(this), W = getWidth(), mx = W * 0.055f, cy = HeaderView.CY * u;
            c.drawRect(0, 0, W, 150 * u, bp);
            tp.setTextSize(70 * u);
            Paint.FontMetrics fm = tp.getFontMetrics(); float base = cy - (fm.ascent + fm.descent) / 2;
            // 映像 - packed, narrow
            jp.setTextSize(70 * u); Style.headerShadow(jp, u); Style.headerText(jp, cy, ctx);
            jp.setStyle(Paint.Style.FILL_AND_STROKE); jp.setStrokeWidth(1.4f * u);
            float x = mx + Style.jp(c, "映像", mx, base, jp) + 26 * u;
            jp.setShader(null);
            // weather icon + temperature
            Weather.Data d = Weather.data(ctx);
            if (d != null) {
                Bitmap b = Style.pixel3d(ctx, WeatherActivity.res(d.icon));
                dst.set((int) x, (int) (cy - 44 * u), (int) (x + 84 * u), (int) (cy + 40 * u));
                c.drawBitmap(b, null, dst, ip);
                x += 84 * u + 16 * u;
            }
            String t = d == null ? "--°" : d.temp;
            Style.headerShadow(tp, u); Style.headerText(tp, cy, ctx);
            c.drawText(t, x, base, tp);
            x += tp.measureText(t);
            // clock
            now.setTime(System.currentTimeMillis());
            String clk = (Prefs.b(ctx, Prefs.CLOCK24, android.text.format.DateFormat.is24HourFormat(ctx)) ? F24 : F12).format(now);
            tp.setTextSize(69 * u); float cw = tp.measureText(clk);
            Style.headerText(tp, cy, ctx);
            tp.setStyle(Paint.Style.FILL_AND_STROKE); tp.setStrokeWidth(1.8f * u);
            c.drawText(clk, W - mx - cw, base, tp);
            tp.setStyle(Paint.Style.FILL); tp.setStrokeWidth(0); tp.setShader(null);
            // five ruled lines between
            lp.setColor(Style.headerRule(ctx)); lp.setStrokeWidth(Math.max(1, 2 * u));
            float x0 = x + 22 * u, x1 = W - mx - cw - 28 * u, ly = cy - 2 * HeaderView.RULE_GAP * u;
            if (x1 > x0) for (int i = 0; i < 5; i++) c.drawLine(x0, ly + i * HeaderView.RULE_GAP * u, x1, ly + i * HeaderView.RULE_GAP * u, lp);
        }
    }
}
