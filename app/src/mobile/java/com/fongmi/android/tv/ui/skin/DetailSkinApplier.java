package com.fongmi.android.tv.ui.skin;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.LinearLayoutCompat;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.utils.ImgUtil;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.ShapeAppearanceModel;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 详情页皮肤应用层：只摆视图、只改样式，不碰任何业务逻辑与数据。
 *
 * <p>三条原则：
 * 1) 幂等——同一套皮肤重复应用不会叠出多个标题块，换皮肤时把上次挪走的视图放回原位；
 * 2) 不复制文本——标题/站源/演员是原 View 整体搬迁到海报右侧，数据仍写在原 View 上，
 * 不会出现"换了皮肤之后简介不刷新"这种坑；
 * 3) 动效只碰 alpha/translation/scale，跑在渲染线程，不触发布局重排。
 */
public final class DetailSkinApplier {

    private static final String TAG_HEADER = "skin_detail_header";

    private DetailSkinApplier() {
    }

    public static void apply(View root, String posterUrl) {
        if (root == null) return;
        // 选了全局主题就以全局配色为准，这里不再刷自己的颜色（版式仍由 UiSkin 控制）
        if (com.fongmi.android.tv.ui.theme.ThemeRuntime.id() != com.fongmi.android.tv.ui.theme.AppTheme.DEFAULT) return;
        UiSkin skin = SkinRuntime.skin();
        if (skin.id == 0) return;

        View swipe = root.findViewById(R.id.swipeLayout);
        if (swipe != null) swipe.setBackground(SkinPaint.gradientV(skin.pageTop, skin.pageBottom, 0));

        TextView name = root.findViewById(R.id.name);
        TextView remark = root.findViewById(R.id.remark);
        TextView site = root.findViewById(R.id.site);
        TextView director = root.findViewById(R.id.director);
        TextView actor = root.findViewById(R.id.actor);
        TextView content = root.findViewById(R.id.content);
        TextView qualityLabel = root.findViewById(R.id.quality_text);

        style(name, skin.titleColor, skin.titleSize, true);
        style(remark, skin.subColor, skin.subSize, false);
        style(site, skin.subColor, skin.subSize, false);
        style(director, skin.subColor, skin.subSize, false);
        style(actor, skin.subColor, skin.subSize, false);
        style(content, skin.descColor, skin.descSize, false);
        style(qualityLabel, skin.subColor, skin.subSize, false);
        if (content != null) {
            content.setLinkTextColor(skin.accent);
            content.setLineSpacing(SkinPaint.dp(3), 1f);
        }

        View flag = root.findViewById(R.id.flag);
        applySidePadding(flag, skin.padH);

        View poster = applyPoster(root, skin, posterUrl);
        if (skin.light) tintStaticLabels(root, skin);

        animateIn(poster, skin);
        animateIn(flag, skin);
    }

    /** 风格自带的选集列数偏好（0 = 交给自适应算法）。 */
    public static int episodeSpanHint() {
        UiSkin skin = SkinRuntime.skin();
        if (skin.id == 0) return 0;
        return Math.max(0, skin.span);
    }

    /** 选集格子（宫格）。只改外观，高度保持可配置值。 */
    public static void styleTile(TextView view) {
        if (view == null) return;
        if (com.fongmi.android.tv.ui.theme.ThemeRuntime.id() != com.fongmi.android.tv.ui.theme.AppTheme.DEFAULT) return;
        UiSkin skin = SkinRuntime.skin();
        if (skin.id == 0) return;
        int focusBg = SkinPaint.alpha(skin.accent, 0.22f);
        view.setBackground(SkinPaint.states(skin.tileBg, skin.tileStroke, skin.tileCorner,
                focusBg, skin.accent, skin.tileActiveBg, skin.accent));
        view.setTextColor(SkinPaint.textStates(skin.tileText, skin.tileText, skin.tileActiveText));
        view.setTextSize(skin.tileSize);
        setHeight(view, SkinPaint.dp(skin.tileHeight));
    }

