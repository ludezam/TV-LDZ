package br.com.ldz.tvldz;

import android.app.Dialog;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A short, remote-friendly guide available from Settings > System. */
final class TutorialDialog extends Dialog {
    private static final String[][] PT = {
            {"Navegar na tela inicial",
                    "Use as setas para mover o destaque entre os apps e botões.",
                    "Pressione OK para abrir o item destacado. Use Voltar para sair.",
                    "Exemplo: destaque YouTube com as setas e pressione OK para abrir."},
            {"Usar o botão Home",
                    "Um toque curto em Home volta à tela inicial.",
                    "Segure Home por 1 segundo para mostrar os apps recentes. Use esquerda e direita para escolher e OK para reabrir.",
                    "Dois toques rápidos em Home solicitam a limpeza de memória e podem fechar apps em reprodução."},
            {"Organizar a prateleira",
                    "Abra Todos os Apps e segure OK sobre um app para ver suas opções.",
                    "Exemplo: escolha Fixar na prateleira para deixar um app na tela inicial.",
                    "Na prateleira, segure OK sobre um app para abrir as opções de organização."},
            {"Personalizar o TV LDZ",
                    "Abra Ajustes pela engrenagem da tela inicial.",
                    "Em Aparência, escolha as opções de fundo e tema. Em Tela inicial, organize a prateleira e os botões.",
                    "Exemplo: abra Ajustes → Tela inicial → Prateleira para escolher seus apps."}
    };
    private static final String[][] EN = {
            {"Navigate the home screen",
                    "Use the arrow keys to move the highlight between apps and buttons.",
                    "Press OK to open the highlighted item. Use Back to leave it.",
                    "Example: highlight YouTube with the arrows and press OK to open it."},
            {"Use the Home button",
                    "A short Home press returns to the home screen.",
                    "Hold Home for 1 second to show recent apps. Use left and right to choose one, then press OK to reopen it.",
                    "Two quick Home presses request memory cleanup and may close apps that are playing."},
            {"Organize the shelf",
                    "Open All Apps and hold OK on an app to see its options.",
                    "Example: choose Pin to shelf to keep an app on the home screen.",
                    "On the shelf, hold OK on an app to open its organization options."},
            {"Customize TV LDZ",
                    "Open Settings using the gear on the home screen.",
                    "In Appearance, choose background and theme options. In Home screen, organize the shelf and buttons.",
                    "Example: open Settings → Home screen → Shelf to choose your apps."}
    };

    private static boolean portuguese() { return "pt".equals(Ui.locale().getLanguage()); }
    static String title() { return portuguese() ? "Guia rápido" : "Quick guide"; }
    private static final String[] OVERVIEW_PT = {
            "Toque Home para voltar à tela inicial.",
            "Segure Home por 1 segundo para ver apps recentes.",
            "Dois toques em Home solicitam a limpeza de memória.",
            "Personalize fundo, som e clima em Ajustes."
    };
    private static final String[] OVERVIEW_EN = {
            "Press Home to return to the home screen.",
            "Hold Home for 1 second to see recent apps.",
            "Press Home twice to request memory cleanup.",
            "Customize the background, sound and weather in Settings."
    };
    static String[] overview() { return portuguese() ? OVERVIEW_PT : OVERVIEW_EN; }

    private final String[][] pages = portuguese() ? PT : EN;
    private LinearLayout body;
    private TextView progress, previous, next;
    private LinearLayout segments;
    private ScrollView scroll;
    private int page;

    TutorialDialog(Context context) { super(context); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = getWindow();
        if (window != null) window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(56), dp(28), dp(56), dp(24));
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff173b73, 0xff142b4b, 0xff081728}));
        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = text(title(), 30, 0xffffffff);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        progress = text("", 16, 0xffbbd9f5);
        header.addView(progress);
        root.addView(header);
        segments = new LinearLayout(getContext());
        LinearLayout.LayoutParams track = new LinearLayout.LayoutParams(-1, dp(4));
        track.topMargin = dp(8);
        track.bottomMargin = dp(8);
        root.addView(segments, track);
        scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        scroll.setFocusable(false);
        body = new LinearLayout(getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(12), dp(20), dp(12));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout footer = new LinearLayout(getContext());
        footer.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        previous = button(portuguese() ? "Anterior" : "Previous");
        next = button(portuguese() ? "Próximo" : "Next");
        previous.setOnClickListener(v -> { if (page > 0) { page--; render(); } });
        next.setOnClickListener(v -> {
            if (page == pages.length - 1) dismiss();
            else { page++; render(); }
        });
        footer.addView(previous);
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(-2, -2);
        nextParams.leftMargin = dp(12);
        footer.addView(next, nextParams);
        root.addView(footer);
        setContentView(root);
        render();
        next.requestFocus();
    }

    @Override protected void onStart() {
        super.onStart();
        Window window = getWindow();
        if (window != null) window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT);
    }

    private void render() {
        progress.setText((page + 1) + " / " + pages.length);
        segments.removeAllViews();
        for (int i = 0; i < pages.length; i++) {
            View segment = new View(getContext());
            segment.setBackground(rounded(i <= page ? 0xff83d1ff : 0xff345577));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
            if (i > 0) p.leftMargin = dp(5);
            segments.addView(segment, p);
        }
        body.removeAllViews();
        TextView heading = text(pages[page][0], 25, 0xffffffff);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        body.addView(heading);
        LinearLayout.LayoutParams example = new LinearLayout.LayoutParams(-1, dp(116));
        example.topMargin = dp(10);
        example.bottomMargin = dp(4);
        TutorialIllustration illustration = new TutorialIllustration(getContext(), page, portuguese());
        body.addView(illustration, example);
        if (page > 0 && ValueAnimator.areAnimatorsEnabled()) {
            illustration.setAlpha(.75f);
            illustration.setScaleX(.98f);
            illustration.setScaleY(.98f);
            illustration.animate().alpha(1).scaleX(1).scaleY(1).setDuration(180).start();
        }
        for (int i = 1; i < pages[page].length; i++) {
            LinearLayout row = new LinearLayout(getContext());
            TextView number = text(String.valueOf(i), 18, 0xff8cd5ff);
            number.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.addView(number, new LinearLayout.LayoutParams(dp(28), -2));
            TextView step = text(pages[page][i], 19, 0xffe4eef9);
            step.setLineSpacing(dp(2), 1);
            row.addView(step, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = dp(6);
            body.addView(row, p);
        }
        scroll.scrollTo(0, 0);
        previous.setEnabled(page > 0);
        previous.setAlpha(page > 0 ? 1f : .4f);
        next.setText(page == pages.length - 1 ? (portuguese() ? "Concluir" : "Done")
                : (portuguese() ? "Próximo" : "Next"));
        body.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(getContext());
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private TextView button(String value) {
        TextView b = text(value, 18, Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(22), dp(10), dp(22), dp(10));
        b.setFocusable(true);
        b.setClickable(true);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, rounded(0xff337fc1));
        states.addState(new int[]{}, rounded(0xff294362));
        b.setBackground(states);
        return b;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(12));
        return d;
    }

    private int dp(int value) { return Math.round(value * getContext().getResources().getDisplayMetrics().density); }
}
