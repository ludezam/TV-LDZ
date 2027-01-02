package br.com.ldz.tvldz;

/** The user's TV LDZ accent, independent of the wallpaper and light/dark mode. */
enum AppearanceColor {
    BLUE("blue", 0xFF0B1A2B, 0xFF154687, 0xFFB7D7FF, 0xFF5EC6FF),
    TURQUOISE("turquoise", 0xFF10262C, 0xFF16636C, 0xFFA0F1E2, 0xFF70C9FF),
    FOREST("forest", 0xFF14251F, 0xFF2E6145, 0xFFBCE99C, 0xFFF3CA74),
    VIOLET("violet", 0xFF201935, 0xFF514294, 0xFFDDD0FF, 0xFF8EEAF4),
    PITAYA("pitaya", 0xFF2B172A, 0xFF793365, 0xFFFFC0E7, 0xFFFDC987),
    CORAL("coral", 0xFF2C1C20, 0xFF843F43, 0xFFFFCEBA, 0xFFF6ADBD),
    AMBER("amber", 0xFF2B2216, 0xFF76511F, 0xFFFFE097, 0xFFF4AD83),
    GRAPHITE("graphite", 0xFF1B2228, 0xFF424F5A, 0xFFE2EAF3, 0xFFA0DDCA),
    WHITE("white", 0xFFFFFFFF, 0xFFE8EDF4, 0xFF2154A4, 0xFF315C94);

    final String id;
    final int surface, glass, focus, detail;

    AppearanceColor(String id, int surface, int glass, int focus, int detail) {
        this.id = id;
        this.surface = surface;
        this.glass = glass;
        this.focus = focus;
        this.detail = detail;
    }

    static AppearanceColor from(String id) {
        for (AppearanceColor color : values()) if (color.id.equals(id)) return color;
        return BLUE;
    }

    String label() {
        switch (this) {
            case TURQUOISE: return Ui.tr("Turquoise");
            case FOREST: return Ui.tr("Forest green");
            case VIOLET: return Ui.tr("Violet");
            case PITAYA: return Ui.tr("Pitaya pink");
            case CORAL: return Ui.tr("Coral");
            case AMBER: return Ui.tr("Amber");
            case GRAPHITE: return Ui.tr("Graphite");
            case WHITE: return Ui.tr("White");
            default: return Ui.tr("LDZ blue");
        }
    }

    boolean lightSurface() { return this == WHITE; }

    int foreground(int original) {
        if (!lightSurface()) return original;
        return Math.max(0xB2, original >>> 24) << 24;
    }

    int controlFill(int original) {
        return lightSurface() ? 0xFFD7E6FC : tint(original, focus);
    }

    /** Keep the original opacity and the original artwork for the default color. */
    int tint(int original, int chosen) {
        return this == BLUE ? original : (original & 0xFF000000) | (chosen & 0x00FFFFFF);
    }
}
