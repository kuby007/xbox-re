package com.fongmi.android.tv.ui.theme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 全局主题目录：只保留主题的身份信息（id / 名称），供选择器与运行时定位使用。
 *
 * <p>配色、度量与动效的真源是编译期静态主题（res/values/theme_colors.xml 的令牌 +
 * theme_global.xml 的 Theme_Global_* 链）。阶段 D-5 起运行时重绘引擎
 * （ThemeStyler / ThemePaint / ThemeMotion）已退役，本类不再保存任何色值副本，
 * 避免同一套配色在多处漂移。
 *
 * <p>2026-11-19 起取消原版主题（原 id=0），只保留 4 套静态主题，默认霜白（id=1）；
 * 已存偏好为 0 的用户由 Setting.getAppTheme() 读时归 1。选择器只显示名称，
 * 不再有描述文案（原 hint 字段已删）。
 */
public final class AppTheme {

    public final int id;
    public final String label;

    private AppTheme(int id, String label) {
        this.id = id;
        this.label = label;
    }

    public static final List<AppTheme> ALL = build();

    public static int count() {
        return ALL.size();
    }

    public static AppTheme of(int id) {
        for (AppTheme theme : ALL) if (theme.id == id) return theme;
        return ALL.get(0);
    }

    public static String[] labels() {
        String[] out = new String[ALL.size()];
        for (int i = 0; i < ALL.size(); i++) out[i] = ALL.get(i).label;
        return out;
    }

    private static List<AppTheme> build() {
        List<AppTheme> list = new ArrayList<>();
        // id 只追加不重排：已迁移用户的偏好值按 id 定位（见 Setting.migrateAppThemeOnce）。
        list.add(new AppTheme(1, "霜白 · 浮雕"));
        list.add(new AppTheme(2, "玻璃 · 紧凑"));
        list.add(new AppTheme(3, "Muse"));
        list.add(new AppTheme(4, "Muse · 深"));
        return Collections.unmodifiableList(list);
    }
}
