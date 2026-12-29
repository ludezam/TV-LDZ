package br.com.ldz.tvldz;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.HashMap;
import java.util.Map;

/** Small outline symbols for settings that need a more specific meaning. */
final class SettingIcons {
    private static final Map<String, Path> ICONS = new HashMap<>();
    private static final Paint INK = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static Path line(float... points) {
        Path p = new Path();
        p.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) p.lineTo(points[i], points[i + 1]);
        return p;
    }

    private static Path circle(float x, float y, float r) {
        Path p = new Path();
        p.addCircle(x, y, r, Path.Direction.CW);
        return p;
    }

    private static Path combine(Path... parts) {
        Path p = new Path();
        for (Path part : parts) p.addPath(part);
        return p;
    }

    static {
        Path thermometer = new Path();
        thermometer.moveTo(9, 14);
        thermometer.lineTo(9, 5);
        thermometer.cubicTo(9, 1, 15, 1, 15, 5);
        thermometer.lineTo(15, 14);
        thermometer.cubicTo(20, 19, 16, 23, 12, 23);
        thermometer.cubicTo(8, 23, 4, 19, 9, 14);
        ICONS.put("setting_temperature", combine(thermometer, line(12, 8, 12, 17), circle(12, 18, 1.5f)));

        ICONS.put("setting_image", combine(line(3, 4, 21, 4, 21, 20, 3, 20, 3, 4),
                circle(8, 9, 1.5f), line(4, 18, 10, 12, 14, 16, 17, 12, 21, 17)));
        ICONS.put("setting_language", combine(circle(12, 12, 9), line(3, 12, 21, 12)));
        Path meridian = new Path();
        meridian.moveTo(12, 3);
        meridian.cubicTo(5, 8, 5, 16, 12, 21);
        meridian.cubicTo(19, 16, 19, 8, 12, 3);
        ICONS.get("setting_language").addPath(meridian);

        Path palette = new Path();
        palette.moveTo(12, 3);
        palette.cubicTo(6, 3, 3, 7, 3, 12);
        palette.cubicTo(3, 18, 7, 21, 12, 21);
        palette.cubicTo(17, 21, 15, 18, 15, 16);
        palette.cubicTo(15, 13, 21, 16, 21, 11);
        palette.cubicTo(21, 6, 17, 3, 12, 3);
        ICONS.put("setting_palette", combine(palette, circle(8, 10, 1), circle(12, 7, 1), circle(16, 9, 1)));

        Path pin = new Path();
        pin.moveTo(12, 22);
        pin.cubicTo(10, 19, 5, 13, 5, 9);
        pin.cubicTo(5, 1, 19, 1, 19, 9);
        pin.cubicTo(19, 13, 14, 19, 12, 22);
        ICONS.put("setting_location", combine(pin, circle(12, 9, 2.5f)));
        ICONS.put("setting_forecast", combine(line(3, 6, 21, 6, 21, 21, 3, 21, 3, 6),
                line(7, 3, 7, 9), line(17, 3, 17, 9), line(3, 11, 21, 11),
                line(7, 16, 10, 16), line(14, 16, 17, 16)));
        ICONS.put("setting_clock", combine(circle(12, 12, 9), line(12, 6, 12, 12, 16, 15)));
        ICONS.put("setting_volume", combine(line(3, 9, 7, 9, 12, 5, 12, 19, 7, 15, 3, 15, 3, 9)));
        Path waves = new Path();
        waves.moveTo(15, 8);
        waves.cubicTo(19, 10, 19, 14, 15, 16);
        waves.moveTo(18, 5);
        waves.cubicTo(24, 9, 24, 15, 18, 19);
        ICONS.get("setting_volume").addPath(waves);
        ICONS.put("setting_update", combine(circle(12, 12, 9), line(12, 6, 12, 16),
                line(8, 12, 12, 16, 16, 12)));
        ICONS.put("setting_info", combine(circle(12, 12, 9), line(12, 11, 12, 17), circle(12, 7.5f, 0.8f)));
        ICONS.put("setting_book", combine(line(12, 20, 9, 18, 3, 18, 3, 5, 9, 5, 12, 7, 15, 5, 21, 5, 21, 18, 15, 18, 12, 20),
                line(12, 7, 12, 20)));
        ICONS.put("setting_shelf", combine(line(3, 5, 21, 5, 21, 16, 3, 16, 3, 5),
                line(2, 20, 22, 20), line(8, 8, 8, 13), line(13, 8, 13, 13), line(18, 8, 18, 13)));
        ICONS.put("setting_buttons", combine(line(3, 5, 21, 5, 21, 19, 3, 19, 3, 5),
                circle(8, 12, 1.5f), circle(16, 12, 1.5f)));
        ICONS.put("setting_sharpness", combine(line(3, 9, 3, 3, 9, 3), line(15, 3, 21, 3, 21, 9),
                line(21, 15, 21, 21, 15, 21), line(9, 21, 3, 21, 3, 15), circle(12, 12, 3)));
        ICONS.put("setting_remote", combine(line(8, 3, 16, 3, 17, 5, 17, 20, 15, 22, 9, 22, 7, 20, 7, 5, 8, 3),
                circle(12, 10, 2.5f), line(10, 17, 14, 17)));
    }

    static boolean draw(Canvas c, String name, float x, float y, float size, int color) {
        Path p = ICONS.get(name);
        if (p == null) return false;
        synchronized (INK) {
            INK.setColor(color);
            INK.setStyle(Paint.Style.STROKE);
            INK.setStrokeWidth(1.8f);
            INK.setStrokeCap(Paint.Cap.ROUND);
            INK.setStrokeJoin(Paint.Join.ROUND);
            c.save();
            c.translate(x - size / 2, y - size / 2);
            c.scale(size / 24, size / 24);
            c.drawPath(p, INK);
            c.restore();
        }
        return true;
    }

    private SettingIcons() {}
}
