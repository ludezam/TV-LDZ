package br.com.ldz.tvldz;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Camera;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.text.TextPaint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Glass carousel for the TV remote. Banners are supplied by the installed apps. */
final class RecentCarousel extends View {
    private static final class Visual {
        String name;
        String title;
        float titleWidth;
        String selectedTitle;
        float selectedTitleWidth;
        Bitmap icon, banner;
    }

    private static final ExecutorService ART = Executors.newSingleThreadExecutor();
    private static final LruCache<String, Visual> ART_CACHE = new LruCache<>(8);

    private final Consumer<RecentTasks.Task> open;
    private final Spoken spoken;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private final Camera camera = new Camera();
    private final Matrix[][] perspective = new Matrix[2][27];
    private final RectF iconRect = new RectF();
    private final HashMap<String, Visual> visuals = new HashMap<>();
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private ArrayList<RecentTasks.Task> tasks = new ArrayList<>();
    private Shader background, glow, glass, rim, reflection, cardBackground;
    private AppearanceColor appearance = AppearanceColor.BLUE;
    private Bitmap backdrop;
    private final RectF screen = new RectF();
    private int artGeneration;
    private ValueAnimator animation;
    private int selected;
    private float position;
    private float cardW, cardH, centerY, step, radius;

    RecentCarousel(Context context, Consumer<RecentTasks.Task> open) {
        super(context);
        this.open = open;
        setFocusable(true);
        setContentDescription(Ui.tr("Recent apps"));
        spoken = new Spoken(this, new Spoken.Source() {
            @Override public void items(java.util.List<Integer> out) {
                for (int i = 1; i <= tasks.size(); i++) out.add(i);
            }
            @Override public String text(int id) {
                return visual(tasks.get(id - 1).pkg).name + (id - 1 == selected ? Ui.tr(", selected") : "");
            }
            @Override public boolean bounds(int id, android.graphics.Rect out) {
                if (id < 1 || id > tasks.size() || getWidth() == 0) return false;
                float distance = id - 1 - position;
                float center = getWidth() / 2f + distance * step;
                float half = Math.abs(distance) < .5f ? cardW * .55f : cardW * .36f;
                int left = Math.max(0, Math.min(getWidth() - 1, Math.round(center - half)));
                int right = Math.max(left + 1, Math.min(getWidth(), Math.round(center + half)));
                out.set(left, Math.round(centerY - cardH / 2), right, Math.round(centerY + cardH / 2));
                return true;
            }
            @Override public int focused() { return tasks.isEmpty() ? -1 : selected + 1; }
            @Override public void focus(int id) { select(id - 1); }
            @Override public void click(int id) {
                if (id >= 1 && id <= tasks.size()) open.accept(tasks.get(id - 1));
            }
        });
        camera.setLocation(0, 0, -16);
        for (int side = 0; side < 2; side++) {
            for (int angle = 0; angle <= 26; angle++) {
                camera.save();
                camera.rotateY(side == 0 ? angle : -angle);
                perspective[side][angle] = new Matrix();
                camera.getMatrix(perspective[side][angle]);
                camera.restore();
            }
        }
    }

    void setTasks(ArrayList<RecentTasks.Task> tasks) {
        this.tasks = tasks;
        selected = 0;
        position = 0;
        spoken.focusMoved();
        invalidate();
        requestFocus();
        int generation = ++artGeneration;
        Context app = getContext().getApplicationContext();
        for (RecentTasks.Task task : tasks) {
            final String pkg = task.pkg;
            visual(pkg);  // Placeholder until the package artwork has been decoded.
            ART.execute(() -> {
                Visual loaded = ART_CACHE.get(pkg);
                if (loaded == null) {
                    loaded = loadVisual(app, pkg);
                    ART_CACHE.put(pkg, loaded);
                }
                final Visual result = loaded;
                post(() -> {
                    if (generation != artGeneration) return;
                    visuals.put(pkg, result);
                    spoken.focusMoved();
                    invalidate();
                });
            });
        }
    }

    boolean hasTasks(ArrayList<RecentTasks.Task> other) {
        if (tasks.size() != other.size()) return false;
        for (int i = 0; i < tasks.size(); i++) {
            RecentTasks.Task a = tasks.get(i), b = other.get(i);
            if (a.id != b.id || !a.component.equals(b.component)) return false;
        }
        return true;
    }

    void move(int direction) {
        select(Math.max(0, Math.min(tasks.size() - 1, selected + direction)));
    }

    void openSelected() {
        if (!tasks.isEmpty()) open.accept(tasks.get(selected));
    }

