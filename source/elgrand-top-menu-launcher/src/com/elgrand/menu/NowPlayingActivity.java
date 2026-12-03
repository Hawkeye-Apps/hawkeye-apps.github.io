package com.elgrand.menu;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Full "NOW PLAYING" screen: artwork, read-out boxes, progress and controls, in the E51 style. */
public class NowPlayingActivity extends Activity implements MediaWatcher.Ui {
    private MediaWatcher media;
    private HeaderView header;
    private ArtView art;
    private InfoBox bTitle, bArtist, bAlbum, bSource;
    private VuMeter vu;
    private int vuMode;                       // 0 live, 1 animated, 2 off
    private android.media.audiofx.Visualizer vis;
    private final android.media.audiofx.Visualizer.MeasurementPeakRms vuMeas = new android.media.audiofx.Visualizer.MeasurementPeakRms();
    private int silentTicks;
    private final java.util.Random rnd = new java.util.Random();
    private float animL, animR;
    private final Runnable vuTick = new Runnable() { public void run() { h.postDelayed(this, vuStep()); } };
    private ProgressView progress;
    private NButton prev, play, next, volDown, volUp, openApp, styleBtn;
    private final List<NButton> custom = new ArrayList<>();
    private InfoBar hint;
    private Layout root;
    private final Handler h = new Handler(Looper.getMainLooper());
    private String artKey;   // what the current artwork was loaded from
    // time bar: redraw twice a second only while something is actually playing (paused / stopped: nothing moves)
    private final Runnable tick = new Runnable() { public void run() {
        if (media.playing()) { progress.invalidate(); syncGrey(); }
        h.postDelayed(this, 500);
    } };
    private GreyMedia grey;          // style 2 (null when using style 1)
    private String greySig;
    private int theme;
    private PlaybackState.CustomAction greyAct;

    // ------------------------------------------------------------------ views

    /** Artwork in a dark bevelled frame. */
    class ArtView extends View {
        private final RectF inner = new RectF();
        Bitmap bmp; boolean isIcon;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final RectF r = new RectF();
        ArtView(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            float u = Style.u(this);
            r.set(0, 0, getWidth() - 3 * u, getHeight() - 5 * u);
            Style.plate(c, r, 10 * u, false, u);
            float in = 12 * u;
            RectF a = inner; a.set(r.left + in, r.top + in, r.right - in, r.bottom - in);
            p.setColor(0xFF0A0A0A); c.drawRect(a, p);
            if (bmp == null) return;
            if (isIcon) { float s = a.width() * 0.45f; a.inset((a.width() - s) / 2, (a.height() - s) / 2); }
            else { // fit, keeping aspect
                float bw = bmp.getWidth(), bh = bmp.getHeight(), sc = Math.min(a.width() / bw, a.height() / bh);
                float w = bw * sc, hh = bh * sc;
                a.set(a.centerX() - w / 2, a.centerY() - hh / 2, a.centerX() + w / 2, a.centerY() + hh / 2);
            }
            if (Style.isPixel(bmp)) p.setFilterBitmap(false);   // OEM-style colour icon: blocky, colours kept
            c.drawBitmap(bmp, null, a, p);
            p.setColorFilter(null); p.setFilterBitmap(true);
        }
    }

