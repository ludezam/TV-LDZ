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
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Blue glass carousel for the TV remote. Banners are supplied by the installed apps. */
final class RecentCarousel extends View {
    private static final class Visual {
        String name;
        String title;
        float titleWidth;
        Bitmap icon, banner;
    }

    private static final ExecutorService ART = Executors.newSingleThreadExecutor();
    private static final LruCache<String, Visual> ART_CACHE = new LruCache<>(8);

    private final Consumer<RecentsActivity.Task> open;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private final Camera camera = new Camera();
    private final Matrix[][] perspective = new Matrix[2][27];
    private final RectF iconRect = new RectF();
    private final HashMap<String, Visual> visuals = new HashMap<>();
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private ArrayList<RecentsActivity.Task> tasks = new ArrayList<>();
    private Shader background, glow, glass, shade, cardBackground;
    private Bitmap backdrop;
    private final RectF screen = new RectF();
    private int artGeneration;
    private ValueAnimator animation;
    private int selected;
    private float position;
    private float cardW, cardH, centerY, step, radius;

    RecentCarousel(Context context, Consumer<RecentsActivity.Task> open) {
        super(context);
        this.open = open;
        setFocusable(true);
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

    void setTasks(ArrayList<RecentsActivity.Task> tasks) {
        this.tasks = tasks;
        selected = 0;
        position = 0;
        updateDescription();
        invalidate();
        requestFocus();
        int generation = ++artGeneration;
        Context app = getContext().getApplicationContext();
        for (RecentsActivity.Task task : tasks) {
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
                    updateDescription();
                    invalidate();
                });
            });
        }
    }

    boolean hasTasks(ArrayList<RecentsActivity.Task> other) {
        if (tasks.size() != other.size()) return false;
        for (int i = 0; i < tasks.size(); i++) {
            RecentsActivity.Task a = tasks.get(i), b = other.get(i);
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
        updateDescription();
        announceForAccessibility(visual(tasks.get(selected).pkg).name);
    }

    private void updateDescription() {
        setContentDescription(tasks.isEmpty() ? Ui.tr("Recent apps")
                : Ui.tr("Recent apps") + ", " + visual(tasks.get(selected).pkg).name);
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
            v.banner = rasterize(pm.getApplicationBanner(info), 640, 360);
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
        background = new LinearGradient(0, 0, w, h,
                new int[]{0xff173b73, 0xff10283e, 0xff081728}, null, Shader.TileMode.CLAMP);
        glow = new RadialGradient(w * .22f, h * .12f, w * .75f,
                0x554a8ac4, 0x00234c71, Shader.TileMode.CLAMP);
        glass = new LinearGradient(0, 0, w * .65f, h,
                new int[]{0x553d78ad, 0x66142639, 0x55264d70}, null, Shader.TileMode.CLAMP);
        shade = new LinearGradient(0, 0, 0, 1, 0x00101c2d, 0xee101c2d, Shader.TileMode.CLAMP);
        cardBackground = new LinearGradient(0, 0, w * .4f, h * .5f,
                0xff3c80b7, 0xff172b4e, Shader.TileMode.CLAMP);
        cardW = w * .42f;
        cardH = cardW * 9 / 16;
        centerY = h * .43f;
        step = w * .245f;
        radius = Math.max(8, w * .008f);
        screen.set(0, 0, w, h);
        // Paint the stationary glass once at half resolution. Animation only blits it.
        if (w > 0 && h > 0) {
            backdrop = Bitmap.createBitmap(Math.max(1, w / 2), Math.max(1, h / 2), Bitmap.Config.ARGB_8888);
            Canvas cached = new Canvas(backdrop);
            cached.scale(backdrop.getWidth() / (float) w, backdrop.getHeight() / (float) h);
            drawBackdrop(cached, w, h);
        }
    }

    private void drawBackdrop(Canvas c, int w, int h) {
        paint.setColor(0xffffffff);
        paint.setShader(background);
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(glow);
        c.drawRect(0, 0, w, h, paint);
        float insetX = w * .025f, insetY = h * .055f;
        rect.set(insetX, insetY, w - insetX, h - insetY);
        paint.setShader(glass);
        c.drawRoundRect(rect, radius * 2, radius * 2, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(0x77d7efff);
        c.drawRoundRect(rect, radius * 2, radius * 2, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        paint.setColor(0xffffffff);
        paint.setShader(null);
        if (backdrop != null) c.drawBitmap(backdrop, null, screen, paint);
        paint.setColor(0xffeff7ff);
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
        drawDock(c, w, h);
    }

    private void drawCard(Canvas c, int index, float distance) {
        float abs = Math.abs(distance);
        float scale = 1 - Math.min(abs, 3) * .065f;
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
        paint.setColor(abs < .5f ? 0xffa5dcff : 0x99c4e1f8);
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

    private void drawDock(Canvas c, int w, int h) {
        float spacing = Math.min(w * .055f, h * .10f), size = spacing * .68f, y = h * .79f;
        int start = Math.max(0, selected - 3), end = Math.min(tasks.size() - 1, selected + 3);
        for (int i = start; i <= end; i++) {
            float x = w / 2f + (i - selected) * spacing;
            if (i == selected) {
                paint.setColor(0xffb5e4ff);
                c.drawRoundRect(x - size * .67f, y - size * .67f, x + size * .67f, y + size * .67f,
                        size * .22f, size * .22f, paint);
            }
            drawIcon(c, visual(tasks.get(i).pkg).icon, x, y, size);
        }
        paint.setColor(0xfff1f8ff);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(h * .028f);
        c.drawText(visual(tasks.get(selected).pkg).name, w / 2f, h * .88f, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && !tasks.isEmpty()) {
            float x = event.getX(), y = event.getY();
            float spacing = Math.min(getWidth() * .055f, getHeight() * .10f);
            int offset = Math.round((x - getWidth() / 2f) / (y > getHeight() * .70f ? spacing : step));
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
