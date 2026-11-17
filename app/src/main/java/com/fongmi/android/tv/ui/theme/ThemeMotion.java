package com.fongmi.android.tv.ui.theme;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import com.fongmi.android.tv.R;

/**
 * 主题动效：三件套，全部只动 transform / alpha / elevation，不触发重新布局，
 * 列表滚动和低端盒子上也不会掉帧。
 *
 * <ol>
 *   <li>按下 / 聚焦的微缩放（StateListAnimator，不改任何监听器，不和业务抢事件）；</li>
 *   <li>入场：内容区子元素错峰淡入上浮；</li>
 *   <li>焦点抬升：TV 遥控器走到哪个控件，哪个控件浮起来多一点。</li>
 * </ol>
 */
public final class ThemeMotion {

    private static final PathInterpolator EASE_OUT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);

    private ThemeMotion() {
    }

    private static int dp(float value) {
        return (int) (value * android.content.res.Resources.getSystem().getDisplayMetrics().density + 0.5f);
    }

    /** 给可点击 / 可聚焦控件挂上按下与聚焦的微缩放。 */
    public static void attach(View view, AppTheme theme) {
        if (theme.isDefault() || view == null) return;
        if (!view.isClickable() && !view.isFocusable()) return;
        if (view.getTag(R.id.tag_theme_motion) != null) return;
        view.setTag(R.id.tag_theme_motion, theme.id);
        try {
            float baseElevation = view.getElevation();
            StateListAnimator animator = new StateListAnimator();
            animator.addState(new int[]{android.R.attr.state_pressed}, motion(view, theme.pressScale, theme.pressScale, baseElevation));
            animator.addState(new int[]{android.R.attr.state_focused}, motion(view, theme.focusScale, theme.focusScale, baseElevation + dp(4)));
            animator.addState(new int[]{}, motion(view, 1f, 1f, baseElevation));
            view.setStateListAnimator(animator);
        } catch (Throwable ignored) {
            // 个别控件（自定义 View 自己管状态）挂不上就跳过，绝不因此影响功能。
        }
    }

    private static ObjectAnimator motion(View view, float scaleX, float scaleY, float elevation) {
        ObjectAnimator animator = ObjectAnimator.ofPropertyValuesHolder(view,
                PropertyValuesHolder.ofFloat(View.SCALE_X, scaleX),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, scaleY),
                PropertyValuesHolder.ofFloat("elevation", elevation));
        animator.setDuration(150);
        animator.setInterpolator(EASE_OUT);
        return animator;
    }

    /** 内容区入场：子元素错峰淡入上浮。 */
    public static void enter(View root, AppTheme theme) {
        if (theme.isDefault() || theme.enter == AppTheme.ENTER_NONE || root == null) return;
        if (!(root instanceof ViewGroup)) {
            enterOne(root, 0, theme);
            return;
        }
        ViewGroup group = (ViewGroup) root;
        int count = Math.min(group.getChildCount(), 16);
        int step = theme.enter == AppTheme.ENTER_STAGGER ? 34 : 22;
        for (int i = 0; i < count; i++) enterOne(group.getChildAt(i), i * step, theme);
    }

    /** 列表项入场（只淡入，不做位移，滚动时不拖影）。 */
    public static void enterItem(View view, AppTheme theme) {
        if (theme.isDefault() || view == null) return;
        if (view.getTag(R.id.tag_theme_enter) != null) return;
        view.setTag(R.id.tag_theme_enter, Boolean.TRUE);
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(200).setInterpolator(EASE_OUT).start();
    }

    private static void enterOne(View view, int delay, AppTheme theme) {
        if (view == null || view.getVisibility() != View.VISIBLE) return;
        if (view.getTag(R.id.tag_theme_enter) != null) return;
        view.setTag(R.id.tag_theme_enter, Boolean.TRUE);
        if (view instanceof ViewGroup && ((ViewGroup) view).getChildCount() > 40) {
            // 大容器（列表 / 强控件）只淡入，避免整块位移造成「跳动」。
            view.setAlpha(0f);
            view.animate().alpha(1f).setStartDelay(delay).setDuration(240).setInterpolator(EASE_OUT).start();
            return;
        }
        switch (theme.enter) {
            case AppTheme.ENTER_SCALE:
                view.setAlpha(0f);
                view.setScaleX(0.965f);
                view.setScaleY(0.965f);
                view.animate().alpha(1f).scaleX(1f).scaleY(1f)
                        .setStartDelay(delay).setDuration(260).setInterpolator(EASE_OUT).start();
                break;
            case AppTheme.ENTER_STAGGER:
            case AppTheme.ENTER_RISE:
            default:
                view.setAlpha(0f);
                view.setTranslationY(dp(10));
                view.animate().alpha(1f).translationY(0f)
                        .setStartDelay(delay).setDuration(260).setInterpolator(EASE_OUT).start();
                break;
        }
    }

    /** 页面级：入场结束后把临时属性清干净，避免复用视图残留。 */
    public static void reset(View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            view.animate().cancel();
        }
        view.setAlpha(1f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setTranslationY(0f);
    }

    /** 缓慢呼吸的辉光（给强调元素用，幅度极小，不刺眼）。 */
    public static void breathe(View view, float min, float max) {
        ObjectAnimator animator = ObjectAnimator.ofFloat(view, View.ALPHA, min, max);
        animator.setDuration(2600);
        animator.setRepeatMode(ValueAnimator.REVERSE);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(EASE_OUT);
        animator.start();
    }
}
