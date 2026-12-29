package br.com.ldz.tvldz;

import android.content.Context;
import android.graphics.drawable.BitmapDrawable;

/** Bundled TV LDZ artwork for supported app packages. */
final class AppBanners {
    private AppBanners() {}

    static boolean hasOverride(String pkg) {
        return "com.google.android.youtube.tv".equals(pkg)
                || "com.amazon.firetv.youtube".equals(pkg)
                || "com.google.android.youtube".equals(pkg);
    }

    static BitmapDrawable override(Context context, String pkg) {
        return hasOverride(pkg) ? (BitmapDrawable) context.getDrawable(R.drawable.youtube_banner) : null;
    }
}
