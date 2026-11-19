package com.fongmi.android.tv.ui.theme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 全局主题目录：只保留主题的身份信息（id / 名称 / 说明），供选择器与运行时定位使用。
 *
 * <p>配色、度量与动效的真源是编译期静态主题（res/values/theme_colors.xml 的令牌 +
 * theme_global.xml 的 Theme_Global_* 链）。阶段 D-5 起运行时重绘引擎
 * （ThemeStyler / ThemePaint / ThemeMotion）已退役，本类不再保存任何色值副本，
 * 避免同一套配色在多处漂移。
 */
public final class AppTheme {

    public static final int DEFAULT = 0;

    public final int id;
    public final String label;
    public final String hint;

    private AppTheme(int id, String label, String hint) {
        this.id = id;
        this.label = label;
        this.hint = hint;
    }

    public boolean isDefault() {
        return id == DEFAULT;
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

    public static String[] hints() {
        String[] out = new String[ALL.size()];
        for (int i = 0; i < ALL.size(); i++) out[i] = ALL.get(i).hint;
        return out;
    }

    private static List<AppTheme> build() {
        List<AppTheme> list = new ArrayList<>();
        // id 只追加不重排：已迁移用户的偏好值按 id 定位（见 Setting.migrateAppThemeOnce）。
        list.add(new AppTheme(DEFAULT, "默认 · 原版", "不动原版配色，功能与观感跟以前完全一致"));
        list.add(new AppTheme(1, "霜白 · 浮雕", "冷白浮雕质感，墨绿点缀，上下双向阴影把控件「托」起来"));
        list.add(new AppTheme(2, "玻璃 · 紧凑", "冷蓝雾面，五列小格，一屏看全集"));
        list.add(new AppTheme(3, "Muse", "暖纸底色、暖墨字、陶土橙点缀，Muse App 同款观感"));
        list.add(new AppTheme(4, "Muse · 深", "暖炭底色、暖灰字、珊瑚橙点缀，Claude 深色同款观感"));
        return Collections.unmodifiableList(list);
    }
}
