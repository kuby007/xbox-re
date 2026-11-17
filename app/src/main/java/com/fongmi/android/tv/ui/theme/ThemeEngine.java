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
 * <p>为什么不逐个页面改：这个工程 54 个 Activity、200 多个布局、40 多个弹窗，
 * 逐个改既漏又容易改坏原有交互。这里做两件事就够了：
 * <ol>
 *   <li>给 Activity 主题叠一层 ThemeOverlay（Material 组件、系统弹窗、BottomSheet 自动跟着变）；</li>
 *   <li>内容视图建好后按角色刷一遍（{@link ThemeStyler}），列表项在挂到窗口时再刷。</li>
 * </ol>
 * 换主题时当前页 recreate，其它页回到前台时自动重刷，不需要重启 app。
 */
public final class ThemeEngine {

    private static final int[] OVERLAYS = {
            0,
            R.style.ThemeOverlay_Zaka_GlassLight,
            R.style.ThemeOverlay_Zaka_Emboss,
            R.style.ThemeOverlay_Zaka_GlassDeep,
            R.style.ThemeOverlay_Zaka_NeonNight
    };

    private static boolean installed;

    private ThemeEngine() {
    }

    public static void install(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Callbacks());
    }

    /** Activity 起步时（setContentView 之前）调用，让这一页的 Material 组件按主题初始化。 */
    public static void applyTheme(Context context) {
        AppTheme theme = ThemeRuntime.theme();
        if (theme.isDefault()) return;
        try {
            if (theme.id < OVERLAYS.length && OVERLAYS[theme.id] != 0) context.getTheme().applyStyle(OVERLAYS[theme.id], true);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ Activity

    /** 播放页 / 播放插件（播放器内核、字幕、弹幕）一律不套主题，保持原样。 */
    public static boolean isPlayerScreen(Activity activity) {
        if (activity == null) return false;
        String name = activity.getClass().getName().toLowerCase();
        // 只排除真正在播的页面：播放页 / 投屏页 / 海阔插件页。
        // 播放设置页（SettingPlayerActivity）属于设置，照常跟主题走。
        return name.contains("playback") || name.endsWith("castactivity")
                || name.contains(".hk.") || name.contains("hklist");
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
        applyTheme(activity);
        styleWindow(activity, theme);
        styleContent(activity, theme);
        registerFragments(activity);
    }

    private static void styleWindow(Activity activity, AppTheme theme) {
        try {
            Window window = activity.getWindow();
            window.setBackgroundDrawable(ThemePaint.page(theme));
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
                overlayWall(activity, content, current);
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

    /**
     * 内容区底下有一层自定义壁纸（CustomWallView）。整页渐变压在它上面、留一点透明度，
     * 用户自己的壁纸还在，只是被主题染成同一个调子——这就是「半透」的来源之一。
     */
    private static void overlayWall(Activity activity, View content, AppTheme theme) {
        if (!(content instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) content;
        View existing = group.findViewWithTag(R.id.tag_theme_overlay);
        if (existing != null) {
            existing.setBackground(ThemePaint.page(theme));
            return;
        }
        View wall = group.getChildCount() > 0 ? group.getChildAt(0) : null;
        if (wall == null || !wall.getClass().getName().contains("CustomWallView")) return;
        View overlay = new View(activity);
        overlay.setTag(R.id.tag_theme_overlay, theme.id);
        overlay.setBackground(ThemePaint.page(theme));
        overlay.setClickable(false);
        overlay.setFocusable(false);
        try {
            group.addView(overlay, 1, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (Throwable ignored) {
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
