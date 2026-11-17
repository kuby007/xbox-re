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
        ThemePaint.clearCache();
        invalidate();
    }
}
