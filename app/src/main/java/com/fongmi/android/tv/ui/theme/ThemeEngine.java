package com.fongmi.android.tv.ui.theme;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.fongmi.android.tv.R;

/**
 * 全局主题引擎：在 Application 层挂钩，一次装好，整个 app（所有 Activity、所有 Fragment、
 * 所有弹窗、所有列表项）都跟着当前主题走。
 *
 * <p>Step 2 起改为编译期静态主题：Activity 在 super.onCreate() 之前用
 * {@link Activity#setTheme(int)} 切到 parent="Theme.App" 的完整链 style，
 * 不再在运行时叠加 parent="" 的裸 overlay —— 那条通道正是
 * {@code Resources$NotFoundException #0x0} 反复出现的结构来源。
 *
 * <p>ThemeStyler 暂留作兜底：业务布局里仍有大量写死 @color/white，
 * 直接删除会造成白底白字。Step 3 全量补齐布局 attr 后再移除。
 * 生命周期回调只负责「主题变更检测 -> recreate」与 contentView 之后的兜底染色，
 * 不再往 content 里插覆盖 View（弹窗重影的根因）。
 */
public final class ThemeEngine {

    /** 编译期静态主题，下标与 AppTheme.id 一致。0 = 不切换（Manifest 的 Theme.App）。 */
    private static final int[] STATIC_THEMES = {
            0,
            R.style.Theme_Global_Frost,
            R.style.Theme_Global_GlassCompact,
            R.style.Theme_Global_Muse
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
        if (id <= 0 || id >= STATIC_THEMES.length) return;
        try {
            activity.setTheme(STATIC_THEMES[id]);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ Activity

    /**
     * 主题豁免名单，一律不套全局主题：
     * 播放页 / 投屏页 / 海阔插件页（播放器内核、字幕、弹幕保持原样）；
     * Lab 系列（自有 Theme.App.Lab 配色是功能性的，套全局主题会洗掉标题对比度）；
     * CrashActivity（崩溃页不能依赖主题代码）。
     * 播放设置页（SettingPlayerActivity）属于设置，不在豁免内，照常跟主题走。
     */
    public static boolean isPlayerScreen(Activity activity) {
        if (activity == null) return false;
        String name = activity.getClass().getName().toLowerCase();
        return name.contains("playback") || name.endsWith("castactivity")
                || name.contains(".hk.") || name.contains("hklist")
                || name.contains(".lab.") || name.endsWith("crashactivity");
    }

    static void onCreated(Activity activity) {
        AppTheme theme = ThemeRuntime.theme();
        if (isPlayerScreen(activity)) {
            clearApplied(activity);
            return;
        }
        if (theme.isDefault()) {
            clearApplied(activity);
            return;
        }
        styleWindow(activity, theme);
        styleContent(activity, theme);
        registerFragments(activity);
    }

    private static void styleWindow(Activity activity, AppTheme theme) {
        try {
            Window window = activity.getWindow();
            View decor = window.getDecorView();
            WindowCompat.getInsetsController(window, decor).setAppearanceLightStatusBars(theme.light);
            WindowCompat.getInsetsController(window, decor).setAppearanceLightNavigationBars(theme.light);
        } catch (Throwable ignored) {
        }
    }

    private static void styleContent(Activity activity, AppTheme theme) {
        if (isPlayerScreen(activity)) return;
        View content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        content.post(() -> {
            if (activity.isFinishing()) return;
            try {
                AppTheme current = ThemeRuntime.theme();
                if (current.isDefault()) return;
                ThemeStyler.styleTree(content, current);
                markApplied(activity, current.id);
                View root = content;
                if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() > 1) {
                    ViewGroup group = (ViewGroup) content;
                    root = group.getChildAt(group.getChildCount() - 1);
                }
                ThemeMotion.enter(root, current);
            } catch (Throwable ignored) {
            }
        });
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

    /** 主题换过但这一页还是旧的 → 重建；没换就补刷一次（新加的视图）。 */
    static void onResumed(Activity activity) {
        if (isPlayerScreen(activity)) return;
        AppTheme theme = ThemeRuntime.theme();
        int applied = appliedOf(activity);
        // 主题改过（含从某套主题切回默认）→ 这一页必须重建，否则会留下上一套的底色
        if (applied != Integer.MIN_VALUE && applied != theme.id) {
            try {
                activity.recreate();
            } catch (Throwable ignored) {
            }
            return;
        }
        if (theme.isDefault()) return;
        View content = activity.findViewById(android.R.id.content);
        if (content != null) ThemeStyler.styleTree(content, theme);
    }

    // ------------------------------------------------------------------ Fragment / 弹窗

    private static void registerFragments(Activity activity) {
        if (!(activity instanceof FragmentActivity)) return;
        FragmentManager manager = ((FragmentActivity) activity).getSupportFragmentManager();
        manager.registerFragmentLifecycleCallbacks(new FragmentManager.FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment fragment, @NonNull View view, @Nullable Bundle saved) {
                AppTheme theme = ThemeRuntime.theme();
                if (theme.isDefault()) return;
                ThemeStyler.styleTree(view, theme);
            }

            @Override
            public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment fragment) {
                AppTheme theme = ThemeRuntime.theme();
                if (theme.isDefault()) return;
                if (fragment instanceof DialogFragment) styleDialog(((DialogFragment) fragment).getDialog(), theme);
                else if (fragment.getView() != null) ThemeStyler.styleTree(fragment.getView(), theme);
            }
        }, true);
    }

    /** 弹窗：普通对话框换底与描边，底部抽屉只处理抽屉本体（不去染整个遮罩层）。 */
    public static void styleDialog(Dialog dialog, AppTheme theme) {
        if (dialog == null || theme == null || theme.isDefault()) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setDimAmount(Color.alpha(theme.scrim) / 255f);
        View decor = window.getDecorView();
        boolean sheet = dialog.getClass().getName().toLowerCase().contains("bottomsheet");
        int panelId = panelId(dialog.getContext(), sheet ? "design_bottom_sheet" : "contentPanel");
        View panel = panelId == 0 ? null : decor.findViewById(panelId);
        if (sheet) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            if (panel != null) panel.setBackground(ThemePaint.sheet(theme));
        } else {
            if (panel != null) panel.setBackground(ThemePaint.dialog(theme));
            else window.setBackgroundDrawable(ThemePaint.dialog(theme));
        }
        decor.post(() -> ThemeStyler.styleTree(decor, ThemeRuntime.theme()));
    }

    private static int panelId(Context context, String name) {
        try {
            return context.getResources().getIdentifier(name, "id", "com.google.android.material");
        } catch (Throwable ignored) {
            return 0;
        }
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

    /** 供外部（设置页预览）取当前页面底色。 */
    public static Drawable pageBackground() {
        return ThemePaint.page(ThemeRuntime.theme());
    }
}
