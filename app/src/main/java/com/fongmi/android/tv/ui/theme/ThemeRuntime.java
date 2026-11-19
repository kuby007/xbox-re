package com.fongmi.android.tv.ui.theme;

import com.fongmi.android.tv.setting.Setting;

/**
 * 全局主题运行时：全局只读当前主题，避免每个 view 都去读一遍偏好。
 */
public final class ThemeRuntime {

    private static int cachedId = Integer.MIN_VALUE;
    private static AppTheme cached = AppTheme.ALL.get(AppTheme.DEFAULT);

    private ThemeRuntime() {
    }

    public static AppTheme theme() {
        int id = Setting.getAppTheme();
        if (id != cachedId) {
            cachedId = id;
            cached = AppTheme.of(id);
        }
        return cached;
    }

    public static int id() {
        return theme().id;
    }

    public static void invalidate() {
        cachedId = Integer.MIN_VALUE;
    }

    public static void select(int id) {
        Setting.putAppTheme(id);
        pairWallpaper(id);
        invalidate();
    }

    /**
     * 主题-壁纸搭配（用户 2026-11-19 定）：切到浅色静态主题自动配「纯白」壁纸，
     * 深色静态主题自动配「午夜月影」。仅在内置壁纸模式（wall_type=0）下生效，
     * 自定义图片/GIF/视频壁纸不覆盖；默认主题无固定明暗，不搭配。
     * 一次性搭配：之后手动换的壁纸一直有效，直到下一次切主题才再搭配。
     */
    private static void pairWallpaper(int id) {
        if (Setting.getWallType() != 0) return;
        switch (id) {
            case 1, 3 -> Setting.putWall(Setting.WALL_PURE_WHITE);
            case 2, 4 -> Setting.putWall(Setting.WALL_MIDNIGHT_MOON);
            default -> {
            }
        }
    }
}