    /** 选集横滑 chip / 区间标签。 */
    public static void styleChip(TextView view) {
        if (view == null) return;
        if (com.fongmi.android.tv.ui.theme.ThemeRuntime.id() != com.fongmi.android.tv.ui.theme.AppTheme.DEFAULT) return;
        UiSkin skin = SkinRuntime.skin();
        if (skin.id == 0) return;
        int focusBg = SkinPaint.alpha(skin.accent, 0.22f);
        view.setBackground(SkinPaint.states(skin.chipBg, skin.chipStroke, skin.chipCorner,
                focusBg, skin.accent, skin.chipActiveBg, skin.accent));
        view.setTextColor(SkinPaint.textStates(skin.chipText, skin.chipText, skin.chipActiveText));
        view.setTextSize(skin.chipSize);
        setMinHeight(view, SkinPaint.dp(skin.chipHeight));
    }

    /** 焦点放大：遥控/大屏下焦点必须比"已选中"更显眼。只动 scale，不触发重排。 */
    public static void animateFocus(View view, boolean focused) {
        if (view == null || SkinRuntime.skin().anim == UiSkin.ANIM_NONE) return;
        view.animate().cancel();
        view.animate().scaleX(focused ? 1.06f : 1f).scaleY(focused ? 1.06f : 1f)
                .setDuration(130).setInterpolator(new DecelerateInterpolator()).start();
    }

    private static void style(TextView view, int color, int sizeSp, boolean bold) {
        if (view == null) return;
        view.setTextColor(color);
        view.setTextSize(sizeSp);
        view.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    private static void setHeight(View view, int height) {
        ViewGroup.LayoutParams p = view.getLayoutParams();
        if (p == null || p.height == height) return;
        p.height = height;
        view.setLayoutParams(p);
    }

    private static void setMinHeight(View view, int height) {
        view.setMinimumHeight(height);
    }

    private static void applySidePadding(View view, int padDp) {
        if (view == null) return;
        ViewGroup.LayoutParams p = view.getLayoutParams();
        if (!(p instanceof ViewGroup.MarginLayoutParams)) return;
        ViewGroup.MarginLayoutParams mp = (ViewGroup.MarginLayoutParams) p;
        int pad = SkinPaint.dp(padDp);
        if (mp.getMarginStart() == pad && mp.getMarginEnd() == pad) return;
        mp.setMarginStart(pad);
        mp.setMarginEnd(pad);
        view.setLayoutParams(mp);
    }

    // ------------------------------------------------------------------ 海报区

    private static View applyPoster(View root, UiSkin skin, String posterUrl) {
        View name = root.findViewById(R.id.name);
        if (name == null || !(name.getParent() instanceof ViewGroup)) return null;
        ViewGroup box = (ViewGroup) name.getParent();
        clearHeader(box);
        if (!skin.hasPoster() || TextUtils.isEmpty(posterUrl)) return null;

        Context ctx = root.getContext();
        if (skin.posterMode == UiSkin.POSTER_HERO) {
            LinearLayoutCompat header = new LinearLayoutCompat(ctx);
            header.setOrientation(LinearLayoutCompat.HORIZONTAL);
            header.setTag(TAG_HEADER);
            header.addView(buildHero(ctx, skin, posterUrl), new LinearLayoutCompat.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, SkinPaint.dp(skin.posterH)));
            box.addView(header, 0, new LinearLayoutCompat.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return header;
        }

        int width = skin.posterW > 0 ? skin.posterW : 96;
        int height = skin.posterH > 0 ? skin.posterH : 132;
        LinearLayoutCompat header = new LinearLayoutCompat(ctx);
        header.setOrientation(LinearLayoutCompat.HORIZONTAL);
        header.setGravity(Gravity.TOP);
        header.setTag(TAG_HEADER);

        ShapeableImageView poster = new ShapeableImageView(ctx);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setShapeAppearanceModel(new ShapeAppearanceModel().toBuilder()
                .setAllCorners(CornerFamily.ROUNDED, SkinPaint.dp(skin.tileCorner + 2)).build());
        poster.setStrokeWidth(SkinPaint.dp(1));
        poster.setStrokeColor(ColorStateList.valueOf(SkinPaint.alpha(skin.accent, 0.45f)));
        ImgUtil.loadFade("", posterUrl, poster);
        header.addView(poster, new LinearLayoutCompat.LayoutParams(SkinPaint.dp(width), SkinPaint.dp(height)));

        LinearLayoutCompat right = new LinearLayoutCompat(ctx);
        right.setOrientation(LinearLayoutCompat.VERTICAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayoutCompat.LayoutParams rightParams = new LinearLayoutCompat.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rightParams.setMarginStart(SkinPaint.dp(12));
        header.addView(right, rightParams);

        // 原视图整体搬迁：绑定关系保持不变，数据刷新仍写回原控件
        List<View> moving = new ArrayList<>();
        for (int i = 0; i < box.getChildCount(); i++) {
            View child = box.getChildAt(i);
            if (child != header) moving.add(child);
        }
        for (View child : moving) {
            box.removeView(child);
            right.addView(child);
        }

        LinearLayoutCompat.LayoutParams hlp = new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = SkinPaint.dp(2);
        box.addView(header, 0, hlp);
        return header;
    }

    private static View buildHero(Context ctx, UiSkin skin, String posterUrl) {
        android.widget.FrameLayout frame = new android.widget.FrameLayout(ctx);
        ShapeableImageView poster = new ShapeableImageView(ctx);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setShapeAppearanceModel(new ShapeAppearanceModel().toBuilder()
                .setAllCorners(CornerFamily.ROUNDED, SkinPaint.dp(14)).build());
        ImgUtil.loadFade("", posterUrl, poster);
        frame.addView(poster, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View scrim = new View(ctx);
        scrim.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, SkinPaint.alpha(skin.pageTop, 0.55f), skin.pageTop}));
        frame.addView(scrim, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View bottom = new View(ctx);
        bottom.setBackgroundColor(skin.pageTop);
        android.widget.FrameLayout.LayoutParams bp = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, SkinPaint.dp(8));
        bp.gravity = Gravity.BOTTOM;
        frame.addView(bottom, bp);
        return frame;
    }

