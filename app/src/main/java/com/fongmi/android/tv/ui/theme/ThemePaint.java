package com.fongmi.android.tv.ui.theme;

import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.Rect;

import java.util.HashMap;
import java.util.Map;

/**
 * 「立体半透」绘制层：四套主题共用同一套画法，只换颜色。
 *
 * <p>一个面（卡片 / 按钮 / 输入框 / chip / 弹窗）由四层叠出来：
 * <ol>
 *   <li>主体：半透明填充 + 一条半透明外描边（这就是「半透描边」）；</li>
 *   <li>顶部高光：从上往下淡出的白色渐变，模拟受光面；</li>
 *   <li>底部内阴影：从下往上淡出的深色渐变，把面「垫」出厚度；</li>
 *   <li>外投影：交给 View 的 elevation（真正 GPU 阴影），颜色按主题走。</li>
 * </ol>
 * 四层叠在一起才有 3D 感，只上色是出不来的。
 */
public final class ThemePaint {

    private static final Map<String, Drawable> CACHE = new HashMap<>();

    private ThemePaint() {
    }

    private static int dp(float value) {
        return (int) (value * android.content.res.Resources.getSystem().getDisplayMetrics().density + 0.5f);
    }

    /** 缓存键：同一套主题的同一个面只画一次，列表滚动不会反复分配。 */
    private static String key(AppTheme t, Object... parts) {
        StringBuilder sb = new StringBuilder(32).append(t.id);
        for (Object part : parts) sb.append(':').append(part);
        return sb.toString();
    }

    private static Drawable cached(String key, Drawable value) {
        Drawable old = CACHE.get(key);
        if (old != null) return old;
        CACHE.put(key, value);
        return value;
    }

    public static void clearCache() {
        CACHE.clear();
    }

    // ------------------------------------------------------------------ 页面

    /** 整页底：垂直渐变（明暗主调）+ 顶部一团主题色辉光 + 一片副色辉光。 */
    public static Drawable page(AppTheme t) {
        if (t.isDefault()) return null;
        Drawable old = CACHE.get(key(t, "page"));
        if (old != null) return old;

        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{t.bgTop, t.bgBottom});
        base.setShape(GradientDrawable.RECTANGLE);

        GradientDrawable glow = radial(t.glow, 0.5f, 0.04f, 420);
        GradientDrawable glow2 = radial(t.glowSecondary, 0.94f, 0.30f, 340);

