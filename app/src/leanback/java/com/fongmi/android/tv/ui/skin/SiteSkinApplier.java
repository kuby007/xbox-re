package com.fongmi.android.tv.ui.skin;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.AdapterSiteBinding;
import com.fongmi.android.tv.databinding.DialogSiteBinding;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.textview.MaterialTextView;

/**
 * TV（leanback）版站点切换皮肤。
 *
 * <p>与手机版共用同一套风格令牌（{@link UiSkin}）和同一份选择结果（{@link SkinRuntime}），
 * 只是 TV 的列表项是 {@link MaterialTextView} 而不是按钮，圆角靠背景 drawable 实现。
 * 窗口形态、配色、站点的筛选 / 排序 / 多选逻辑全部保持原样。
 */
public final class SiteSkinApplier {

    private SiteSkinApplier() {
    }

    public static void apply(Window window, DialogSiteBinding binding) {
        if (window == null || binding == null) return;
        UiSkin skin = SkinRuntime.siteSkin();
        if (skin.id == 0) return;
        Context ctx = binding.getRoot().getContext();

        binding.getRoot().setBackground(panel(skin));
        binding.keyword.setTextColor(skin.siteItemText);
        binding.keyword.setHintTextColor(SkinPaint.alpha(skin.siteItemText, 0.6f));
        binding.keyword.setBackground(round(skin.siteItemBg, skin.siteCorner, skin.siteItemStroke));

        WindowManager.LayoutParams params = window.getAttributes();
        params.dimAmount = 0.46f;
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setWindowAnimations(animOf(skin));
        window.getDecorView().setPadding(0, 0, 0, 0);

        int screenW = ResUtil.getScreenWidth(ctx);
        int screenH = ResUtil.getScreenHeight(ctx);
        switch (skin.siteMode) {
            case UiSkin.SITE_CENTER:
                params.gravity = Gravity.CENTER;
                params.width = Math.max(ResUtil.dp2px(320), Math.min(Math.round(screenW * 0.62f), ResUtil.dp2px(720)));
                params.height = WindowManager.LayoutParams.WRAP_CONTENT;
                break;
            case UiSkin.SITE_SIDE:
            case UiSkin.SITE_SIDE_LEFT:
                params.gravity = (skin.siteMode == UiSkin.SITE_SIDE ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL;
                params.width = Math.max(ResUtil.dp2px(320), Math.min(Math.round(screenW * 0.46f), ResUtil.dp2px(560)));
                params.height = WindowManager.LayoutParams.MATCH_PARENT;
                break;
            case UiSkin.SITE_SHEET_FULL:
            case UiSkin.SITE_LIST_FULL:
                params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                params.width = Math.round(screenW * 0.86f);
                params.height = Math.round(screenH * 0.88f);
                break;
            case UiSkin.SITE_SHEET_HALF:
                params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                params.width = Math.round(screenW * 0.80f);
                params.height = Math.round(screenH * 0.56f);
                break;
            case UiSkin.SITE_GRID_TILE:
                params.gravity = Gravity.CENTER;
                params.width = Math.max(ResUtil.dp2px(360), Math.round(screenW * 0.70f));
                params.height = Math.round(screenH * 0.74f);
                break;
            default:
                params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                params.width = Math.round(screenW * 0.78f);
                params.height = WindowManager.LayoutParams.WRAP_CONTENT;
                break;
        }
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
    }

    /** 皮肤自带的列数偏好；0 表示不干预。 */
    public static int columnHint() {
        UiSkin skin = SkinRuntime.siteSkin();
        if (skin.id == 0) return 0;
        if (skin.siteMode == UiSkin.SITE_LIST_FULL) return 1;
        if (skin.siteMode == UiSkin.SITE_GRID_TILE) return 4;
        return 0;
    }

    public static void styleItem(AdapterSiteBinding binding, boolean selected) {
        if (binding == null) return;
        UiSkin skin = SkinRuntime.siteSkin();
        if (skin.id == 0) return;
        MaterialTextView text = binding.text;
        text.setBackground(round(selected ? skin.siteActiveBg : skin.siteItemBg, skin.siteCorner, selected ? 0 : skin.siteItemStroke));
        text.setTextColor(selected ? skin.siteActiveText : skin.siteItemText);
        text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, skin.siteSize);
        text.setPadding(SkinPaint.dp(skin.padH), 0, SkinPaint.dp(skin.padH), 0);
    }

    private static GradientDrawable panel(UiSkin skin) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{skin.sitePanel, skin.sitePanel});
        d.setCornerRadius(SkinPaint.dp(skin.siteCorner));
        if (skin.sitePanelStroke != 0) d.setStroke(1, skin.sitePanelStroke);
        return d;
    }

    private static GradientDrawable round(int color, int corner, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(SkinPaint.dp(corner));
        if (stroke != 0) d.setStroke(1, stroke);
        return d;
    }

    private static int animOf(UiSkin skin) {
        switch (skin.siteMode) {
            case UiSkin.SITE_CENTER:
            case UiSkin.SITE_GRID_TILE:
                return R.style.SkinCenterAnim;
            case UiSkin.SITE_SIDE:
                return R.style.SkinSideAnim;
            case UiSkin.SITE_SIDE_LEFT:
                return R.style.SkinLeftAnim;
            case UiSkin.SITE_SHEET_POP:
            case UiSkin.SITE_SHEET_HALF:
                return R.style.SkinSheetPopAnim;
            default:
                return R.style.SkinSheetAnim;
        }
    }
}
