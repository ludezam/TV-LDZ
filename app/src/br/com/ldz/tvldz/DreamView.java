package br.com.ldz.tvldz;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Rect;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.View;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The screensaver, in the same style as the home screen:
 *  - the recommendations' photos in full screen, one every 30 s, with a slow zoom and pan (the "Ken Burns" effect of
 *    the Apple TV photos) and a crossfade between them; each photo is loaded 10% larger than the screen, so the zoom
 *    never upscales it;
 *  - lower left: a compact date/weather block and the Liquid Glass clock (the photo shows through the digits, bent at
 *    the edges; Shaders.GLASS_TEXT);
 *  - bottom left, the photo's caption: the time-of-day label ("TONIGHT"), the title, and genre · runtime · service.
 * Dark scrims only where there is text, stronger where the photo is bright. Any key exits (as on Apple TV); with Watch
 * from the screensaver on (Prefs.saverWatch), OK first opens the title in its app, and the caption says so.
 * With your own photos on (Photos), those instead, without a caption.
 * Without local photos: the big clock over the night aurora.
 */
final class DreamView extends View implements Choreographer.FrameCallback, HomeData.Listener, Recs.Listener {
    private static final long SHOW_MS = 30_000, FADE_MS = 3_000, FIRST_MS = 1_600;
    private static final float ZOOM = 0.1f;
    /** Photos 10% larger than the screen (the zoom goes up to 1.1 without upscaling). */
    private static final int PW = 2112, PH = 1188;
    private static final float MARGIN = 80, RIGHT = 1840, TITLE_W = 900, META_BASE = 1008;
    // Screensaver clock/date/weather: compact lower-left block (about half the previous scale).
    private static final float SAVER_LEFT = 80, SAVER_DATE_BASE = 790, SAVER_CLOCK_TOP = 820,
            SAVER_CLOCK_SIZE = 100, SAVER_WEATHER_BASE = 970;
    private static final float QUOTES_GAP = 52;
    private static final double DRIFT_PERIOD_S = 600;
    // The high and low and the stale prices line, made again only when they change (drawn on every frame).
    private String range = "", staleLine = "", staleFor = "";
    private HomeData.Weather rangeWeather;
    private int rangeGeneration = -1, rangePrefs = -1, staleGeneration = -1;

    /** One photo on screen: the image, its motion (zooming in or out, toward a corner) and its caption. */
    private static final class Slide {
        final Recs.Pick pick;
        final Bitmap image, frost;
        final BitmapShader shader;    // the frosted version, for the clock's glass
        final float lightCaption, lightClock;
        final boolean zoomIn;
        final float panX, panY;
        final Recording caption = Recording.create("caption");
        long startedAt;

        Slide(Recs.Pick pick, Bitmap image, Bitmap frost, float lightCaption, float lightClock, int n) {
            this.pick = pick;
            this.image = image;
            this.frost = frost;
            shader = new BitmapShader(frost, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Frost.filter(shader, BitmapShader.FILTER_MODE_LINEAR);
            this.lightCaption = lightCaption;
            this.lightClock = lightClock;
            zoomIn = n % 2 == 0;
            // Toward one of the corners, alternating, without repeating the previous one.
            panX = (n / 2) % 2 == 0 ? 0.8f : -0.8f;
            panY = n % 3 == 0 ? -0.6f : 0.6f;
        }
    }

    /** The glass clock's digits, rendered once a minute in the background. */
    private static final class Glass {
        final String text;
        final Bitmap slope, cover, shadow;
        final int x, y;
        final float inkTop, inkHeight;

        Glass(String text, Bitmap slope, Bitmap cover, Bitmap shadow, int x, int y, float inkTop, float inkHeight) {
            this.text = text;
            this.slope = slope;
            this.cover = cover;
            this.shadow = shadow;
            this.x = x;
            this.y = y;
            this.inkTop = inkTop;
            this.inkHeight = inkHeight;
        }
    }

