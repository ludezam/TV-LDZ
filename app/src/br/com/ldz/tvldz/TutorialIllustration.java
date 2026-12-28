package br.com.ldz.tvldz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** Small diagrams of the controls and the part of the screen described on each guide page. */
final class TutorialIllustration extends View {
    private static final int PANEL = 0xff142d48, EDGE = 0xff42698d, CARD = 0xff244666,
            FOCUS = 0xff8cd5ff, WHITE = 0xfff2f8ff, MUTED = 0xffb6cce0, RED = 0xffec3838;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final LinearGradient panel = new LinearGradient(0, 0, 680, 160,
            0xff203f61, 0xff10253c, Shader.TileMode.CLAMP);
    private final int page;
    private final boolean pt;

    TutorialIllustration(Context context, int page, boolean pt) {
        super(context);
        this.page = page;
        this.pt = pt;
        String[] descriptions = pt
                ? new String[]{"Exemplo de foco no YouTube e botões do controle.",
                "Home segurado por um segundo e carrossel de apps recentes.",
                "Menu de um app com a opção Fixar na prateleira.",
                "Ajustes com as categorias Tela inicial e Aparência."}
                : new String[]{"Example of focus on YouTube and remote buttons.",
                "Home held for one second and recent apps carousel.",
                "An app menu with the Pin to shelf option.",
                "Settings with Home screen and Appearance categories."};
        setContentDescription(descriptions[page]);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float scale = Math.min(getWidth() / 680f, getHeight() / 160f);
        if (scale <= 0) return;
        c.save();
        c.translate((getWidth() - 680 * scale) / 2, (getHeight() - 160 * scale) / 2);
        c.scale(scale, scale);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xffffffff);
        p.setShader(panel);
        c.drawRoundRect(1, 1, 679, 159, 14, 14, p);
        p.setShader(null);
        outline(c, 1, 1, 679, 159, 14, EDGE, 1.5f);
        if (page == 0) {
            app(c, 30, 34, 150, 92, "YouTube", RED, true);
            app(c, 194, 43, 134, 76, "Netflix", 0xffa90f22, false);
            arrow(c, 371, 78, -1); arrow(c, 425, 78, 1);
            key(c, 477, 49, 75, 58, "OK", true);
            label(c, pt ? "Mover" : "Move", 367, 137, 15, MUTED);
            label(c, pt ? "Abrir" : "Open", 485, 137, 15, MUTED);
        } else if (page == 1) {
            key(c, 28, 40, 96, 72, "HOME", true);
            box(c, 32, 122, 142, 128, 3, EDGE);
            box(c, 32, 122, 174, 128, 3, FOCUS);
            label(c, "1 s", 132, 83, 20, WHITE);
            arrow(c, 214, 78, 1);
            app(c, 280, 45, 110, 69, "TV", 0xff376b9e, false);
            app(c, 454, 45, 110, 69, "TV", 0xff376b9e, false);
            app(c, 364, 26, 136, 100, pt ? "Recentes" : "Recents", 0xff255781, true);
            label(c, pt ? "Apps recentes" : "Recent apps", 526, 139, 15, MUTED);
        } else if (page == 2) {
            app(c, 30, 34, 150, 92, "YouTube", RED, true);
            label(c, pt ? "Segure OK" : "Hold OK", 206, 85, 18, WHITE);
            arrow(c, 335, 78, 1);
            box(c, 396, 20, 648, 140, 10, CARD);
            box(c, 405, 30, 638, 62, 6, 0xff38678d);
            label(c, pt ? "Fixar na prateleira" : "Pin to shelf", 417, 52, 16, WHITE);
            label(c, pt ? "Informações do app" : "App information", 417, 84, 15, MUTED);
            label(c, pt ? "Desinstalar" : "Uninstall", 417, 116, 15, MUTED);
        } else {
            box(c, 30, 20, 260, 140, 9, CARD);
            label(c, pt ? "Ajustes" : "Settings", 46, 46, 19, WHITE);
            box(c, 40, 58, 250, 87, 5, 0xff38678d);
            label(c, pt ? "Tela inicial" : "Home screen", 48, 78, 16, WHITE);
            label(c, pt ? "Aparência" : "Appearance", 48, 111, 15, MUTED);
            arrow(c, 336, 78, 1);
            box(c, 386, 20, 650, 140, 9, CARD);
            label(c, pt ? "Tela inicial" : "Home screen", 403, 46, 19, WHITE);
            box(c, 397, 58, 638, 88, 5, 0xff38678d);
            label(c, pt ? "Prateleira" : "Shelf", 405, 79, 16, WHITE);
            label(c, pt ? "Botões do Topo" : "Top Buttons", 405, 115, 15, MUTED);
        }
        c.restore();
    }

    private void app(Canvas c, float x, float y, float w, float h, String name, int color, boolean focused) {
        c.save();
        c.translate(x, y);
        if (!focused) c.skew(0, -.045f);
        c.translate(-x, -y);
        box(c, x + 3, y + 6, x + w + 3, y + h + 6, 9, 0xff091b30);
        box(c, x + 1, y + 3, x + w + 1, y + h + 3, 9, focused ? 0xff477da8 : 0xff193651);
        box(c, x, y, x + w, y + h, 9, CARD);
        outline(c, x, y, x + w, y + h, 9, focused ? FOCUS : EDGE, focused ? 3 : 1);
        box(c, x + 12, y + 12, x + 45, y + 43, 7, color);
        if ("YouTube".equals(name)) {
            p.setColor(WHITE);
            path.reset(); path.moveTo(x + 24, y + 19); path.lineTo(x + 24, y + 36);
            path.lineTo(x + 37, y + 27); path.close(); c.drawPath(path, p);
        } else if ("Netflix".equals(name)) {
            label(c, "N", x + 20, y + 36, 23, WHITE);
        } else {
            outline(c, x + 19, y + 20, x + 38, y + 34, 2, WHITE, 2);
        }
        label(c, name, x + 12, y + h - 14, 16, WHITE);
        c.restore();
    }

    private void key(Canvas c, float x, float y, float w, float h, String text, boolean focused) {
        box(c, x, y, x + w, y + h, 12, CARD);
        outline(c, x, y, x + w, y + h, 12, focused ? FOCUS : EDGE, focused ? 3 : 1);
        label(c, text, x + 10, y + h * .58f, 16, WHITE);
    }

    private void arrow(Canvas c, float x, float y, int direction) {
        p.setColor(FOCUS); p.setStrokeWidth(3); p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(x - direction * 10, y, x + direction * 10, y, p);
        c.drawLine(x + direction * 10, y, x + direction * 2, y - 8, p);
        c.drawLine(x + direction * 10, y, x + direction * 2, y + 8, p);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    private void box(Canvas c, float l, float t, float r, float b, float radius, int color) {
        p.setStyle(Paint.Style.FILL); p.setColor(color);
        c.drawRoundRect(l, t, r, b, radius, radius, p);
    }
    private void outline(Canvas c, float l, float t, float r, float b, float radius, int color, float width) {
        p.setStyle(Paint.Style.STROKE); p.setColor(color); p.setStrokeWidth(width);
        c.drawRoundRect(l, t, r, b, radius, radius, p); p.setStyle(Paint.Style.FILL);
    }
    private void label(Canvas c, String text, float x, float y, float size, int color) {
        p.setStyle(Paint.Style.FILL); p.setColor(color); p.setTextSize(size);
        p.setTypeface(medium);
        c.drawText(text, x, y, p);
    }
}
