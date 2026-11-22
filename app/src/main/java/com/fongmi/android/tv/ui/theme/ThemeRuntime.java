package com.fongmi.android.tv.ui.theme;

import com.fongmi.android.tv.setting.Setting;

/**
 * 全局主题运行时：全局只读当前主题，避免每个 view 都去读一遍偏好。
 */
public final class ThemeRuntime {

    private static int cachedId = Integer.MIN_VALUE;
    private static AppTheme cached = AppTheme.ALL.get(0);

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

    /** 焦点色板下标（P-90）：0 跟随主题，1..4 见 theme_focus.xml。Setting 读时已做白名单校验。 */
    public static int focusPalette() {
        return Setting.getFocusPalette();
    }

    /** 皮肤标记键：主题 id 与色板下标合成，任一变化都触发旧页 recreate（ThemeEngine 已套用标记用）。 */
    public static int skinKey() {
        return id() * 100 + focusPalette();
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
     * 主题-壁纸搭配表（用户 2026-11-19 定）：浅色静态主题（霜白 1 / Muse 3）
     * 配「纯白」，深色静态主题（玻璃 2 / Muse·深 4）配「午夜月影」；
     * 无搭配的主题返回 -1。切主题搭配（pairWallpaper）与设置页「恢复主题
     * 壁纸」（restorePairedWallpaper）共用这一份映射，不许另写硬编码。
     */
    public static int pairedWallpaper(int id) {
        return switch (id) {
            case 1, 3 -> Setting.WALL_PURE_WHITE;
            case 2, 4 -> Setting.WALL_MIDNIGHT_MOON;
            default -> -1;
        };
    }

    /**
     * 切主题时的一次性搭配：仅在内置壁纸模式（wall_type=0）下生效，
     * 自定义图片/GIF/视频壁纸不覆盖。一次性：之后手动换的壁纸一直有效，
     * 直到下一次切主题才再搭配。
     */
    private static void pairWallpaper(int id) {
        if (Setting.getWallType() != 0) return;
        int wall = pairedWallpaper(id);
        if (wall >= 0) Setting.putWall(wall);
    }

    /**
     * 设置页壁纸行「恢复主题壁纸」按钮：强制回到当前主题的搭配壁纸
     * （切回内置壁纸模式）。当前主题无搭配时返回 false，什么都不动。
     */
    public static boolean restorePairedWallpaper() {
        int wall = pairedWallpaper(Setting.getAppTheme());
        if (wall < 0) return false;
        Setting.putWallType(0);
        Setting.putWall(wall);
        return true;
    }
}