    private final Scene scene = new Scene(false);
    private final HomeData data;
    private final Recs recs;
    private final NowPlaying.Watch playing;
    private final TextPaint fit = new TextPaint();
    private String playingCorner, playingBottom;
    private float playingCornerWidth, playingBottomWidth, cornerCap, bottomCap, cornerBase;
    // The bars before what's playing move on every frame (drawn over the recorded text, which stays still).
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Recording content = Recording.create("clock");     // without photos: the clock over the aurora
    private final Recording chrome = Recording.create("corner");     // date, weather, prices and the clock's shadow
    private final float timeOffset = (float) (Math.random() * 300);
    private final Matrix matrix = new Matrix();
    private final float[] placeA = new float[3], placeB = new float[3];
    private final Paint photoPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint black = new Paint();
    private final Paint shadowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint glassPaint = new Paint();
    private final Set<String> failed = new HashSet<>();     // Recs.key: a movie and a series can have the same ID
    private RuntimeShader glassShader;
    private boolean running, dirty = true, chromeDirty = true;
    private boolean fallback;       // the aurora with the clock (no photos)
    private boolean decoding;
    private Bitmap saverBackground;
    private String saverBackgroundKey = "", saverBackgroundRequested = "";
    private int generation, slides;
    private Slide current, incoming, prepared;
    private Glass glass;
    private String glassFor = "";
    private long startedAt, firstAt, lastFrame, lastSky;
    private int w, h;
    private float k = 1;
    private long minute = -1;
    private String clock = "", date = "";
    private Paint datePaint, clockPaint, weatherPaint, weatherDim, quotePaint, stalePaint;
    private Paint cornerDate, cornerQuote, cornerStale, cornerClock, labelPaint, metaPaint, hintPaint;
    private TextPaint titlePaint;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            playing.start();   // the listener allowed after the screensaver started (a no-op once watching)
            data.refreshIfStale();
            recs.refreshIfStale();
            recs.prefetchAll();
            dirty = true;
            chromeDirty = true;
            prepareNext();
            handler.postDelayed(this, 60_000);
        }
    };

    DreamView(Context c) {
        super(c);
        data = HomeData.get(c);
        recs = Recs.get(c);
        playing = new NowPlaying.Watch(c, () -> {
            fitPlaying();
            onData();
        });
        Shaders.dream(scene.palette);
        scene.setMotion(0.4f, 0.32f);
        scene.applyPalette();
        content.setUseCompositingLayer(true, null);
        try {
            glassShader = new RuntimeShader(Shaders.GLASS_TEXT);
            glassPaint.setShader(glassShader);
        } catch (RuntimeException | LinkageError e) {   // Android 8 to 12: no AGSL
            AppLog.w("glass clock unavailable: " + e.getMessage());
            glassShader = null;
        }
        black.setColor(0xFF000000);
        shadowPaint.setColor(0xFF000000);
    }

    void start() {
        if (running) return;
        running = true;
        if (worker.isShutdown()) worker = Executors.newSingleThreadExecutor();
        startedAt = clock();
        lastFrame = 0;
        failed.clear();
        fallback = photos().isEmpty();
        saverBackground = null;
        saverBackgroundKey = saverBackgroundRequested = "";
        data.addListener(this);
        recs.addListener(this);
        data.refreshIfStale();
        recs.refreshIfStale();
        recs.prefetchAll();
        Photos.importInbox(getContext(), () -> { if (running) prepareNext(); });
        prepareNext();
        handler.postDelayed(tick, 60_000);
        playing.start();
        Choreographer.getInstance().postFrameCallback(this);
        invalidate();
    }

    void stop() {
        if (!running) return;
        running = false;
        generation++;
        decoding = false;
        Choreographer.getInstance().removeFrameCallback(this);
        handler.removeCallbacks(tick);
        playing.stop();
        data.removeListener(this);
        recs.removeListener(this);
        // The photos stay in GPU memory until the garbage collector runs: release them now (after the last frame).
        final java.util.Set<Bitmap> gone = new java.util.HashSet<>();
        for (Slide s : new Slide[] {current, incoming, prepared}) {
            if (s == null) continue;
            gone.add(s.image);
            gone.add(s.frost);
        }
        if (!gone.isEmpty()) handler.postDelayed(() -> { for (Bitmap b : gone) b.recycle(); }, 1000);
        current = incoming = prepared = null;
        if (saverBackground != null && !saverBackground.isRecycled()) saverBackground.recycle();
        saverBackground = null;
        saverBackgroundKey = saverBackgroundRequested = "";
        glass = null;
        slides = 0;
        glassFor = "";
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        worker.shutdownNow();
    }

    @Override public void onData() {
        dirty = true;
        chromeDirty = true;
        invalidate();
    }

    @Override public void onRecs() {
        if (running) prepareNext();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        w = width;
        h = height;
        k = w / 1920f;
        scene.setSize(w, h);
        content.setPosition(0, 0, w, h);
        chrome.setPosition(0, 0, w, h);
        // Without photos (the clock over the aurora).
        datePaint = Ui.text(Ui.semibold, 18 * k, 0xE6FFFFFF);
        datePaint.setTextAlign(Paint.Align.LEFT);
        clockPaint = Ui.numbers(Ui.thin, 140 * k, 0xF2FFFFFF);
        clockPaint.setTextAlign(Paint.Align.LEFT);
        clockPaint.setLetterSpacing(-0.01f);
        weatherPaint = Ui.numbers(Ui.medium, 15 * k, 0xE6FFFFFF);
        weatherDim = Ui.numbers(Ui.regular, 14 * k, 0xBFFFFFFF);
        quotePaint = Ui.numbers(Ui.medium, 24 * k, 0x99FFFFFF);
        stalePaint = Ui.text(Ui.regular, 20 * k, 0x59FFFFFF);
        stalePaint.setTextAlign(Paint.Align.CENTER);
        // With photos: the corner (date, clock, prices) and the caption.
        cornerDate = Ui.numbers(Ui.semibold, 15 * k, 0xF2FFFFFF);
        cornerQuote = Ui.numbers(Ui.regular, 23 * k, 0xC7FFFFFF);
        cornerStale = Ui.text(Ui.medium, 21 * k, 0x99FFFFFF);
        cornerClock = Ui.numbers(Ui.displaySemibold, SAVER_CLOCK_SIZE * k, 0xF2FFFFFF);
        labelPaint = Ui.text(Ui.medium, 25 * k, 0xB8FFFFFF);
        labelPaint.setLetterSpacing(0.1f);
        titlePaint = new TextPaint(Ui.text(Ui.displayMedium, 76 * k, 0xFFFFFFFF));
        titlePaint.setLetterSpacing(0.005f);
        metaPaint = Ui.text(Ui.medium, 29 * k, 0xC7FFFFFF);
        hintPaint = Ui.text(Ui.regular, 24 * k, 0x99FFFFFF);
        metaPaint.setLetterSpacing(0.014f);
        Symbols.warmWeather(getContext(), 30 * k);   // the corner's
        Symbols.warmWeather(getContext(), 32 * k);   // under the clock
        for (Paint p : new Paint[] {datePaint, clockPaint, weatherPaint, weatherDim, quotePaint, stalePaint,
                cornerDate, cornerQuote, cornerStale, cornerClock, labelPaint, titlePaint, metaPaint, hintPaint, barPaint}) {
            p.setShadowLayer(28 * k, 0, 3 * k, 0xE0000000);
        }
        // Android 9 does not reliably replay text shadow layers from a Picture. The compact saver labels
        // get an explicit, blurred glyph mask instead, which is rendered consistently on API 28 and later.
        for (Paint p : new Paint[] {datePaint, clockPaint, weatherPaint, weatherDim, cornerDate, cornerClock}) {
            p.clearShadowLayer();
        }
        fitPlaying();
        glassFor = "";
        dirty = true;
        chromeDirty = true;
        for (Slide s : new Slide[] {current, incoming, prepared}) if (s != null) recordCaption(s);
    }

    // MARK: - Photos

    /** Photos selected for the saver, otherwise the built-in showcase where that mode is available. */
    private List<Recs.Pick> photos() {
        if (Config.CUSTOM_SKIN)
            return "photos".equals(Prefs.saverBackground()) ? Photos.picks(getContext()) : java.util.Collections.emptyList();
        return Photos.on(getContext()) ? Photos.picks(getContext()) : recs.showcase();
    }

    /** Loads the next photo in the background (one at a time); once ready, it comes in at the right moment. */
    private void prepareNext() {
        if (!running || decoding || prepared != null) return;
        List<Recs.Pick> list = photos();
        if (list.isEmpty()) return;
        Slide last = incoming != null ? incoming : current;
        int start = 0;
        if (last != null) {
            for (int i = 0; i < list.size(); i++) {
                if (Recs.key(list.get(i)).equals(Recs.key(last.pick))) {
                    start = i + 1;
                    break;
                }
            }
        }
        Recs.Pick pick = null;
        for (int i = 0; i < list.size() && pick == null; i++) {
            Recs.Pick p = list.get((start + i) % list.size());
            if (!failed.contains(Recs.key(p))) pick = p;
        }
        if (pick == null) {
            if (current == null) fallback = true;
            return;
        }
        if (last != null && Recs.key(pick).equals(Recs.key(last.pick))) {
            // Only one photo: the same one again, with a different motion.
            prepared = newSlide(pick, last.image, last.frost, last.lightCaption, last.lightClock);
            return;
        }
        File file = pick.photo != null ? (pick.photo.exists() ? pick.photo : null) : recs.readyImage(pick);
        if (file == null) {
            failed.add(Recs.key(pick));   // the image is gone from disk: try the next one
            prepareNext();
            return;
        }
        decoding = true;
        final int gen = generation;
        final Recs.Pick chosen = pick;
        worker.execute(() -> {
            Bitmap[] images = null;
            float[] light = new float[2];
            try {
                images = Backdrop.photo(file, PW, PH, light);
                images[0] = Backdrop.gpu(withScrims(images[0], chosen.photo == null, light[0], light[1]));
            } catch (Exception | OutOfMemoryError e) {
                AppLog.w("screensaver: photo for “" + (chosen.photo != null ? chosen.photo.getName() : chosen.title) + "”: " + e.getMessage());
            }
            final Bitmap[] ready = images;
            handler.post(() -> {
                if (gen != generation) {
                    // The screensaver closed while the photo was loading: free the memory right away.
                    if (ready != null) for (Bitmap b : ready) b.recycle();
                    return;
                }
                decoding = false;
                if (ready == null) {
                    failed.add(Recs.key(chosen));
                    prepareNext();
                    return;
                }
                prepared = newSlide(chosen, ready[0], ready[1], light[0], light[1]);
                invalidate();
            });
        });
    }

    private Slide newSlide(Recs.Pick pick, Bitmap image, Bitmap frost, float lightCaption, float lightClock) {
        Slide s = new Slide(pick, image, frost, lightCaption, lightClock, slides++);
        if (w > 0) recordCaption(s);
        return s;
    }

    /** The prepared photo goes on screen when its turn comes (the first one right away; the others every 30 s). */
    private void advance(long up) {
        if (current == null) {
            if (prepared == null) return;
            current = prepared;
            prepared = null;
            current.startedAt = up;
            firstAt = up;
            bindPhotos();
            prepareNext();
            return;
        }
        if (incoming == null && prepared != null && up >= current.startedAt + SHOW_MS) {
            incoming = prepared;
            prepared = null;
            incoming.startedAt = up;
            bindPhotos();
            return;
        }
        if (incoming != null && up >= incoming.startedAt + FADE_MS) {
            Slide old = current;
            current = incoming;
            incoming = null;
            bindPhotos();
            if (old.image != current.image) {
                // Once the last frame that uses them has been drawn.
                Bitmap gone = old.image, goneFrost = old.frost;
                handler.postDelayed(() -> {
                    gone.recycle();
                    goneFrost.recycle();
                }, 1000);
            }
            prepareNext();
        }
    }

    /** The photos the clock's glass shows (the current one and, during a crossfade, the incoming one). */
    private void bindPhotos() {
        if (glassShader == null || current == null) return;
        glassShader.setInputShader("imageA", current.shader);
        glassShader.setInputShader("imageB", incoming != null ? incoming.shader : current.shader);
    }

    /** Photo position and scale now: zoom from 1 to 1.1 (or back) and a pan toward a corner, never showing an edge. */
    private void place(Slide s, long up, float[] out) {
        float u = Ui.clamp((up - s.startedAt) / (float) (SHOW_MS + FADE_MS));
        float f = s.zoomIn ? u : 1 - u;
        float z = 1 + ZOOM * f;
        float rx = w * (z - 1) / 2, ry = h * (z - 1) / 2;
        out[0] = rx * (s.panX * f - 1);
        out[1] = ry * (s.panY * f - 1);
        out[2] = (float) w / s.image.getWidth() * z;
    }

    private void drawPhoto(Canvas c, Slide s, float[] place, float alpha) {
        if (alpha <= 0.004f) return;
        matrix.setScale(place[2], place[2]);
        matrix.postTranslate(place[0], place[1]);
        photoPaint.setAlpha(Math.round(255 * Math.min(1, alpha)));
        c.drawBitmap(s.image, matrix, photoPaint);
    }

    // MARK: - Frames: 20 per second, locked to every 3rd display frame (60 Hz)
    // Motion is slow (under half a pixel per frame). Measured on the TV: ~4 ms of GPU per frame of ours, but drawing
    // every frame, it only reaches ~50 fps (the system also composites the UI on the GPU); at 20 there's room to spare.

    @Override public void doFrame(long frameTimeNanos) {
        if (!running) return;
        if (frameTimeNanos - lastFrame >= 45_000_000L) {
            lastFrame = frameTimeNanos;
            invalidate();
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    /** The clock that drives the animations. */
    private long clock() {
        long up = SystemClock.uptimeMillis();
        return up;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (w == 0) return;
        long up = clock();
        long now = System.currentTimeMillis();
        if (now / 60_000 != minute) {
            minute = now / 60_000;
            clock = Ui.clock(now);
            date = Ui.date(now);
            dirty = true;
            chromeDirty = true;
        }
        if (running) advance(up);
        if (!glassFor.equals(clock)) buildGlass(clock);

        float first = current == null ? 0 : fadeIn(up - firstAt, FIRST_MS);
        if (current == null || first < 1) {
            if (fallback) drawFallback(canvas, up, current == null ? 1 : 1 - first);
            else canvas.drawRect(0, 0, w, h, black);
        }
        if (current == null) return;
        if (fallback && first >= 1) fallback = false;

        place(current, up, placeA);
        float e = incoming == null ? 0 : fadeIn(up - incoming.startedAt, FADE_MS);
        drawPhoto(canvas, current, placeA, first);
        if (incoming != null) {
            place(incoming, up, placeB);
            drawPhoto(canvas, incoming, placeB, e);
        }

        if (chromeDirty) recordChrome();
        chrome.setAlpha(first);
        chrome.draw(canvas);
        if (playingCorner != null) {
            float x = RIGHT * k - playingCornerWidth - cornerCap * 0.6f - NowPlaying.barsWidth(cornerCap);
            drawBars(canvas, x, cornerBase, cornerCap, cornerQuote.getColor(), first);
        }
        drawGlass(canvas, first, e);
        drawCaptions(canvas, up);
    }

    /** What an app is playing, cut to fit the corner and the bottom line: once per title, not while recording. */
    private void fitPlaying() {
        String now = playing.text;
        if (now == null || quotePaint == null) {
            playingCorner = playingBottom = null;
            return;
        }
        fit.set(cornerQuote);
        playingCorner = TextUtils.ellipsize(now, fit, 860 * k, TextUtils.TruncateAt.END).toString();
        playingCornerWidth = cornerQuote.measureText(playingCorner);
        fit.set(quotePaint);
        playingBottom = TextUtils.ellipsize(now, fit, w - 2 * MARGIN * k - 60 * k, TextUtils.TruncateAt.END).toString();
        playingBottomWidth = quotePaint.measureText(playingBottom);
        cornerCap = Ui.cap(cornerQuote);
        bottomCap = Ui.cap(quotePaint);
        cornerBase = (SAVER_CLOCK_TOP + Ui.cap(cornerClock) / k + QUOTES_GAP) * k;
    }

    private void drawBars(Canvas c, float x, float base, float cap, int color, float alpha) {
        barPaint.setColor(Ui.alpha(color, alpha));
        NowPlaying.drawBars(c, x, base, cap, barPaint, true, barRect);
    }

    private static float fadeIn(long elapsed, long duration) {
        float t = Ui.clamp(elapsed / (float) duration);
        return t * t * (3 - 2 * t);
    }

    /**
     * Black scrims where there is text, stronger where the photo is bright, painted once onto the photo itself (in the
     * background): each frame draws only the photo (the TV's GPU feels every full-screen layer). With the slow zoom,
     * they move a little along with the photo, which makes no difference to the text.
     */
    private static Bitmap withScrims(Bitmap photo, boolean withCaption, float lightCaption, float lightClock) {
        int w = photo.getWidth(), h = photo.getHeight();
        Canvas c = new Canvas(photo);
        Paint p = new Paint(Paint.DITHER_FLAG);
        float caption = withCaption ? scrimStrength(lightCaption, 0.5f) : 0, corner = scrimStrength(lightClock, 0.42f);
        p.setShader(new LinearGradient(0, h, 0, h * 0.42f,
                new int[] {black(0.55f * caption), black(0.33f * caption), black(0.11f * caption), 0},
                new float[] {0, 0.35f, 0.7f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.42f, w, h, p);
        RadialGradient around = new RadialGradient(0, h, w * 0.7f,
                new int[] {black(caption), black(0.55f * caption), black(0.15f * caption), 0},
                new float[] {0, 0.4f, 0.72f, 1}, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(1, 0.62f, 0, h);
        around.setLocalMatrix(m);
        p.setShader(around);
        c.drawRect(0, h - w * 0.7f * 0.62f, w * 0.7f, h, p);
        p.setShader(new LinearGradient(0, 0, 0, h * 0.3f, new int[] {black(0.3f), black(0.075f), 0},
                new float[] {0, 0.45f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.3f, p);
        float cx = w * 0.86f, cy = h * 0.15f;
        RadialGradient clockSide = new RadialGradient(cx, cy, w * 0.36f,
                new int[] {black(corner), black(0.6f * corner), black(0.15f * corner), 0},
                new float[] {0, 0.42f, 0.75f, 1}, Shader.TileMode.CLAMP);
        Matrix mc = new Matrix();
        mc.setScale(1, 0.72f, cx, cy);
        clockSide.setLocalMatrix(mc);
        p.setShader(clockSide);
        c.drawRect(w * 0.5f, 0, w, cy + w * 0.36f * 0.72f, p);
        return photo;
    }

    private static int black(float a) {
        return Math.round(Math.max(0, Math.min(1, a)) * 255) << 24;
    }

    private static float scrimStrength(float light, float base) {
        return Math.max(base - 0.1f, Math.min(0.78f, base + (light - 0.3f) * 0.9f));
    }

    // MARK: - Corner: date and weather, glass clock, prices

    private void recordChrome() {
        Canvas c = chrome.beginRecording(w, h);
        try {
            float left = SAVER_LEFT * k;
            float right = RIGHT * k;
            float x = left;
            HomeData.Weather wx = data.weather;
            if (!Double.isNaN(wx.temp) && Prefs.weather()) {
                String temp = HomeData.degrees(wx.temp), condition = HomeData.condition(wx.code, wx.isDay);
                String range = HomeData.highLow(wx, "  ");
                String symbol = Symbols.weather(wx.code, wx.isDay);
                float size = 15 * k, sw = Symbols.width(getContext(), symbol, size);
                float weatherWidth = sw + 10 * k + cornerDate.measureText(temp + "  " + condition + range);
                float weatherScale = fitLineScale(cornerClock.measureText(clock), weatherWidth);
                c.save();
                c.scale(weatherScale, weatherScale, left, SAVER_WEATHER_BASE * k);
                Symbols.draw(getContext(), c, symbol, x + sw / 2, SAVER_WEATHER_BASE * k - Ui.halfCap(cornerDate), size, 0xF2FFFFFF);
                x += sw + 10 * k;
                drawSoftText(c, temp, x, SAVER_WEATHER_BASE * k, cornerDate);
                x += cornerDate.measureText(temp + "  ");
                drawSoftText(c, condition + range, x, SAVER_WEATHER_BASE * k, cornerDate);
                c.restore();
            }
            float dateWidth = cornerDate.measureText(date);
            float dateScale = fitLineScale(cornerClock.measureText(clock), dateWidth);
            c.save();
            c.scale(dateScale, dateScale, left, SAVER_DATE_BASE * k);
            drawSoftText(c, date, left, SAVER_DATE_BASE * k, cornerDate);
            c.restore();

            Glass g = glass;
            if (g != null && glassShader != null) {
                // The shadow under the glass: sets the digits apart from a bright photo.
                shadowPaint.setAlpha(255);
                c.drawBitmap(g.shadow, g.x, g.y + 2 * k, shadowPaint);
            } else {
                Rect ink = new Rect();
                cornerClock.getTextBounds(clock, 0, clock.length(), ink);
                drawSoftText(c, clock, left - ink.left, SAVER_CLOCK_TOP * k - ink.top, cornerClock);
            }

            // Compact prices under the clock, right-aligned.
            float base = (SAVER_CLOCK_TOP + Ui.cap(cornerClock) / k + QUOTES_GAP) * k;
            float cap = Ui.cap(cornerQuote), gap = 7 * k, spacing = 26 * k;
            int[] coins = HomeData.active();
            int n = playingCorner != null ? 0 : HomeData.coinCount();   // what an app is playing takes their place
            if (playingCorner != null) c.drawText(playingCorner, right - playingCornerWidth, base, cornerQuote);
            String[] values = new String[n];
            float[] glyphs = new float[n];
            float total = spacing * (n - 1);
            for (int i = 0; i < n; i++) {
                values[i] = HomeData.compact(data.prices[coins[i]]);
                glyphs[i] = Glyphs.width(getContext(), HomeData.COINS[coins[i]], cap);
                total += glyphs[i] + gap + cornerQuote.measureText(values[i]);
            }
            float qx = right - total;
            for (int i = 0; i < n; i++) {
                Glyphs.coin(getContext(), c, HomeData.COINS[coins[i]], qx + glyphs[i] / 2, base - cap / 2, cap, 0xA6FFFFFF);
                qx += glyphs[i] + gap;
                c.drawText(values[i], qx, base, cornerQuote);
                qx += cornerQuote.measureText(values[i]) + spacing;
            }
            String stale = HomeData.staleness(data.pricesAt, 5 * 60_000L);
            if (!stale.isEmpty() && n > 0) c.drawText(stale, right - total - 24 * k - cornerStale.measureText(stale), base, cornerStale);
        } finally {
            chrome.endRecording();
        }
        chromeDirty = false;
    }

    private void drawGlass(Canvas c, float alpha, float e) {
        Glass g = glass;
        if (g == null || glassShader == null || alpha <= 0.004f) return;
        // The glass samples the frosted version (1/6 of the photo): same position, with the scale 6 times larger.
        float f = Backdrop.PHOTO_FROST;
        glassShader.setFloatUniform("placeA", placeA[0], placeA[1], placeA[2] * f);
        if (incoming != null) glassShader.setFloatUniform("placeB", placeB[0], placeB[1], placeB[2] * f);
        else glassShader.setFloatUniform("placeB", placeA[0], placeA[1], placeA[2] * f);
        glassShader.setFloatUniform("mixB", incoming == null ? 0 : e);
        glassShader.setFloatUniform("origin", g.x, g.y);
        glassShader.setFloatUniform("ink", g.inkTop, g.inkHeight);
        glassShader.setFloatUniform("refraction", 14 * k);
        glassShader.setFloatUniform("specular", 1);
        glassShader.setFloatUniform("alpha", alpha);
        c.drawRect(g.x, g.y, g.x + g.cover.getWidth(), g.y + g.cover.getHeight(), glassPaint);
    }

    /** Builds the glass clock's digits in the background (once a minute) and swaps them in when they're ready. */
    private void buildGlass(String text) {
        glassFor = text;
        if (glassShader == null || text.isEmpty()) {
            chromeDirty = true;
            return;
        }
        final Paint paint = new Paint(cornerClock);
        paint.clearShadowLayer();
        paint.setColor(0xFFFFFFFF);
        Rect ink = new Rect();
        paint.getTextBounds(text, 0, text.length(), ink);
        final float right = SAVER_LEFT * k + ink.width(), top = SAVER_CLOCK_TOP * k, scale = k;
        final int gen = generation;
        worker.execute(() -> {
            Glass g = makeGlass(text, paint, right, top, scale);
            handler.post(() -> {
                if (gen != generation || !text.equals(glassFor)) return;
                glass = g;
                glassShader.setInputShader("slope", nearest(g.slope));
                glassShader.setInputShader("cover", nearest(g.cover));
                chromeDirty = true;
                invalidate();
            });
        });
    }

    private static BitmapShader nearest(Bitmap b) {
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Frost.filter(s, BitmapShader.FILTER_MODE_NEAREST);
        return s;
    }

    /** Draws a soft, glyph-shaped shadow into a transparent bitmap, then paints clean text above it.
     * This avoids both Android 9 Picture shadow limitations and the hard duplicate-letter look. */
    private void drawSoftText(Canvas target, String text, float x, float baseline, Paint foreground) {
        if (text == null || text.isEmpty()) return;
        Rect ink = new Rect();
        foreground.getTextBounds(text, 0, text.length(), ink);
        if (ink.isEmpty()) {
            target.drawText(text, x, baseline, foreground);
            return;
        }

        int radius = Math.max(2, Math.round(6 * k));
        int pad = radius * 3 + Math.max(2, Math.round(2 * k));
        int bw = Math.max(1, ink.width() + pad * 2), bh = Math.max(1, ink.height() + pad * 2);
        Bitmap glyph = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Paint maskPaint = new Paint(foreground);
        maskPaint.clearShadowLayer();
        maskPaint.setColor(0xFFFFFFFF);
        maskPaint.setAlpha(255);
        new Canvas(glyph).drawText(text, pad - ink.left, pad - ink.top, maskPaint);

        int[] pixels = new int[bw * bh], coverage = new int[bw * bh];
        glyph.getPixels(pixels, 0, bw, 0, 0, bw, bh);
        for (int i = 0; i < pixels.length; i++) coverage[i] = pixels[i] >>> 24;
        int[] softened = blur(coverage, bw, bh, radius, 3);
        int[] shadowPixels = new int[softened.length];
        for (int i = 0; i < softened.length; i++) {
            int a = (softened[i] * 208 + 127) / 255;
            shadowPixels[i] = a << 24;
        }
        Bitmap shadow = Bitmap.createBitmap(shadowPixels, bw, bh, Bitmap.Config.ARGB_8888);
        float left = x + ink.left - pad;
        float top = baseline + ink.top - pad + 1.5f * k;
        shadowPaint.setAlpha(255);
        target.drawBitmap(shadow, left, top, shadowPaint);
        target.drawText(text, x, baseline, foreground);
        glyph.recycle();
        shadow.recycle();
    }

    /**
     * The sharp rendering of the digits, the surface height (the blurred rendering: 0.5 at the edge, 1 in the middle of
     * the strokes), its slope (for the lens and the highlight) and the shadow.
     */
    private static Glass makeGlass(String text, Paint paint, float right, float top, float k) {
        Rect ink = new Rect();
        paint.getTextBounds(text, 0, text.length(), ink);
        int pad = Math.round(40 * k);
        int w = ink.width() + 2 * pad, h = ink.height() + 2 * pad;
        Bitmap cover = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(cover).drawText(text, pad - ink.left, pad - ink.top, paint);
        int[] px = new int[w * h];
        cover.getPixels(px, 0, w, 0, 0, w, h);
        int[] alpha = new int[px.length], coverage = new int[px.length];
        for (int i = 0; i < px.length; i++) {
            coverage[i] = px[i] >>> 24;
            alpha[i] = coverage[i] * 16;
        }
        int[] height = blur(alpha, w, h, Math.max(2, Math.round(6 * k)), 3);
        int[] soft = blur(coverage, w, h, Math.max(2, Math.round(5 * k)), 3);
        float max = 1;
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                int i = y * w + x;
                float gx = height[i + 1] - height[i - 1], gy = height[i + w] - height[i - w];
                max = Math.max(max, (float) Math.sqrt(gx * gx + gy * gy));
            }
        }
        int[] slope = new int[px.length], shadow = new int[px.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                float gx = x > 0 && x < w - 1 ? height[i + 1] - height[i - 1] : 0;
                float gy = y > 0 && y < h - 1 ? height[i + w] - height[i - w] : 0;
                int r = 128 + Math.round(127 * gx / max), g = 128 + Math.round(127 * gy / max);
                int b = Math.min(255, height[i] / 16);
                slope[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
                shadow[i] = ((soft[i] * 208 + 127) / 255) << 24;
            }
        }
        int x = Math.round(right - ink.width()) - pad, y = Math.round(top) - pad;
        return new Glass(text, Bitmap.createBitmap(slope, w, h, Bitmap.Config.ARGB_8888), cover,
                Bitmap.createBitmap(shadow, w, h, Bitmap.Config.ARGB_8888), x, y, pad, Math.max(1, ink.height()));
    }

    /** Box blur (passes of radius r in both directions); anything outside the image counts as empty. */
    private static int[] blur(int[] src, int w, int h, int r, int passes) {
        int[] a = src.clone(), b = new int[src.length];
        for (int pass = 0; pass < passes; pass++) {
            box(a, b, w, h, r, true);
            box(b, a, w, h, r, false);
        }
        return a;
    }

    /** Uniform scale keeps the small line's typography proportional while matching the clock's visual width. */
    private static float fitLineScale(float targetWidth, float lineWidth) {
        if (targetWidth <= 0 || lineWidth <= 0) return 1;
        return Math.max(0.72f, Math.min(2.1f, targetWidth / lineWidth));
    }

    private static void box(int[] in, int[] out, int w, int h, int r, boolean horizontal) {
        int n = horizontal ? w : h, lines = horizontal ? h : w, step = horizontal ? 1 : w, lineStep = horizontal ? w : 1;
        int div = 2 * r + 1;
        for (int line = 0; line < lines; line++) {
            int base = line * lineStep, sum = 0;
            for (int i = 0; i <= r && i < n; i++) sum += in[base + i * step];
            for (int i = 0; i < n; i++) {
                out[base + i * step] = (sum + div / 2) / div;
                int add = i + r + 1, sub = i - r;
                if (add < n) sum += in[base + add * step];
                if (sub >= 0) sum -= in[base + sub * step];
            }
        }
    }

    // MARK: - Photo caption (bottom left)

    private void recordCaption(Slide s) {
        Canvas c = s.caption.beginRecording(w, h);
        try {
            if (s.pick.photo != null) return;   // your photos have no caption
            // With the hint, the caption moves up a line: the hint takes the meta's place, 72 px from the bottom edge.
            boolean hint = Prefs.saverWatch() && s.pick.pkg != null;
            float x = MARGIN * k, metaBase = (META_BASE - (hint ? 44 : 0)) * k, titleBase = metaBase - 58 * k;
            String title = s.pick.title == null ? "" : s.pick.title;
            StaticLayout t = StaticLayout.Builder.obtain(title, 0, title.length(), titlePaint, Math.round(TITLE_W * k))
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false).build();
            float originY = titleBase - t.getLineBaseline(t.getLineCount() - 1);
            float capTop = originY + t.getLineBaseline(0) - Ui.cap(titlePaint);
            c.drawText(Recs.periodLabel(), x, capTop - 30 * k, labelPaint);
            c.save();
            c.translate(x - Ui.leftBearing(titlePaint, title), originY);
            t.draw(c);
            c.restore();
            if (s.pick.meta != null && !s.pick.meta.isEmpty()) c.drawText(s.pick.meta, x, metaBase, metaPaint);
            if (hint) {
                c.drawText(Ui.trf("Press OK to watch on {app} · any other button to close", "app", Recs.serviceName(s.pick)),
                        x, META_BASE * k, hintPaint);
            }
        } finally {
            s.caption.endRecording();
        }
        s.caption.setPosition(0, 0, w, h);
    }

    /** The title whose caption shows, if it has an app on the TV; null for your photos and the clock. */
    private Recs.Pick watchable() {
        Slide s = incoming != null && SystemClock.uptimeMillis() - incoming.startedAt > 1300 ? incoming : current;
        return s == null || s.pick.photo != null || s.pick.pkg == null ? null : s.pick;
    }

    /** OK with Watch from the screensaver on: the title opens in its app, as its card does on the home screen. */
    boolean watch() {
        Recs.Pick p = watchable();
        if (p == null) return false;
        boolean opened = HomeApps.open(getContext(), HomeApps.app(p.pkg, Recs.serviceName(p), p.link), null);
        if (!opened) AppLog.w("screensaver: couldn't open “" + p.title + "” in " + p.pkg);
        return opened;
    }

    /** The caption fades out fast; the new one rises in once the photo has partly changed (like the home screen). */
    private void drawCaptions(Canvas c, long up) {
        if (incoming == null) {
            float a = current.startedAt == firstAt ? fadeIn(up - firstAt - 700, 900) : 1;
            current.caption.setAlpha(a);
            current.caption.setTranslationY(14 * k * (1 - a));
            current.caption.draw(c);
            return;
        }
        long t = up - incoming.startedAt;
        float out = 1 - Ui.clamp(t / 500f);
        if (out > 0.004f) {
            current.caption.setAlpha(out);
            current.caption.setTranslationY(0);
            current.caption.draw(c);
        }
        float in = fadeIn(t - 1300, 900);
        if (in > 0.004f) {
            incoming.caption.setAlpha(in);
            incoming.caption.setTranslationY(14 * k * (1 - in));
            incoming.caption.draw(c);
        }
    }

    // MARK: - Without photos: the big clock over the aurora

    private void drawFallback(Canvas canvas, long up, float alpha) {
        float t = (up - startedAt) / 1000f;
        if (up - lastSky >= 100) {
            lastSky = up;
            scene.advance(timeOffset + t);
        }
        if (Config.CUSTOM_SKIN) {
            String saverMode = Prefs.saverBackground();
            String mode;
            if ("rotate".equals(saverMode)) {
                mode = "rotate";
            } else if ("weather".equals(saverMode) || "sunset".equals(saverMode) || "forest".equals(saverMode)
                    || "snow".equals(saverMode) || "beach".equals(saverMode)) {
                mode = saverMode;
            } else {
                mode = Prefs.wallpaperMode();
            }
            int code = data.weather.code;
            boolean day = data.weather.isDay;
            long now = System.currentTimeMillis(), sunrise = data.weather.sunrise, sunset = data.weather.sunset;
            String slot = "weather".equals(mode) ? Wallpapers.solarSlot(now, sunrise, sunset) : "";
            long rotationSlot = now / Prefs.wallpaperRotationMillis();
            String key = "rotate".equals(mode) ? "rotate:" + Prefs.wallpaperRotationMillis() + ":" + rotationSlot
                    : mode + ("weather".equals(mode) ? ":" + code + ":" + day + ":" + slot : "");
            if (!key.equals(saverBackgroundKey)) loadSaverBackground(mode, code, day, now, sunrise, sunset, key, rotationSlot);
            if (saverBackground != null) {
                photoPaint.setAlpha(255);
                canvas.drawBitmap(saverBackground, null, new Rect(0, 0, w, h), photoPaint);
            } else {
                scene.drawBackground(canvas);
            }
        } else {
            scene.drawBackground(canvas);
        }
        if (dirty) {
            Canvas rc = content.beginRecording(w, h);
            try {
                drawContent(rc);
            } finally {
                content.endRecording();
            }
            dirty = false;
        }
        double phase = 2 * Math.PI * t / DRIFT_PERIOD_S;
        float dx = (float) (40 * k * Math.sin(phase)), dy = (float) (26 * k * Math.sin(2 * phase + 0.7));
        content.setTranslationX(dx);
        content.setTranslationY(dy);
        content.setAlpha(alpha);
        content.draw(canvas);
        if (playingBottom != null) {
            float bars = NowPlaying.barsWidth(bottomCap) + bottomCap * 0.6f;
            drawBars(canvas, w / 2f - (bars + playingBottomWidth) / 2 + dx, h - 92 * k + dy, bottomCap, quotePaint.getColor(), alpha);
        }
    }

    private void loadSaverBackground(String mode, int code, boolean day, long now, long sunrise, long sunset, String key, long rotationSlot) {
        if (key.equals(saverBackgroundRequested)) return;
        saverBackgroundRequested = key;
        final int gen = generation;
        worker.execute(() -> {
            Bitmap ready = null;
            try {
                ready = "rotate".equals(mode) ? Wallpapers.rotatingImage(getContext().getApplicationContext(), rotationSlot)
                        : Wallpapers.screensaverImage(getContext().getApplicationContext(), mode, code, day,
                        now, sunrise, sunset);
            } catch (RuntimeException | OutOfMemoryError e) {
                AppLog.w("screensaver background: " + e.getMessage());
            }
            final Bitmap image = ready;
            handler.post(() -> {
                if (gen != generation || !running || !key.equals(saverBackgroundRequested)) {
                    if (image != null && !image.isRecycled()) image.recycle();
                    return;
                }
                Bitmap old = saverBackground;
                saverBackground = image;
                saverBackgroundKey = key;
                if (old != null && old != image && !old.isRecycled()) old.recycle();
                invalidate();
            });
        });
    }

    private void drawContent(Canvas c) {
        float cx = w / 2f, x0 = SAVER_LEFT * k;
        float clockCap = Ui.cap(clockPaint);
        float clockBase = h - 145 * k;
        float clockWidth = clockPaint.measureText(clock);
        float dateScale = fitLineScale(clockWidth, datePaint.measureText(date));
        c.save();
        c.scale(dateScale, dateScale, x0, clockBase - clockCap - 20 * k);
        drawSoftText(c, date, x0, clockBase - clockCap - 20 * k, datePaint);
        c.restore();
        drawSoftText(c, clock, x0, clockBase, clockPaint);

        // Weather: symbol, temperature, high and low, centered under the clock.
        HomeData.Weather wx = data.weather;
        if (!Double.isNaN(wx.temp) && Prefs.weather()) {
            float base = clockBase + 40 * k;
            String symbol = Symbols.weather(wx.code, wx.isDay);
            String now = HomeData.degrees(wx.temp);
            if (wx != rangeWeather || Ui.generation != rangeGeneration || Prefs.version != rangePrefs) {
                range = HomeData.highLow(wx, "  ");
                rangeWeather = wx;
                rangeGeneration = Ui.generation;
                rangePrefs = Prefs.version;
            }
            String condition = HomeData.condition(wx.code, wx.isDay);
            float sw = Symbols.width(getContext(), symbol, 16 * k);
            float rowWidth = sw + 12 * k + weatherPaint.measureText(now + "  " + condition + "  " + range);
            float weatherScale = fitLineScale(clockWidth, rowWidth);
            c.save();
            c.scale(weatherScale, weatherScale, x0, base);
            float x = x0;
            Symbols.draw(getContext(), c, symbol, x + sw / 2, base - Ui.halfCap(weatherPaint), 16 * k, 0xE6FFFFFF);
            x += sw + 12 * k;
            drawSoftText(c, now, x, base, weatherPaint);
            x += weatherPaint.measureText(now + "  ");
            drawSoftText(c, condition + "  " + range, x, base, weatherDim);
            c.restore();
        }

        // Prices near the bottom edge: small white logo + value, all four on one line.
        float cap = Ui.cap(quotePaint), spacing = 56 * k, gap = 10 * k;
        int[] coins = HomeData.active();
        String[] values = new String[playingBottom != null ? 0 : HomeData.coinCount()];
        float total = spacing * (values.length - 1);
        if (playingBottom != null) {
            float bars = NowPlaying.barsWidth(bottomCap) + bottomCap * 0.6f;
            c.drawText(playingBottom, cx - (bars + playingBottomWidth) / 2 + bars, h - 92 * k, quotePaint);
        }
        for (int i = 0; i < values.length; i++) {
            values[i] = HomeData.price(data.prices[coins[i]]);
            total += Glyphs.width(getContext(), HomeData.COINS[coins[i]], cap) + gap + quotePaint.measureText(values[i]);
        }
        float x = cx - total / 2, base = h - 92 * k;
        for (int i = 0; i < values.length; i++) {
            float gw = Glyphs.width(getContext(), HomeData.COINS[coins[i]], cap);
            Glyphs.coin(getContext(), c, HomeData.COINS[coins[i]], x + gw / 2, base - cap / 2, cap, 0x80FFFFFF);
            x += gw + gap;
            c.drawText(values[i], x, base, quotePaint);
            x += quotePaint.measureText(values[i]) + spacing;
        }
        String stale = HomeData.staleness(data.pricesAt, 5 * 60_000L);
        if (!stale.isEmpty() && values.length > 0) {
            if (!stale.equals(staleFor) || Ui.generation != staleGeneration) {
                staleLine = Ui.trf("prices from {ago}", "ago", stale);
                staleFor = stale;
                staleGeneration = Ui.generation;
            }
            c.drawText(staleLine, cx, base + 38 * k, stalePaint);
        }
    }
}