    void openFromRemote() { if (spoken.keyClick()) openSelected(); }

    @Override public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() { return spoken; }

    private void select(int index) {
        if (index == selected || index < 0 || index >= tasks.size()) return;
        selected = index;
        if (animation != null) animation.cancel();
        if (ValueAnimator.areAnimatorsEnabled()) {
            animation = ValueAnimator.ofFloat(position, selected);
            animation.setDuration(220);
            animation.setInterpolator(new DecelerateInterpolator());
            animation.addUpdateListener(a -> {
                position = (Float) a.getAnimatedValue();
                invalidate();
            });
            animation.start();
        } else {
            position = selected;
            invalidate();
        }
        spoken.focusMoved();
    }

    private Visual visual(String pkg) {
        Visual v = visuals.get(pkg);
        if (v != null) return v;
        v = new Visual();
        v.name = pkg;
        visuals.put(pkg, v);
        return v;
    }

    private static Visual loadVisual(Context context, String pkg) {
        Visual v = new Visual();
        v.name = pkg;
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            v.name = pm.getApplicationLabel(info).toString();
            v.icon = rasterize(pm.getApplicationIcon(info), 96, 96);
            BitmapDrawable override = AppBanners.override(context, pkg);
            v.banner = override != null ? override.getBitmap()
                    : rasterize(pm.getApplicationBanner(info), 640, 360);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {}
        return v;
    }