        LayerDrawable out = new LayerDrawable(new Drawable[]{base, glow, glow2});
        CACHE.put(key(t, "page"), out);
        return out;
    }

    private static GradientDrawable radial(int color, float cx, float cy, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientRadius(dp(radiusDp));
        g.setGradientCenter(cx, cy);
        g.setColors(new int[]{color, color & 0x00FFFFFF});
        return g;
    }

    // ------------------------------------------------------------------ 面

    /** 立体半透面：填充 + 外描边 + 顶部高光 + 底部内阴影。 */
    public static Drawable surface(AppTheme t, float corner, int fill, int stroke, float strokeDp, boolean depth) {
        if (t.isDefault()) return null;
        String k = key(t, "sf", corner, fill, stroke, strokeDp, depth);
        Drawable old = CACHE.get(k);
        if (old != null) return old;

        GradientDrawable body = new GradientDrawable();
        body.setShape(GradientDrawable.RECTANGLE);
        body.setColor(fill);
        body.setCornerRadius(dp(corner));
        if (strokeDp > 0 && (stroke >>> 24) != 0) body.setStroke(dp(strokeDp), stroke);

        if (!depth) {
            CACHE.put(k, body);
            return body;
        }

        GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(t.strokeInner & 0x00FFFFFF) | 0x66000000, t.strokeInner & 0x00FFFFFF});
        top.setShape(GradientDrawable.RECTANGLE);
        top.setCornerRadius(dp(Math.max(0, corner - 1)));

        GradientDrawable bottom = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{(t.strokeShade & 0x00FFFFFF) | 0x44000000, t.strokeShade & 0x00FFFFFF});
        bottom.setShape(GradientDrawable.RECTANGLE);
        bottom.setCornerRadius(dp(Math.max(0, corner - 1)));

        LayerDrawable out = new LayerDrawable(new Drawable[]{body, top, bottom});
        out.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        out.setLayerInset(2, dp(1), dp(1), dp(1), dp(1));
        CACHE.put(k, out);
        return out;
    }

    /** 卡片 / 宫格 / 分组容器。 */
    public static Drawable card(AppTheme t) {
        return surface(t, t.cornerCard, t.surface, t.strokeOuter, t.strokeDp, true);
    }

    /** 次级面（列表行、内嵌区块）。 */
    public static Drawable row(AppTheme t) {
        return surface(t, t.cornerChip + 2, t.surfaceAlt, (t.strokeOuter & 0x00FFFFFF) | 0x29000000, 1f, true);
    }

    /** 弹窗面。 */
    public static Drawable dialog(AppTheme t) {
        return surface(t, t.cornerCard + 4, t.dialogBg, t.dialogStroke, t.strokeDp, true);
    }

    /** 底部抽屉面：上圆角、下直角，贴着屏幕底边。 */
    public static Drawable sheet(AppTheme t) {
        if (t.isDefault()) return null;
        String k = key(t, "sheet");
        Drawable old = CACHE.get(k);
        if (old != null) return old;

        GradientDrawable body = new GradientDrawable();
        body.setShape(GradientDrawable.RECTANGLE);
        body.setColor(t.dialogBg);
        body.setCornerRadii(new float[]{
                dp(t.cornerCard + 6), dp(t.cornerCard + 6), dp(t.cornerCard + 6), dp(t.cornerCard + 6),
                0, 0, 0, 0});
        body.setStroke(dp(t.strokeDp), t.dialogStroke);

        GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{t.strokeInner & 0x00FFFFFF, 0x00000000});
        top.setShape(GradientDrawable.RECTANGLE);
        top.setCornerRadii(new float[]{
                dp(t.cornerCard + 6), dp(t.cornerCard + 6), dp(t.cornerCard + 6), dp(t.cornerCard + 6),
                0, 0, 0, 0});

        LayerDrawable out = new LayerDrawable(new Drawable[]{body, top});
        out.setLayerInset(1, dp(1), dp(1), dp(1), 0);
        CACHE.put(k, out);
        return out;
    }

    /** 输入框：外描边 + 内凹（顶部深、底部亮），真正的「刻进去」效果。 */
    public static Drawable input(AppTheme t) {
        if (t.isDefault()) return null;
        String k = key(t, "input");
        Drawable old = CACHE.get(k);
        if (old != null) return old;

        GradientDrawable body = new GradientDrawable();
        body.setShape(GradientDrawable.RECTANGLE);
        body.setColor(t.inputBg);
        body.setCornerRadius(dp(t.cornerInput));
        body.setStroke(dp(1f), t.inputStroke);

        GradientDrawable inner = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x22000000, 0x00000000});
        inner.setShape(GradientDrawable.RECTANGLE);
        inner.setCornerRadius(dp(t.cornerInput));

        LayerDrawable out = new LayerDrawable(new Drawable[]{body, inner});
        out.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        CACHE.put(k, out);
        return out;
    }

    // ------------------------------------------------------------------ 按钮

    /** 主按钮（有底色）：渐变 + 高光 + 按下压暗。 */
    public static Drawable buttonPrimary(AppTheme t) {
        if (t.isDefault()) return null;
        String k = key(t, "btnP");
        Drawable old = CACHE.get(k);
        if (old != null) return old;

        StateListDrawable out = new StateListDrawable();
        out.addState(new int[]{android.R.attr.state_pressed}, gradient(t.btnPrimary2, t.btnPrimary1, t.cornerBtn, t.strokeInner, 0x66));
        out.addState(new int[]{android.R.attr.state_focused}, gradient(t.btnPrimary1, t.btnPrimary2, t.cornerBtn, t.strokeInner, 0xE6));
        out.addState(new int[]{}, gradient(t.btnPrimary1, t.btnPrimary2, t.cornerBtn, (t.strokeInner & 0x00FFFFFF) | 0x59000000, 0x66));
        CACHE.put(k, out);
        return out;
    }

    /** 次按钮（描边）：半透面 + 半透描边。 */
    public static Drawable buttonSecondary(AppTheme t) {
        if (t.isDefault()) return null;
        String k = key(t, "btnS");
        Drawable old = CACHE.get(k);
        if (old != null) return old;

        StateListDrawable out = new StateListDrawable();
        GradientDrawable pressed = flat(t.btnSecondStroke & 0x00FFFFFF | 0x33000000, t.cornerBtn, t.btnSecondStroke, 1.4f);
        out.addState(new int[]{android.R.attr.state_pressed}, pressed);
        out.addState(new int[]{android.R.attr.state_focused}, flat(t.btnSecondBg, t.cornerBtn, t.accent, 1.4f));
        out.addState(new int[]{}, flat(t.btnSecondBg, t.cornerBtn, t.btnSecondStroke, 1f));
        CACHE.put(k, out);
        return out;
    }

    private static GradientDrawable gradient(int top, int bottom, float corner, int stroke, int strokeAlpha) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(dp(corner));
        g.setStroke(dp(1f), (stroke & 0x00FFFFFF) | (strokeAlpha << 24));
        return g;
    }

    private static GradientDrawable flat(int fill, float corner, int stroke, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(dp(corner));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    /** 主按钮文字色（含禁用态）。 */
    public static ColorStateList buttonPrimaryText(AppTheme t) {
        return new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{(t.btnPrimaryText & 0x00FFFFFF) | 0x80000000, t.btnPrimaryText});
    }

    public static ColorStateList buttonSecondaryText(AppTheme t) {
        return new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{(t.btnSecondText & 0x00FFFFFF) | 0x80000000, t.btnSecondText});
    }

    // ------------------------------------------------------------------ chip

    /** 筛选 / 分类 chip：默认半透面，选中（selected / activated）走强调色。 */
    public static Drawable chip(AppTheme t) {
        if (t.isDefault()) return null;
        String k = key(t, "chip");
        Drawable old = CACHE.get(k);
        if (old != null) return old;

        StateListDrawable out = new StateListDrawable();
        out.addState(new int[]{android.R.attr.state_pressed}, flat(t.chipActiveBg, t.cornerChip, t.chipActiveBg, 0f));
        out.addState(new int[]{android.R.attr.state_focused}, flat(t.chipBg, t.cornerChip, t.accent, 1.6f));
        out.addState(new int[]{android.R.attr.state_selected}, flat(t.chipActiveBg, t.cornerChip, t.chipActiveBg, 0f));
        out.addState(new int[]{android.R.attr.state_activated}, flat(t.chipActiveBg, t.cornerChip, t.chipActiveBg, 0f));
        out.addState(new int[]{}, flat(t.chipBg, t.cornerChip, t.chipStroke, 1f));
        CACHE.put(k, out);
        return out;
    }

    public static ColorStateList chipText(AppTheme t) {
        return new ColorStateList(new int[][]{
                new int[]{android.R.attr.state_selected},
                new int[]{android.R.attr.state_activated},
                new int[]{android.R.attr.state_pressed},
                new int[]{}},
                new int[]{t.chipActiveText, t.chipActiveText, t.chipActiveText, t.chipText});
    }

    // ------------------------------------------------------------------ 其它

    /** 导航栏 / 底栏底：半透面 + 顶部一条描边（贴边玻璃感）。 */
    public static Drawable bar(AppTheme t, boolean topStroke) {
        if (t.isDefault()) return null;
        String k = key(t, "bar", topStroke);
        Drawable old = CACHE.get(k);
        if (old != null) return old;

        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{topStroke ? t.surfaceStrong : t.surfaceAlt, t.surfaceAlt});
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(0);
        if (topStroke) g.setStroke(dp(1f), t.strokeOuter);
        CACHE.put(k, g);
        return g;
    }

    /** 分隔线。 */
    public static Drawable divider(AppTheme t) {
        if (t.isDefault()) return null;
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(t.divider);
        return g;
    }

    /** 带主题水波纹的可点击面。 */
    public static Drawable ripple(AppTheme t, Drawable content) {
        if (t.isDefault() || content == null) return content;
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf((t.accent & 0x00FFFFFF) | 0x33000000), content, null);
        return ripple;
    }

    /** 复制原 drawable 的内边距，换底不换排版。 */
    public static void copyPadding(Drawable from, Drawable to) {
        if (from == null || to == null) return;
        Rect rect = new Rect();
        from.getPadding(rect);
        if (rect.left == 0 && rect.top == 0 && rect.right == 0 && rect.bottom == 0) return;
        if (to instanceof GradientDrawable) {
            ((GradientDrawable) to).setPadding(rect.left, rect.top, rect.right, rect.bottom);
        } else if (to instanceof LayerDrawable) {
            ((LayerDrawable) to).setPadding(rect.left, rect.top, rect.right, rect.bottom);
        }
    }

    /** 取原底色的填充色（拿不到就返回 0）。 */
    public static int fillOf(Drawable drawable) {
        if (drawable instanceof ColorDrawable) return ((ColorDrawable) drawable).getColor();
        if (drawable instanceof GradientDrawable) {
            try {
                ColorStateList colors = ((GradientDrawable) drawable).getColor();
                if (colors != null) return colors.getDefaultColor();
            } catch (Throwable ignored) {
            }
        }
        if (drawable instanceof RippleDrawable) {
            RippleDrawable ripple = (RippleDrawable) drawable;
            if (ripple.getNumberOfLayers() > 0) {
                for (int i = 0; i < ripple.getNumberOfLayers(); i++) {
                    int color = fillOf(ripple.getDrawable(i));
                    if (color != 0) return color;
                }
            }
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layer = (LayerDrawable) drawable;
            for (int i = 0; i < layer.getNumberOfLayers(); i++) {
                int color = fillOf(layer.getDrawable(i));
                if (color != 0) return color;
            }
        }
        if (drawable instanceof StateListDrawable) {
            // StateListDrawable 拿不到当前状态的子 drawable，直接跳过（调用方会退回主题面色）
            return 0;
        }
        return 0;
    }
}
