package com.fongmi.android.tv.ui.theme;

import android.app.Activity;
import android.content.Context;
import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fongmi.android.tv.R;

/**
 * 全局主题引擎（静态版）：只做三件事——
 * 1) Activity 起步时（super.onCreate 之前）用 {@link Activity#setTheme(int)}
 *    切到编译期静态主题（parent="Theme.App" 完整链）；
 * 2) 主题变更后，旧页面回前台时按「已套用主题 id」标记检测并 recreate；
 * 3) 给弹窗提供跟随主题的 dialog 主题（{@link #dialogThemeRes()}）。
 *
 * <p>阶段 D-5 起运行时重绘（ThemeStyler / ThemePaint / ThemeMotion）已退役：
 * 所有界面的颜色都由布局 attr 与静态主题在编译期决定，本类不再遍历视图树染色，
 * 也不再往 content 里插覆盖 View（弹窗重影的根因）。状态栏明暗由各静态主题的
 * windowLightStatusBar 自带，不再运行时设置。
 */
public final class ThemeEngine {

    /** 编译期静态主题，下标与 AppTheme.id 一致。0 号槽位已随原版主题取消，仅作兜底指向霜白。 */
    private static final int[] STATIC_THEMES = {
            R.style.Theme_Global_Frost,
            R.style.Theme_Global_Frost,
            R.style.Theme_Global_GlassCompact,
            R.style.Theme_Global_Muse,
            R.style.Theme_Global_MuseDark
    };

    /**
     * 焦点色板 overlay（P-90），下标与 Setting.getFocusPalette 一致：0 跟随主题（不叠加），
     * 1 海蓝 / 2 琥珀 / 3 葡萄紫 / 4 玫瑰。overlay 只重定义焦点组 attr（theme_focus.xml，
     * 门禁白名单），在静态主题之上叠加——底色组与蒙版不受影响，切换只需 recreate。
     */
    private static final int[] FOCUS_OVERLAYS = {
            0,
            R.style.ThemeOverlay_WebHTV_Focus_Ocean,
            R.style.ThemeOverlay_WebHTV_Focus_Amber,
            R.style.ThemeOverlay_WebHTV_Focus_Grape,
            R.style.ThemeOverlay_WebHTV_Focus_Rose
    };

    private static boolean installed;

    private ThemeEngine() {
    }