    /** Dark inset track with an orange fill and the times; tap to seek when the app allows it. */
    class ProgressView extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        ProgressView(Context c) { super(c); tp.setTypeface(Style.fontMed(c)); }
        long[] pos() {   // {position, duration}
            MediaController m = media.controller();
            if (m == null) return new long[]{0, 0};
            PlaybackState s = m.getPlaybackState();
            MediaMetadata md = m.getMetadata();
            long dur = md == null ? 0 : md.getLong(MediaMetadata.METADATA_KEY_DURATION);
            if (s == null) return new long[]{0, dur};
            long pos = s.getPosition();
            if (s.getState() == PlaybackState.STATE_PLAYING && s.getLastPositionUpdateTime() > 0)
                pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
            if (dur > 0) pos = Math.min(pos, dur);
            return new long[]{Math.max(0, pos), dur};
        }
        /** Track ends: start time sits flush with the left edge of the TITLE / ARTIST boxes, end time at the right. */
        float[] track(long dur) {
            float u = Style.u(this);
            tp.setTextSize(30 * u);
            String w = dur >= 3600_000 ? "0:00:00" : "00:00";
            float tw = tp.measureText(w);
            return new float[]{tw + 18 * u, getWidth() - tp.measureText(dur > 0 ? w : "LIVE") - 18 * u};
        }
        @Override protected void onDraw(Canvas c) {
            float u = Style.u(this);
            long[] pd = pos();
            float th = getHeight() * 0.36f, top = 4 * u;
            float[] tk = track(pd[1]);
            r.set(tk[0], top, tk[1], top + th);
            p.setColor(0xFF0A0A0A); c.drawRect(r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, 1.5f * u)); p.setColor(0xFF5A5A5E); c.drawRect(r, p);
            p.setStyle(Paint.Style.FILL);
            boolean live = pd[1] <= 0;
            float f = live ? 1f : Math.min(1f, pd[0] / (float) pd[1]);
            if (media.controller() != null) {
                p.setShader(Style.vshader(r.top, r.bottom, PROG, null));
                p.setAlpha(live ? 110 : 255);
                c.drawRect(r.left + 2 * u, r.top + 2 * u, r.left + 2 * u + (r.width() - 4 * u) * f, r.bottom - 2 * u, p);
                p.setShader(null); p.setAlpha(255);
            }
            tp.setTextSize(30 * u); tp.setShadowLayer(1.2f * u, 1.5f * u, 1.5f * u, 0xE0000000);
            float cy = r.centerY();
            Style.buttonText(tp, cy, getContext());   // playback times follow day / night
            String a = fmt(pd[0]), b = live ? "LIVE" : fmt(pd[1]);
            c.drawText(a, 0, InfoBox.mid(tp, cy), tp);                                   // flush with the boxes above
            c.drawText(b, getWidth() - tp.measureText(b), InfoBox.mid(tp, cy), tp);       // flush with the right edge
            tp.setShader(null);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            MediaController m = media.controller();
            if (e.getAction() != MotionEvent.ACTION_UP || m == null) return true;
            long[] pd = pos();
            PlaybackState s = m.getPlaybackState();
            if (pd[1] > 0 && s != null && (s.getActions() & PlaybackState.ACTION_SEEK_TO) != 0) {
                float[] tk = track(pd[1]);
                float f = Math.max(0, Math.min(1, (e.getX() - tk[0]) / (tk[1] - tk[0])));
                m.getTransportControls().seekTo((long) (f * pd[1]));
            }
            return true;
        }
    }

    private static final int[] PROG = {0xFFFFD394, 0xFFF0943E, 0xFFC8641E};

    static String fmt(long ms) {
        long s = ms / 1000, hh = s / 3600, mm = (s / 60) % 60, ss = s % 60;
        return hh > 0 ? String.format("%d:%02d:%02d", hh, mm, ss) : String.format("%d:%02d", mm, ss);
    }

    /** Places everything on the 1280x720 design grid. */
    class Layout extends ViewGroup {
        Layout(Context c) { super(c); }
        @Override protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(MeasureSpec.getSize(ws), MeasureSpec.getSize(hs));
            place(true);
        }
        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) { place(false); }
        void put(View v, float x0, float y0, float x1, float y1, boolean measure) {
            if (v.getParent() != this) return;
            if (measure) v.measure(MeasureSpec.makeMeasureSpec((int) (x1 - x0), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((int) (y1 - y0), MeasureSpec.EXACTLY));
            else v.layout((int) x0, (int) y0, (int) x1, (int) y1);
        }
        void place(boolean m) {
            int W = getMeasuredWidth(), H = getMeasuredHeight();
            float v = H / 720f, u = Style.u(getContext()), mx = W * 0.055f;
            put(header, 0, 0, W, Style.HEADER_H * v, m);
            float T = Style.HEADER_H + 4;                     // content starts under the (now higher) header
            float as = 340 * v;
            put(art, mx, T * v, mx + as + 3 * u, T * v + as + 5 * u, m);
            float ix = mx + as + 34 * u, bh = 64 * v, gap = 10 * v;
            InfoBox[] bx = {bTitle, bArtist, bAlbum, bSource};
            // boxes and progress stop short of the right edge to make room for the L / R meters
            boolean vuOn = vu.getVisibility() == View.VISIBLE;
            float vuW = (vu.style == VuMeter.CLASSIC ? 196 : 150) * u,   // classic dials need a wider face
                  ir = vuOn ? W - mx - vuW - 22 * u : W - mx;
            for (int i = 0; i < 4; i++) { float y = (T + 2) * v + i * (bh + gap); put(bx[i], ix, y, ir + 3 * u, y + bh + 4 * u, m); }
            float py = (T + 2) * v + 4 * (bh + gap) + 2 * v;
            put(progress, ix, py, W - mx, py + 56 * v, m);   // left edge = box left edge   // time bar runs full width under the meters
            float srcBot = (T + 2) * v + 3 * (bh + gap) + bh;    // meters end level with the SOURCE box
            put(vu, W - mx - vuW, (T + 2) * v, W - mx + 3 * u, srcBot + 5 * u, m);
            // controls row
            float cy0 = (Style.BAR_TOP - 19 - 78) * v, ch = 74 * v, x = mx, sx = 3 * u, sy = 5 * u, g = 14 * u;
            float tw = 118 * u;
            for (NButton b : new NButton[]{prev, play, next}) { put(b, x, cy0, x + tw + sx, cy0 + ch + sy, m); x += tw + g; }
            x += 10 * u;
            // right-hand group: VOL -, VOL +, OPEN APP, STYLE 2
            float right = W - mx;
            float tw2 = 128 * u;
            put(styleBtn, right - tw2, cy0, right + sx, cy0 + ch + sy, m); right -= tw2 + g;
            float ow = 205 * u;
            put(openApp, right - ow, cy0, right + sx, cy0 + ch + sy, m); right -= ow + g;
            float vw = 108 * u;
            put(volUp, right - vw, cy0, right + sx, cy0 + ch + sy, m); right -= vw + g;
            put(volDown, right - vw, cy0, right + sx, cy0 + ch + sy, m); right -= vw + g;
            // the app's extra buttons fill the gap in the middle; any that don't fit are left off
            for (NButton b : custom) {
                float bw = ch * 1.25f;
                if (x + bw > right) { put(b, -1000, cy0, -1000 + bw, cy0 + ch, m); continue; }
                put(b, x, cy0, x + bw + sx, cy0 + ch + sy, m); x += bw + g;
            }
            put(hint, mx, Style.BAR_TOP * v, W - mx + 3 * u, (Style.BAR_TOP + Style.BAR_H) * v + 4 * u, m);   // same bar as every screen
        }
    }

    // ------------------------------------------------------------------ lifecycle

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = new Layout(this);
        root.setBackground(Style.bg(this));
        header = new HeaderView(this, "MEDIA", true)   /* clock shown on Media too */;
        header.jp = "メディア";
        int mx = (int) (getResources().getDisplayMetrics().widthPixels * 0.055f);
        header.setPadding(mx, 0, mx, 0);
        art = new ArtView(this);
        bTitle = new InfoBox(this, "TITLE"); bArtist = new InfoBox(this, "ARTIST");
        bAlbum = new InfoBox(this, "ALBUM"); bSource = new InfoBox(this, "SOURCE");
        progress = new ProgressView(this);
        prev = glyph(NButton.G_PREV); play = glyph(NButton.G_PLAY); next = glyph(NButton.G_NEXT);
        volDown = new NButton(this).label("VOL −"); volUp = new NButton(this).label("VOL +");
        volDown.textFrac = volUp.textFrac = 0.38f;
        openApp = new NButton(this).label("OPEN APP"); openApp.textFrac = 0.34f; openApp.iconFrac = 0.6f;
        styleBtn = new NButton(this).label("STYLE 2"); styleBtn.textFrac = 0.34f;
        hint = new InfoBar(this, false);
        hint.setJp("メディア");   // v4.8: Japanese at the start of the bar, back button at the end
        hint.setBack(new View.OnClickListener() { public void onClick(View v) { onBackPressed(); } });
        vu = new VuMeter(this);
        vu.style = Prefs.i(this, "vu_style", VuMeter.LED);
        vu.setClickable(true);
        vu.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            int st = (vu.style + 1) % 3;   // tap: LED -> classic -> off (dim spectrum) -> LED
            Prefs.put(NowPlayingActivity.this, "vu_style", st);
            vu.setStyle(st);
            vu.requestLayout();   // re-place: the classic dials use a wider column
        }});
        for (View v : new View[]{header, art, bTitle, bArtist, bAlbum, bSource, progress, vu, prev, play, next, volDown, volUp, openApp, styleBtn, hint}) root.addView(v);

        prev.setOnClickListener(click(new Runnable() { public void run() { media.prev(); } }));
        play.setOnClickListener(click(new Runnable() { public void run() { media.toggle(); } }));
        next.setOnClickListener(click(new Runnable() { public void run() { media.next(); } }));
        volDown.setOnClickListener(click(new Runnable() { public void run() { vol(AudioManager.ADJUST_LOWER); } }));
        volUp.setOnClickListener(click(new Runnable() { public void run() { vol(AudioManager.ADJUST_RAISE); } }));
        openApp.setOnClickListener(click(new Runnable() { public void run() {
            if (!media.openPlayer()) hint.setText("Nothing is playing");
        }}));
        styleBtn.setOnClickListener(click(new Runnable() { public void run() { switchStyle(2); } }));
        styleBtn.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean f) { if (f) hint.setText("Switch to the grey style"); } });
        media = new MediaWatcher(this, this);
        theme = Prefs.i(this, Prefs.MEDIA_THEME, 1);
        if (theme == 2) {
            // Style 2 draws the same data in the grey FM 一般情報 look; the style 1 views stay as the data holders.
            grey = new GreyMedia(this);
            grey.trkUp.setOnClickListener(click(new Runnable() { public void run() { media.next(); } }));
            grey.trkDown.setOnClickListener(click(new Runnable() { public void run() { media.prev(); } }));
            grey.volUp.setOnClickListener(click(new Runnable() { public void run() { vol(AudioManager.ADJUST_RAISE); } }));
            grey.volDown.setOnClickListener(click(new Runnable() { public void run() { vol(AudioManager.ADJUST_LOWER); } }));
            grey.play.setOnClickListener(click(new Runnable() { public void run() { media.toggle(); } }));
            grey.rStyle.setOnClickListener(click(new Runnable() { public void run() { switchStyle(1); } }));
            grey.rOpen.setOnClickListener(click(new Runnable() { public void run() { if (!media.openPlayer()) { hint.setText("Nothing is playing"); syncGrey(); } } }));
            grey.rAction.setOnClickListener(click(new Runnable() { public void run() {
                MediaController m = media.controller();
                if (m != null && greyAct != null) m.getTransportControls().sendCustomAction(greyAct.getAction(), greyAct.getExtras());
            }}));
            setContentView(grey);
        } else setContentView(root);
    }

    private NButton glyph(int g) { NButton b = new NButton(this); b.glyph = g; return b; }
    private View.OnClickListener click(final Runnable r) { return new View.OnClickListener() { public void onClick(View v) { r.run(); } }; }

    private void vol(int dir) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
        int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC), max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        hint.setText("Volume  " + cur + " / " + max);
        syncGrey();
    }

    @Override protected void onResume() {
        super.onResume(); Style.immersive(this);
        if (Prefs.i(this, Prefs.MEDIA_THEME, 1) != theme) { recreate(); return; }
        Apps.load(this, null);
        media.start();
        if (media.controller() == null && !media.hasAccess()) idle("");
        h.post(tick);
        startVu();
        if (grey != null) grey.play.requestFocus(); else play.requestFocus();
    }
    @Override protected void onPause() { h.removeCallbacks(tick); stopVu(); media.stop(); super.onPause(); }

    // ------------------------------------------------------------------ VU meters

    private boolean micGranted() {
        return android.os.Build.VERSION.SDK_INT < 23 || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void startVu() {
        vuMode = Prefs.i(this, Prefs.VU_MODE, 0);
        vu.setVisibility(vuMode == 2 || grey != null ? View.GONE : View.VISIBLE);
        root.requestLayout();
        if (vuMode == 2 || grey != null) return;
        if (vuMode == 0) {
            if (!micGranted()) {
                // Android only hands out the output level to apps with the audio-capture permission
                if (!Prefs.b(this, "vu_asked", false) && android.os.Build.VERSION.SDK_INT >= 23) {
                    Prefs.put(this, "vu_asked", true);
                    requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 41);
                }
            } else openVis();
        }
        silentTicks = 0;
        h.removeCallbacks(vuTick); h.post(vuTick);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == 41 && micGranted()) openVis();
    }

    private void openVis() {
        if (vis != null) return;
        try {
            vis = new android.media.audiofx.Visualizer(0);   // session 0 = everything the box is playing
            vis.setEnabled(false);
            int[] range = android.media.audiofx.Visualizer.getCaptureSizeRange();
            int size = Math.max(range[0], Math.min(512, range[1]));       // 512 samples: enough bass detail
            vis.setCaptureSize(size);
            fft = new byte[size];
            vis.setMeasurementMode(android.media.audiofx.Visualizer.MEASUREMENT_MODE_PEAK_RMS);
            vis.setEnabled(true);
        } catch (Throwable t) { vis = null; }
    }

    private void stopVu() {
        h.removeCallbacks(vuTick);
        if (vis != null) { try { vis.setEnabled(false); vis.release(); } catch (Throwable ignored) { } vis = null; }
        vAvg[0] = vAvg[1] = Float.NaN;
    }

    private int restTicks;
    private byte[] fft;
    private final float[] vAvg = {Float.NaN, Float.NaN}, vDev = {3f, 3f};

    private final float[] spec = new float[VuMeter.BANDS], specAvg = new float[VuMeter.BANDS];
    /** 12 log-spaced bands for the dim frequency display, each auto-levelled like the meters. */
    private void spectrum(int bins) {
        int lo = 1;
        for (int i = 0; i < VuMeter.BANDS; i++) {
            int hi = Math.max(lo + 1, (int) Math.round(Math.pow(bins / 2.0, (i + 1) / (double) VuMeter.BANDS)));
            float db = band(lo, Math.min(hi, bins));
            if (specAvg[i] == 0) specAvg[i] = db;
            specAvg[i] += (db - specAvg[i]) * 0.03f;
            spec[i] = Math.max(0f, Math.min(1f, 0.45f + (db - specAvg[i]) / 12f));
            lo = hi;
        }
        vu.setBands(spec);
    }

    /** Energy of FFT bins lo..hi in dB. */
    private float band(int lo, int hi) {
        double e = 0;
        for (int k = lo; k < hi; k++) { int re = fft[2 * k], im = fft[2 * k + 1]; e += re * re + im * im; }
        return (float) (10 * Math.log10(e + 1));
    }

    /** Auto-gain: each channel tracks its own recent average (~1.5 s) and spread, and the bar
     *  shows how far the sound is above or below that, centred on half-way. Big, lively movement
     *  whatever the station's loudness — visually pleasing rather than a calibrated meter. */
    private float expand(int ch, float db, float gain) {
        if (Float.isNaN(vAvg[ch])) vAvg[ch] = db;
        vAvg[ch] += (db - vAvg[ch]) * 0.035f;
        vDev[ch] += (Math.abs(db - vAvg[ch]) - vDev[ch]) * 0.035f;
        float spread = Math.max(1.2f, vDev[ch]);
        float z = (db - vAvg[ch]) / spread;
        return Math.max(0.04f, Math.min(1f, 0.38f + 0.22f * gain * z));   // tuned so bars hover ~half-way with big swings
    }
    /** One meter update; returns the delay to the next one (slower while idle). */
    private long vuStep() {
        MediaController m = media.controller();
        PlaybackState st = m == null ? null : m.getPlaybackState();
        boolean playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
        float l = 0, r = 0;
        boolean live = false;
        if (vis != null && vuMode == 0) {
            try {
                android.media.audiofx.Visualizer.MeasurementPeakRms pr = vuMeas;
                vis.getMeasurementPeakRms(pr);
                if (pr.mPeak > -9000) { silentTicks = 0; live = true; } else silentTicks++;
                if (live) {
                    // L follows the bass end, R the mids and treble, so the two move independently with the music.
                    float lowDb, highDb;
                    if (fft != null && vis.getFft(fft) == android.media.audiofx.Visualizer.SUCCESS) {
                        int bins = fft.length / 2;
                        lowDb = band(1, Math.max(2, bins / 32));            // ~85-700 Hz
                        highDb = band(Math.max(3, bins / 16), bins / 2);     // ~1.4-11 kHz
                        if (vu.style == VuMeter.SPECTRUM) spectrum(bins);
                    } else { lowDb = highDb = pr.mRms / 100f; }            // no spectrum: both from RMS
                    int sens = Prefs.i(NowPlayingActivity.this, Prefs.VU_SENS, 1);
                    float gain = sens == 0 ? 0.7f : sens == 2 ? 1.45f : 1.0f;
                    l = expand(0, lowDb, gain);
                    r = expand(1, highDb, gain);
                } else if (silentTicks < 60) live = true;            // brief gap: let the bars fall naturally
            } catch (Throwable e) { live = false; }
        }
        if (!live && playing && vuMode != 2) {
            // animated: music-like movement while something is playing
            animL += (0.35f + rnd.nextFloat() * 0.55f - animL) * (rnd.nextFloat() < 0.3f ? 0.9f : 0.35f);
            animR += (0.35f + rnd.nextFloat() * 0.55f - animR) * (rnd.nextFloat() < 0.3f ? 0.9f : 0.35f);
            l = animL; r = animR;
        }
        if (!playing && !live) { l = 0; r = 0; }
        vu.set(l, r);
        restTicks = (l == 0 && r == 0) ? Math.min(restTicks + 1, 100) : 0;
        return restTicks > 40 ? 400 : 50;   // 20 fps while moving, 2.5 checks/s once at rest
    }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) Style.immersive(this); }

    // ------------------------------------------------------------------ data

    @Override public void nowPlaying(String text, boolean playing) { render(); }

    @Override public void idle(String hintText) {
        MediaController m = media.controller();
        if (m != null) { render(); return; }
        bTitle.set("Nothing playing"); bArtist.set(""); bAlbum.set(""); bSource.set("");
        art.bmp = Style.pixel3d(this, R.drawable.ic3_radio); art.isIcon = true; art.invalidate(); artKey = null;
        play.glyph = NButton.G_PLAY; play.invalidate();
        setCustom(null, null);
        openApp.icon(null);
        hint.setText(media.hasAccess() ? "Start a radio or music app and it will appear here"
                : "Allow notification access: Settings › System › Notification access");
        syncGrey();
    }

    private void render() {
        MediaController m = media.controller();
        if (m == null) { idle(""); return; }
        MediaMetadata md = m.getMetadata();
        PlaybackState st = m.getPlaybackState();
        String pkg = m.getPackageName();
        String appName = Apps.label(this, new ComponentName(pkg, ""));
        if (appName == null) appName = pkg;

        String title = str(md, MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE);
        String artist = str(md, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_AUTHOR);
        String album = str(md, MediaMetadata.METADATA_KEY_ALBUM, MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION, MediaMetadata.METADATA_KEY_GENRE);
        if (artist != null && artist.equals(album)) album = null;
        bTitle.set(title == null ? appName : title);
        bArtist.set(artist);
        boolean radio = appName.toLowerCase().contains("radio") || pkg.toLowerCase().contains("radio") || pkg.toLowerCase().contains("tunein");
        String lab = radio ? "STATION" : "ALBUM";
        if (!lab.equals(bAlbum.label)) { bAlbum.label = lab; bAlbum.invalidate(); }
        bAlbum.set(album);
        bSource.set(appName);

        boolean playing = st != null && (st.getState() == PlaybackState.STATE_PLAYING || st.getState() == PlaybackState.STATE_BUFFERING);
        play.glyph = playing ? NButton.G_PAUSE : NButton.G_PLAY; play.invalidate();
        long acts = st == null ? -1 : st.getActions();
        prev.setAlpha((acts & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0 ? 1f : 0.4f);
        next.setAlpha((acts & PlaybackState.ACTION_SKIP_TO_NEXT) != 0 ? 1f : 0.4f);

        Bitmap appIcon = appIcon(pkg);
        openApp.icon(appIcon);
        setCustom(m, st);
        loadArt(md, appIcon);

        String state = st == null ? "" : stateName(st.getState());
        hint.setText(state + "  ·  " + appName);
        progress.invalidate();
        syncGrey();
    }

    /** Saves the chosen Media style and redraws this screen in it (the setting in Display follows). */
    private void switchStyle(int s) {
        Prefs.put(this, Prefs.MEDIA_THEME, s);
        recreate();
    }

    /** Copies what style 1 shows into the style 2 screen. */
    private void syncGrey() {
        if (grey == null) return;
        MediaController m = media.controller();
        grey.title = bTitle.value;
        grey.rArtist.label(bArtist.value);
        grey.rAlbum.caption = bAlbum.label; grey.rAlbum.label(bAlbum.value);
        grey.rSource.label(bSource.value);
        long[] pd = progress.pos();
        if (m == null) { grey.rTime.label(""); grey.rTime.progress = -1; }
        else if (pd[1] <= 0) { grey.rTime.label(fmt(pd[0]) + "   LIVE"); grey.rTime.progress = -1; }
        else { grey.rTime.label(fmt(pd[0]) + "  /  " + fmt(pd[1])); grey.rTime.progress = pd[0] / (float) pd[1]; }
        grey.rTime.invalidate();
        grey.art = art.bmp; grey.artIsIcon = art.isIcon;
        grey.play.glyph = play.glyph;
        grey.play.label(play.glyph == NButton.G_PAUSE ? "一時停止" : "再生");
        grey.trkUp.setAlpha(next.getAlpha()); grey.trkDown.setAlpha(prev.getAlpha());
        greyAct = null;
        PlaybackState st = m == null ? null : m.getPlaybackState();
        if (st != null && st.getCustomActions() != null && !st.getCustomActions().isEmpty()) greyAct = st.getCustomActions().get(0);
        grey.rAction.setVisibility(greyAct == null ? View.INVISIBLE : View.VISIBLE);
        if (greyAct != null) grey.rAction.label(String.valueOf(greyAct.getName()));
        grey.rOpen.setVisibility(m == null ? View.INVISIBLE : View.VISIBLE);
        grey.rOpen.boxOn = m != null && st != null && st.getState() == PlaybackState.STATE_PLAYING;
        CharSequence hs = hint.text.getText();
        grey.status = hs == null ? "" : hs.toString().replace("     (Back returns home)", "");
        String sig = grey.title + '|' + grey.status + '|' + System.identityHashCode(grey.art) + '|' + grey.play.glyph;
        if (!sig.equals(greySig)) { greySig = sig; grey.invalidate(); }   // TIME row redraws itself
    }

    private static String stateName(int s) {
        switch (s) {
            case PlaybackState.STATE_PLAYING: return "Playing";
            case PlaybackState.STATE_PAUSED: return "Paused";
            case PlaybackState.STATE_BUFFERING: case PlaybackState.STATE_CONNECTING: return "Buffering";
            case PlaybackState.STATE_STOPPED: return "Stopped";
            case PlaybackState.STATE_ERROR: return "Error";
            default: return "Ready";
        }
    }

    private static String str(MediaMetadata md, String... keys) {
        if (md == null) return null;
        for (String k : keys) {
            CharSequence v = md.getText(k);
            if (v != null && v.toString().trim().length() > 0) return v.toString().trim();
        }
        return null;
    }

    private Bitmap appIcon(String pkg) {
        Apps.Entry e = Apps.find(new ComponentName(pkg, ""));
        if (e != null && e.icon != null) return e.icon;
        try { return Apps.toBitmap(getPackageManager().getApplicationIcon(pkg), 128); } catch (Exception x) { return null; }
    }

    /** Extra buttons the app offers (VR Radio's heart, Spotify's like/shuffle, ...), up to three. */
    private String customKey;
    private void setCustom(final MediaController m, PlaybackState st) {
        StringBuilder key = new StringBuilder();
        List<PlaybackState.CustomAction> list = st == null ? null : st.getCustomActions();
        if (list != null) for (PlaybackState.CustomAction a : list) key.append(a.getAction()).append(a.getIcon()).append(';');
        String k = (m == null ? "" : m.getPackageName()) + key;
        if (k.equals(customKey)) return;
        customKey = k;
        for (NButton b : custom) root.removeView(b);
        custom.clear();
        if (m == null || list == null) { root.requestLayout(); return; }
        Resources res = null;
        try { res = getPackageManager().getResourcesForApplication(m.getPackageName()); } catch (Exception ignored) { }
        for (final PlaybackState.CustomAction a : list) {
            if (custom.size() >= 3) break;
            final NButton b = new NButton(this);
            Bitmap ic = null;
            if (res != null && a.getIcon() != 0) {
                try { ic = tint(res.getDrawable(a.getIcon(), null)); } catch (Exception ignored) { }
            }
            if (ic != null) { b.icon = ic; b.centerIcon = true; b.iconFrac = 0.55f; }
            else { b.label(String.valueOf(a.getName())); b.textFrac = 0.3f; }
            b.setOnClickListener(click(new Runnable() { public void run() {
                m.getTransportControls().sendCustomAction(a.getAction(), a.getExtras());
                hint.setText(String.valueOf(a.getName()));
            }}));
            b.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean f) { if (f) hint.setText(String.valueOf(a.getName())); } });
            custom.add(b);
            root.addView(b);
        }
        root.requestLayout();
    }

    /** App icons for actions are usually white glyphs; recolour to the Nissan amber. */
    private Bitmap tint(Drawable d) {
        int sz = (int) (96 * Style.u(this));
        Bitmap b = Apps.toBitmap(d.mutate(), Math.max(48, sz));
        Bitmap out = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new PorterDuffColorFilter(Style.buttonGlyph(this), PorterDuff.Mode.SRC_IN));
        c.drawBitmap(b, 0, 0, p);
        return out;
    }

    private void loadArt(MediaMetadata md, Bitmap appIcon) {
        Bitmap bmp = null;
        if (md != null) {
            for (String k : new String[]{MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON}) {
                bmp = md.getBitmap(k);
                if (bmp != null) break;
            }
        }
        if (bmp != null) { artKey = "bmp"; art.bmp = bmp; art.isIcon = false; art.invalidate(); return; }
        String uri = str(md, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
        if (uri != null) {
            if (uri.equals(artKey)) return;
            artKey = uri;
            fetch(uri);
        } else artKey = null;
        art.bmp = appIcon != null ? appIcon : Style.pixel3d(this, R.drawable.ic3_radio);
        art.isIcon = true; art.invalidate();
    }

    private void fetch(final String uri) {
        final Context ctx = getApplicationContext();
        new Thread(new Runnable() { public void run() {
            Bitmap b = null;
            InputStream in = null;
            try {
                if (uri.startsWith("http")) {
                    HttpURLConnection c = (HttpURLConnection) new URL(uri).openConnection();
                    c.setConnectTimeout(6000); c.setReadTimeout(8000);
                    in = c.getInputStream();
                } else in = ctx.getContentResolver().openInputStream(Uri.parse(uri));
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384]; int n, total = 0;
                while ((n = in.read(buf)) > 0 && (total += n) < 8_000_000) bo.write(buf, 0, n);   // cap at 8 MB
                byte[] data = bo.toByteArray();
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, o);
                int target = 480, sample = 1;                       // the artwork box is ~350 px
                while (o.outWidth / (sample * 2) >= target && o.outHeight / (sample * 2) >= target) sample *= 2;
                o = new BitmapFactory.Options();
                o.inSampleSize = sample;   // keep ARGB: station logos often have transparency
                b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            } catch (Throwable ignored) {
            } finally { try { if (in != null) in.close(); } catch (Exception ignored) { } }
            final Bitmap fb = b;
            h.post(new Runnable() { public void run() {
                if (fb != null && uri.equals(artKey)) { art.bmp = fb; art.isIcon = false; art.invalidate(); syncGrey(); }
            }});
        }}).start();
    }
}