    private static void clearHeader(ViewGroup box) {
        View found = box.findViewWithTag(TAG_HEADER);
        if (found == null) return;
        ViewGroup header = (ViewGroup) found;
        ViewGroup right = header.getChildCount() > 1 && header.getChildAt(1) instanceof ViewGroup
                ? (ViewGroup) header.getChildAt(1) : null;
        box.removeView(header);
        if (right == null) return;
        while (right.getChildCount() > 0) {
            View child = right.getChildAt(0);
            right.removeViewAt(0);
            box.addView(child);
        }
    }

    // ------------------------------------------------------------------ 静态标签

    private static void tintStaticLabels(View root, UiSkin skin) {
        View scroll = root.findViewById(R.id.scroll);
        if (!(scroll instanceof ViewGroup) || ((ViewGroup) scroll).getChildCount() == 0) return;
        View content = ((ViewGroup) scroll).getChildAt(0);
        if (!(content instanceof ViewGroup)) return;
        Set<Integer> skip = new LinkedHashSet<>();
        skip.add(R.id.audioStage);
        skip.add(R.id.episode);
        skip.add(R.id.episodeGroup);
        skip.add(R.id.flag);
        skip.add(R.id.quality);
        skip.add(R.id.name);
        skip.add(R.id.remark);
        skip.add(R.id.site);
        skip.add(R.id.director);
        skip.add(R.id.actor);
        skip.add(R.id.content);
        skip.add(R.id.quality_text);
        tintWalk(content, skin, skip, 0);
    }

    private static void tintWalk(View view, UiSkin skin, Set<Integer> skip, int depth) {
        if (view == null || depth > 3) return;
        int id = view.getId();
        if (id != View.NO_ID && skip.contains(id)) return;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) tintWalk(group.getChildAt(i), skin, skip, depth + 1);
        } else if (view instanceof TextView && id == View.NO_ID) {
            ((TextView) view).setTextColor(skin.subColor);
        }
    }

    // ------------------------------------------------------------------ 入场动效

    private static void animateIn(View view, UiSkin skin) {
        if (view == null) return;
        view.animate().cancel();
        view.setTranslationY(0f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        switch (skin.anim) {
            case UiSkin.ANIM_SCALE:
                view.setAlpha(0f);
                view.setScaleX(0.96f);
                view.setScaleY(0.96f);
                view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260)
                        .setInterpolator(new DecelerateInterpolator()).start();
                break;
            case UiSkin.ANIM_RISE:
            case UiSkin.ANIM_STAGGER:
                view.setAlpha(0f);
                view.setTranslationY(SkinPaint.dp(16));
                view.animate().alpha(1f).translationY(0f).setDuration(300)
                        .setInterpolator(new DecelerateInterpolator()).start();
                break;
            case UiSkin.ANIM_FADE:
                view.setAlpha(0f);
                view.animate().alpha(1f).setDuration(220)
                        .setInterpolator(new DecelerateInterpolator()).start();
                break;
            default:
                view.setAlpha(1f);
                break;
        }
    }
}