    public static void install(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Callbacks());
    }

    /**
     * Activity 起步时（super.onCreate 之前）切换编译期静态主题。
     * 播放器页面保持 Manifest 的 Theme.App，不参与换肤（用户确认豁免）。
     */
    public static void applyTheme(Activity activity) {
        if (activity == null || isPlayerScreen(activity)) return;
        int id = ThemeRuntime.id();
        if (id < 1 || id >= STATIC_THEMES.length) id = 1;
        try {
            activity.setTheme(STATIC_THEMES[id]);
            int palette = ThemeRuntime.focusPalette();
            if (palette >= 1 && palette < FOCUS_OVERLAYS.length) {
                activity.getTheme().applyStyle(FOCUS_OVERLAYS[palette], true);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 主题豁免名单，一律不套全局主题：
     * 播放页 / 投屏页 / 海阔插件页（播放器内核、字幕、弹幕保持原样）；
     * Lab 系列已按用户 2026-11-20 决定收编全局主题（其弹窗/视图的 attr 都要在宿主
     * Activity 的主题上解析，页面不跟主题就会出现浅底白字），不在豁免内；
     * CrashActivity（崩溃页不能依赖主题代码）。
     * 播放设置页（SettingPlayerActivity）属于设置，不在豁免内，照常跟主题走。
     */
    public static boolean isPlayerScreen(Activity activity) {
        if (activity == null) return false;
        String name = activity.getClass().getName().toLowerCase();
        return name.contains("playback") || name.endsWith("castactivity")
                || name.contains(".hk.") || name.contains("hklist")
                || name.endsWith("crashactivity");
    }

    // ------------------------------------------------------------------ 已套用标记

    static void onCreated(Activity activity) {
        if (isPlayerScreen(activity)) {
            clearApplied(activity);
            return;
        }
        markApplied(activity, ThemeRuntime.skinKey());
    }

    /** 主题或焦点色板换过（含切回默认）但这一页还是旧皮肤建的 → 重建，让静态主题与色板重新套用。 */
    static void onResumed(Activity activity) {
        if (isPlayerScreen(activity)) return;
        int applied = appliedOf(activity);
        if (applied != Integer.MIN_VALUE && applied != ThemeRuntime.skinKey()) {
            try {
                activity.recreate();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void markApplied(Activity activity, int id) {
        try {
            activity.getWindow().getDecorView().setTag(R.id.tag_theme_skin, id);
        } catch (Throwable ignored) {
        }
    }

    private static void clearApplied(Activity activity) {
        try {
            activity.getWindow().getDecorView().setTag(R.id.tag_theme_skin, null);
        } catch (Throwable ignored) {
        }
    }

    private static int appliedOf(Activity activity) {
        Object tag = activity.getWindow().getDecorView().getTag(R.id.tag_theme_skin);
        return tag instanceof Integer ? (Integer) tag : Integer.MIN_VALUE;
    }

    // ------------------------------------------------------------------ 弹窗

    /**
     * 弹窗主题（阶段 D-1 起弹窗静态跟随主题，不运行时重绘）：
     * 默认主题 → 既有浅色弹窗 Theme.WebHTV.LightDialog（观感不变）；
     * 全局静态主题 → 该主题对应的弹窗主题（面板/文字由主题 attr 决定）。
     * 播放器等豁免界面不走这里（见 LightDialog 的豁免处理）。
     */
    public static int dialogThemeRes() {
        switch (ThemeRuntime.id()) {
            case 1:
                return R.style.Theme_WebHTV_Dialog_Frost;
            case 2:
                return R.style.Theme_WebHTV_Dialog_Glass;
            case 3:
                return R.style.Theme_WebHTV_Dialog_Muse;
            case 4:
                return R.style.Theme_WebHTV_Dialog_MuseDark;
            default:
                return R.style.Theme_WebHTV_Dialog_Frost;
        }
    }

    /**
     * 弹窗 overlay（阶段 F-5）：与 {@link #dialogThemeRes()} 平行，供
     * MaterialAlertDialogBuilder 的 themeResId 使用。默认主题仍返回既有
     * ThemeOverlay.WebHTV.LightDialog（观感不变），静态主题返回各自同构的 overlay，
     * 不再有弹窗把浅色 overlay 写死、与主题面板分家的问题。
     */
    public static int dialogOverlayRes() {
        switch (ThemeRuntime.id()) {
            case 1:
                return R.style.ThemeOverlay_WebHTV_Dialog_Frost;
            case 2:
                return R.style.ThemeOverlay_WebHTV_Dialog_Glass;
            case 3:
                return R.style.ThemeOverlay_WebHTV_Dialog_Muse;
            case 4:
                return R.style.ThemeOverlay_WebHTV_Dialog_MuseDark;
            default:
                return R.style.ThemeOverlay_WebHTV_Dialog_Frost;
        }
    }

    /** 工具栏溢出弹窗的文字色令牌（与 theme_global 各主题的 ZakaPopupText 口径一致），供菜单图标 tint 使用。 */
    public static int popupTextColorRes() {
        switch (ThemeRuntime.id()) {
            case 2:
                return R.color.zk3_popup_text;
            case 4:
                return R.color.zkmd_popup_text;
            case 1:
            case 3:
            default:
                return R.color.zk2_popup_text;
        }
    }

    /**
     * 共享取色（归集一期）：按给定上下文的主题解析 M3 角色 attr。
     * 手搭弹窗/代码建 UI 统一走这里，不再各文件自带一份 mc() 助手；
     * 语义状态色不在此处，见 values/theme_status_colors.xml。
     */
    public static int color(Context context, int attr, int fallback) {
        return com.google.android.material.color.MaterialColors.getColor(context, attr, fallback);
    }

    /** 换主题：把当前页重建，其它页回前台自己就换。 */
    public static void applyNow(Activity activity) {
        if (activity == null) return;
        try {
            activity.recreate();
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ 生命周期

    private static final class Callbacks implements Application.ActivityLifecycleCallbacks {

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            onCreated(activity);
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
            ThemeEngine.onResumed(activity);
        }

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
        }

        @Override
        public void onActivityPaused(@NonNull Activity activity) {
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
        }

        @Override
        public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
        }

        @Override
        public void onActivityDestroyed(@NonNull Activity activity) {
        }
    }
}
