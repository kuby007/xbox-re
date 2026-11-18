package com.fongmi.android.tv.ui.skin;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;

import com.fongmi.android.tv.utils.ResUtil;

/**
 * 皮肤绘制工具：所有形状现场用 GradientDrawable 构造，不依赖资源图，
 * 10 套皮肤共用同一套绘制逻辑。统一 dp 入参，不同密度机器上圆角与描边不会跑偏。
 */
public final class SkinPaint {

    private SkinPaint() {
    }

    public static int dp(float value) {
        return ResUtil.dp2px(Math.round(value));
    }

    public static GradientDrawable solid(int color, float cornerDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(color);
        drawable.setCornerRadius(dp(cornerDp));
        return drawable;
    }

    public static GradientDrawable solid(int color, float cornerDp, int strokeColor, float strokeDp) {
        GradientDrawable drawable = solid(color, cornerDp);
        if (strokeDp > 0) drawable.setStroke(dp(strokeDp), strokeColor);
        return drawable;
    }

    public static GradientDrawable gradientV(int top, int bottom, float cornerDp) {
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dp(cornerDp));
        return drawable;
    }

    /** 上圆角、下直角（大封面叠在内容上方时用）。 */
    public static GradientDrawable gradientTop(int top, int bottom, float cornerDp) {
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadii(new float[]{dp(cornerDp), dp(cornerDp), dp(cornerDp), dp(cornerDp), 0, 0, 0, 0});
        return drawable;
    }

    /** 上圆角、下直角（底部抽屉用）。 */
    public static GradientDrawable solidTop(int color, float cornerDp, int strokeColor, float strokeDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(color);
        drawable.setCornerRadii(new float[]{dp(cornerDp), dp(cornerDp), dp(cornerDp), dp(cornerDp), 0, 0, 0, 0});
        if (strokeDp > 0) drawable.setStroke(dp(strokeDp), strokeColor);
        return drawable;
    }

    /** 四态背景：默认 / 焦点 / 按下 / 已激活。选集格子与清晰度 chip 共用。 */
    public static StateListDrawable states(int normal, int normalStroke, float cornerDp,
                                           int focus, int focusStroke,
                                           int active, int activeStroke) {
        StateListDrawable out = new StateListDrawable();
        out.addState(new int[]{android.R.attr.state_pressed}, solid(focus, cornerDp, focusStroke, 1.5f));
        out.addState(new int[]{android.R.attr.state_focused}, solid(focus, cornerDp, focusStroke, 1.5f));
        out.addState(new int[]{android.R.attr.state_activated}, solid(active, cornerDp, activeStroke, 1.5f));
        out.addState(new int[]{android.R.attr.state_selected}, solid(active, cornerDp, activeStroke, 1.5f));
        out.addState(new int[]{}, solid(normal, cornerDp, normalStroke, 1f));
        return out;
    }

    /** 带水波纹的四态背景（站点按钮这类需要点击反馈的控件）。 */
    public static RippleDrawable rippleStates(int normal, int normalStroke, float cornerDp,
                                              int active, int activeStroke, int ripple) {
        StateListDrawable mask = new StateListDrawable();
        mask.addState(new int[]{}, solid(0xFFFFFFFF, cornerDp));
        StateListDrawable content = new StateListDrawable();
        content.addState(new int[]{android.R.attr.state_activated}, solid(active, cornerDp, activeStroke, 1.5f));
        content.addState(new int[]{android.R.attr.state_selected}, solid(active, cornerDp, activeStroke, 1.5f));
        content.addState(new int[]{}, solid(normal, cornerDp, normalStroke, 1f));
        return new RippleDrawable(ColorStateList.valueOf(ripple), content, mask);
    }

    /** 四态文字色。 */
    public static ColorStateList textStates(int normal, int focus, int active) {
        return new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_focused},
                        new int[]{android.R.attr.state_pressed},
                        new int[]{android.R.attr.state_activated},
                        new int[]{android.R.attr.state_selected},
                        new int[]{}
                },
                new int[]{focus, focus, active, active, normal});
    }

    public static int alpha(int color, float ratio) {
        int a = Math.round(((color >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, ratio)));
        return (a << 24) | (color & 0x00FFFFFF);
    }
}
