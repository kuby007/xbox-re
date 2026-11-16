package com.fongmi.android.tv.utils;

/**
 * 按布局可用宽度（dp）分档的自适应规则（纯逻辑，手机端 UI 共用）：
 * - 选集列数：小屏（&lt;360）3 / 常规（360–599）4 / 大屏（600–839）5 / 超大（≥840）6
 * - 站点胶囊列数：&lt;600 时 2 列，≥600（宽屏）3 列
 * - 详情海报：&lt;600 时 92×124dp，≥600 时 108×144dp（约 3:4）
 * 不写死任何参照截图的像素值，只按宽度档位取数。
 */
public final class AdaptiveLayout {

    public static final int WIDTH_SMALL = 360;
    public static final int WIDTH_LARGE = 600;
    public static final int WIDTH_XLARGE = 840;

    private AdaptiveLayout() {
    }

    public static int episodeSpan(int widthDp) {
        if (widthDp <= 0) return 4;
        if (widthDp < WIDTH_SMALL) return 3;
        if (widthDp < WIDTH_LARGE) return 4;
        if (widthDp < WIDTH_XLARGE) return 5;
        return 6;
    }

    public static int siteSpan(int widthDp) {
        if (widthDp <= 0) return 2;
        return widthDp < WIDTH_LARGE ? 2 : 3;
    }

    public static int posterWidth(int widthDp) {
        return widthDp < WIDTH_LARGE ? 92 : 108;
    }

    public static int posterHeight(int widthDp) {
        return widthDp < WIDTH_LARGE ? 124 : 144;
    }
}