    private static Bitmap rasterize(Drawable drawable, int width, int height) {
        if (drawable == null) return null;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, width, height);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        cardW = w * .42f;
        cardH = cardW * 9 / 16;
        centerY = h * .43f;
        step = w * .245f;
        radius = Math.max(8, w * .008f);
        screen.set(0, 0, w, h);
        updateBackdrop(w, h);
    }

    void refreshAppearance() {
        Prefs.reload();
        AppearanceColor selected = Prefs.appearanceColor();
        if (selected == appearance) return;
        appearance = selected;
        updateBackdrop(getWidth(), getHeight());
        invalidate();
    }

    private void updateBackdrop(int w, int h) {
        if (w <= 0 || h <= 0) return;
        background = new LinearGradient(0, 0, w, h,
                new int[]{appearance.tint(0xff122e4b, appearance.glass), appearance.tint(0xff0b1c30, appearance.surface),
                        appearance.lightSurface() ? appearance.surface : 0xff050d18}, null, Shader.TileMode.CLAMP);
        glow = new RadialGradient(w * .42f, h * .36f, w * .62f,
                appearance.tint(0x665ba8d6, appearance.glass), 0x001671b2, Shader.TileMode.CLAMP);
        glass = new LinearGradient(0, 0, w * .8f, h,
                new int[]{appearance.tint(0x30a6dcff, appearance.focus), appearance.tint(0x1a538dbb, appearance.glass),
                        appearance.tint(0x291b4161, appearance.surface), appearance.tint(0x2b6cb6e7, appearance.detail)},
                null, Shader.TileMode.CLAMP);
        rim = new LinearGradient(0, 0, w, h,
                new int[]{appearance.tint(0x99c2eaff, appearance.focus), appearance.tint(0x266fb7e2, appearance.detail),
                        appearance.tint(0x297abde9, appearance.detail), appearance.tint(0x8088cfff, appearance.focus)},
                null, Shader.TileMode.CLAMP);
        reflection = new RadialGradient(w * .5f, h * .705f, w * .32f,
                appearance.tint(0x554da9df, appearance.detail), 0x001671b2, Shader.TileMode.CLAMP);
        cardBackground = new LinearGradient(0, 0, w * .4f, h * .5f,
                appearance.tint(0xff3c80b7, appearance.glass), appearance.tint(0xff172b4e, appearance.surface),
                Shader.TileMode.CLAMP);
        // Cache the stationary glass at screen resolution for crisp edges during navigation.
        if (backdrop == null || backdrop.getWidth() != w || backdrop.getHeight() != h) {
            backdrop = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }
        drawBackdrop(new Canvas(backdrop), w, h);
    }

    private void drawBackdrop(Canvas c, int w, int h) {
        paint.setColor(0xffffffff);
        paint.setShader(background);
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(glow);
        c.drawRect(0, 0, w, h, paint);
        float insetX = w * .025f, insetY = h * .055f;
        rect.set(insetX, insetY, w - insetX, h - insetY);
        float panelRadius = w * .024f;
        paint.setShader(glass);
        c.drawRoundRect(rect, panelRadius, panelRadius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setShader(rim);
        c.drawRoundRect(rect, panelRadius, panelRadius, paint);
        paint.setStyle(Paint.Style.FILL);
        c.save();
        c.scale(1, .09f, w * .5f, h * .705f);
        paint.setShader(reflection);
        c.drawCircle(w * .5f, h * .705f, w * .32f, paint);
        c.restore();
        paint.setShader(null);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        paint.setColor(0xffffffff);
        paint.setShader(null);
        if (backdrop != null) c.drawBitmap(backdrop, null, screen, paint);
        paint.setColor(appearance.foreground(0xffeff7ff));
        paint.setTextSize(h * .031f);
        paint.setTypeface(medium);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText(Ui.tr("Recent apps"), w * .055f, h * .12f, paint);
        if (tasks.isEmpty()) return;
        for (int layer = 3; layer >= 0; layer--) {
            for (int i = Math.max(0, (int) position - 3); i < tasks.size() && i <= position + 3; i++) {
                float distance = i - position;
                if (Math.round(Math.abs(distance)) == layer) drawCard(c, i, distance);
            }
        }
        drawSelectedTitle(c, w, h);
    }

    private void drawCard(Canvas c, int index, float distance) {
        float abs = Math.abs(distance);
        // Grow the focused card by 15%, blending smoothly during navigation.
        float scale = 1 - Math.min(abs, 3) * .065f + .15f * Math.max(0, 1 - abs);
        Visual v = visual(tasks.get(index).pkg);
        c.save();
        c.translate(getWidth() / 2f + distance * step, centerY);
        if (abs > .01f) {
            c.concat(perspective[distance < 0 ? 0 : 1][Math.min(26, Math.round(abs * 26))]);
        }
        c.scale(scale, scale);
        rect.set(-cardW / 2, -cardH / 2, cardW / 2, cardH / 2);
        paint.setShader(null);
        paint.setColor(0x5505152b);
        c.drawRoundRect(rect.left, rect.top + radius / 2, rect.right, rect.bottom + radius / 2, radius, radius, paint);
        clip.reset();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        paint.setColor(0xffffffff);
        paint.setShader(cardBackground);
        c.drawRect(rect, paint);
        paint.setShader(null);
        if (v.banner != null) {
            c.drawBitmap(v.banner, null, rect, paint);
        } else if (v.icon != null) {
            float size = cardH * .40f;
            drawIcon(c, v.icon, 0, -cardH * .07f, size);
        }
        float bottom = cardH / 2, top = bottom - cardH * .29f;
        paint.setColor(0xb5101c2d);
        c.drawRect(-cardW / 2, top, cardW / 2, bottom, paint);
        paint.setColor(0xffffffff);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(cardH * .075f);
        if (v.title == null || v.titleWidth != cardW) {
            labelPaint.set(paint);
            v.title = TextUtils.ellipsize(v.name, labelPaint, cardW - radius * 4, TextUtils.TruncateAt.END).toString();
            v.titleWidth = cardW;
        }
        c.drawText(v.title, -cardW / 2 + radius * 2, bottom - radius * 1.3f, paint);
        c.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(abs < .5f ? radius * .45f : 1.5f);
        paint.setColor(appearance.tint(abs < .5f ? 0xffa5dcff : 0x99c4e1f8, appearance.focus));
        c.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
        c.restore();
    }

    private void drawIcon(Canvas c, Bitmap icon, float x, float y, float size) {
        if (icon == null) return;
        float half = size / 2;
        iconRect.set(x - half, y - half, x + half, y + half);
        c.drawBitmap(icon, null, iconRect, paint);
    }

    private void drawSelectedTitle(Canvas c, int w, int h) {
        paint.setColor(appearance.foreground(0xfff1f8ff));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(medium);
        paint.setTextSize(h * .047f);
        Visual v = visual(tasks.get(selected).pkg);
        if (v.selectedTitle == null || v.selectedTitleWidth != w) {
            labelPaint.set(paint);
            v.selectedTitle = TextUtils.ellipsize(v.name, labelPaint, w * .8f, TextUtils.TruncateAt.END).toString();
            v.selectedTitleWidth = w;
        }
        c.drawText(v.selectedTitle, w / 2f, h * .807f, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && !tasks.isEmpty()) {
            float x = event.getX(), y = event.getY();
            if (y > getHeight() * .70f) return true;
            int offset = Math.round((x - getWidth() / 2f) / step);
            int index = selected + offset;
            if (index == selected && y <= getHeight() * .70f) openSelected();
            else select(index);
            performClick();
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override protected void onDetachedFromWindow() {
        if (animation != null) animation.cancel();
        artGeneration++;
        super.onDetachedFromWindow();
    }
}
