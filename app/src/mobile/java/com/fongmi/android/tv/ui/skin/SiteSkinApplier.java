package com.fongmi.android.tv.ui.skin;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.AdapterSiteBinding;
import com.fongmi.android.tv.databinding.DialogSiteBinding;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.button.MaterialButton;

/**
 * 站点切换皮肤：同一个弹窗按风格切换五种形态。
 *
 * <ul>
 *     <li>底部抽屉（标准 / 回弹 / 全高 / 半屏 / 悬浮卡片）：整窗从底部上滑；</li>
 *     <li>居中卡片（普通 / 三列磁贴）：缩放淡入；</li>
 *     <li>侧边抽屉（左 / 右）：横向滑入；</li>
 *     <li>全屏单列：整页上滑，行高紧凑。</li>
 * </ul>
 *
 * 只改窗口属性与样式，站点的筛选、排序、搜索、屏蔽、多选逻辑全部保持原样。
 */
public final class SiteSkinApplier {

    private static final String TAG_HANDLE = "skin_site_handle";
    private static final int REQUESTED_TOP_PADDING = 10;

    private SiteSkinApplier() {
    }

    public static void apply(Window window, DialogSiteBinding binding) {
        // 全局主题开启时，站点弹层只留版式（形态/列数/圆角），配色交给全局主题
        boolean colorByGlobal = com.fongmi.android.tv.ui.theme.ThemeRuntime.id() != com.fongmi.android.tv.ui.theme.AppTheme.DEFAULT;
        if (window == null || binding == null) return;
        UiSkin skin = SkinRuntime.siteSkin();
        if (skin.id == 0) return;
        Context ctx = binding.getRoot().getContext();

        binding.getRoot().setBackground(panel(skin));
        styleHeader(binding, skin);
        if (skin.hasHandle()) addHandle(ctx, binding.getRoot(), skin);
        else removeHandle(binding.getRoot());

        WindowManager.LayoutParams params = window.getAttributes();
        params.dimAmount = 0.46f;
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setWindowAnimations(animOf(skin));
        window.getDecorView().setPadding(0, 0, 0, 0);

        int screenW = ResUtil.getScreenWidth(ctx);
        int screenH = ResUtil.getScreenHeight(ctx);
        int side = ResUtil.dp2px(10);
        switch (skin.siteMode) {
            case UiSkin.SITE_CENTER:
                params.gravity = Gravity.CENTER;
                params.width = Math.max(ResUtil.dp2px(300), Math.min(Math.round(screenW * 0.92f), ResUtil.dp2px(620)));
                params.height = WindowManager.LayoutParams.WRAP_CONTENT;
                break;
            case UiSkin.SITE_SIDE:
                params.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
                params.width = Math.max(ResUtil.dp2px(300), Math.min(Math.round(screenW * 0.86f), ResUtil.dp2px(430)));
                params.height = WindowManager.LayoutParams.MATCH_PARENT;
                break;
            case UiSkin.SITE_SHEET_FULL:
                params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                params.width = WindowManager.LayoutParams.MATCH_PARENT;
                params.height = Math.round(screenH * 0.88f);
                binding.recycler.setMaxHeight(Math.round(screenH * 0.62f));
                break;
            case UiSkin.SITE_SIDE_LEFT:
                params.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
                params.width = Math.max(ResUtil.dp2px(300), Math.min(Math.round(screenW * 0.86f), ResUtil.dp2px(430)));
                params.height = WindowManager.LayoutParams.MATCH_PARENT;
                break;
            case UiSkin.SITE_SHEET_HALF:
                params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                params.width = WindowManager.LayoutParams.MATCH_PARENT;
                params.height = Math.round(screenH * 0.58f);
                binding.recycler.setMaxHeight(Math.round(screenH * 0.36f));
                break;
            case UiSkin.SITE_LIST_FULL:
                params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                params.width = WindowManager.LayoutParams.MATCH_PARENT;
                params.height = WindowManager.LayoutParams.MATCH_PARENT;
                binding.recycler.setMaxHeight(Math.round(screenH * 0.72f));
                break;
            case UiSkin.SITE_GRID_TILE:
                params.gravity = Gravity.CENTER;
                params.width = Math.max(ResUtil.dp2px(320), Math.min(Math.round(screenW * 0.94f), ResUtil.dp2px(660)));
                params.height = Math.round(screenH * 0.82f);
                binding.recycler.setMaxHeight(Math.round(screenH * 0.54f));
                break;
            case UiSkin.SITE_BOTTOM_CARD:
                params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                params.width = Math.max(ResUtil.dp2px(300), screenW - ResUtil.dp2px(24));
                params.height = WindowManager.LayoutParams.WRAP_CONTENT;
                binding.recycler.setMaxHeight(Math.round(screenH * 0.5f));
                break;
            case UiSkin.SITE_SHEET:
            case UiSkin.SITE_SHEET_POP:
            default:
                params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                params.width = WindowManager.LayoutParams.MATCH_PARENT;
                params.height = WindowManager.LayoutParams.WRAP_CONTENT;
                break;
        }
        params.x = skin.isSheet() || skin.siteMode == UiSkin.SITE_SHEET_FULL || skin.siteMode == UiSkin.SITE_LIST_FULL
                || skin.siteMode == UiSkin.SITE_GRID_TILE ? 0 : side;
        params.y = 0;
        window.setAttributes(params);
        window.setLayout(params.width, params.height);

        if (skin.siteMode == UiSkin.SITE_SHEET_POP) popupContent(binding.getRoot());
    }

    /** 站点条目：形状、描边、选中态、焦点态都跟着风格走。 */
    public static void styleItem(AdapterSiteBinding binding, boolean selected) {
        if (binding == null) return;
        UiSkin skin = SkinRuntime.siteSkin();
        MaterialButton button = binding.text;
        if (skin.id == 0) return;
        button.setCornerRadius(SkinPaint.dp(skin.siteCorner));
        button.setBackgroundTintList(ColorStateList.valueOf(selected ? skin.siteActiveBg : skin.siteItemBg));
        button.setStrokeColor(ColorStateList.valueOf(selected ? skin.accent : skin.siteItemStroke));
        button.setStrokeWidth(SkinPaint.dp(1));
        button.setTextColor(SkinPaint.textStates(skin.siteItemText, skin.siteActiveText, skin.siteActiveText));
        button.setTextSize(skin.siteSize);
        button.setRippleColor(ColorStateList.valueOf(skin.siteUseRipple ? skin.siteRipple : Color.TRANSPARENT));
        ViewGroup.LayoutParams lp = button.getLayoutParams();
        if (lp != null && lp.height != SkinPaint.dp(skin.siteHeight)) {
            lp.height = SkinPaint.dp(skin.siteHeight);
            button.setLayoutParams(lp);
        }
    }

    private static GradientDrawable panel(UiSkin skin) {
        switch (skin.siteMode) {
            case UiSkin.SITE_SHEET:
            case UiSkin.SITE_SHEET_POP:
            case UiSkin.SITE_SHEET_FULL:
            case UiSkin.SITE_SHEET_HALF:
                return SkinPaint.solidTop(skin.sitePanel, skin.siteCorner + 4f, skin.sitePanelStroke, 1);
            case UiSkin.SITE_LIST_FULL:
                return SkinPaint.solid(skin.sitePanel, 0);
            case UiSkin.SITE_SIDE:
            case UiSkin.SITE_SIDE_LEFT:
                return SkinPaint.solid(skin.sitePanel, 0);
            case UiSkin.SITE_BOTTOM_CARD:
                return SkinPaint.solid(skin.sitePanel, skin.siteCorner + 10f, skin.sitePanelStroke, 1);
            case UiSkin.SITE_GRID_TILE:
                return SkinPaint.solid(skin.sitePanel, skin.siteCorner + 12f, skin.sitePanelStroke, 1);
            case UiSkin.SITE_CENTER:
            default:
                return SkinPaint.solid(skin.sitePanel, skin.siteCorner + 6f, skin.sitePanelStroke, 1);
        }
    }

    private static int animOf(UiSkin skin) {
        switch (skin.siteMode) {
            case UiSkin.SITE_CENTER:
                return R.style.SkinCenterAnim;
            case UiSkin.SITE_SIDE:
                return R.style.SkinSideAnim;
            case UiSkin.SITE_SIDE_LEFT:
                return R.style.SkinLeftAnim;
            case UiSkin.SITE_GRID_TILE:
                return R.style.SkinCenterAnim;
            case UiSkin.SITE_SHEET_POP:
                return R.style.SkinSheetPopAnim;
            default:
                return R.style.SkinSheetAnim;
        }
    }

    private static void styleHeader(DialogSiteBinding binding, UiSkin skin) {
        binding.keyword.setTextColor(skin.siteItemText);
        binding.keyword.setHintTextColor(SkinPaint.alpha(skin.siteItemText, 0.6f));
        binding.keyword.setBackground(SkinPaint.solid(skin.siteItemBg, skin.siteCorner + 2f, skin.siteItemStroke, 1));
        tintIcon(binding.edit, skin.siteItemText);
        tintIcon(binding.refresh, skin.siteItemText);
        tintIcon(binding.block, skin.siteItemText);
        tintIcon(binding.search, skin.siteItemText);
        styleButton(binding.selectAll, skin);
        styleButton(binding.invert, skin);
    }

    private static void styleButton(MaterialButton button, UiSkin skin) {
        if (button == null) return;
        button.setCornerRadius(SkinPaint.dp(skin.siteCorner));
        button.setBackgroundTintList(ColorStateList.valueOf(skin.siteItemBg));
        button.setStrokeColor(ColorStateList.valueOf(skin.siteItemStroke));
        button.setStrokeWidth(SkinPaint.dp(1));
        button.setTextColor(skin.siteItemText);
    }

    private static void tintIcon(android.widget.ImageView view, int color) {
        if (view != null) view.setImageTintList(ColorStateList.valueOf(color));
    }

    /** 抽屉顶部握把：给"从底部滑上来"一个视觉提示，纯装饰，不参与点击。 */
    private static void addHandle(Context ctx, ViewGroup root, UiSkin skin) {
        if (root.findViewWithTag(TAG_HANDLE) != null) return;
        View handle = new View(ctx);
        handle.setTag(TAG_HANDLE);
        handle.setBackground(SkinPaint.solid(SkinPaint.alpha(skin.siteItemText, 0.28f), 2f));
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                ResUtil.dp2px(36), ResUtil.dp2px(4));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = ResUtil.dp2px(6);
        lp.bottomMargin = ResUtil.dp2px(4);
        root.addView(handle, 0, lp);
        root.setPadding(root.getPaddingLeft(), ResUtil.dp2px(REQUESTED_TOP_PADDING), root.getPaddingRight(), root.getPaddingBottom());
    }

    private static void removeHandle(ViewGroup root) {
        View handle = root.findViewWithTag(TAG_HANDLE);
        if (handle != null) root.removeView(handle);
    }

    /** 回弹：窗口已经滑上来了，再给内容一点过冲，收尾那一下更有弹性。 */
    private static void popupContent(View root) {
        root.post(() -> {
            root.setTranslationY(ResUtil.dp2px(22));
            root.animate().translationY(0f).setDuration(320)
                    .setInterpolator(new OvershootInterpolator(1.1f)).start();
        });
    }

    /** 站点风格自带的列数偏好:0 表示不干预,继续用用户自己的列数设置。 */
    public static int columnHint() {
        UiSkin skin = SkinRuntime.siteSkin();
        if (skin.id == 0) return 0;
        switch (skin.siteMode) {
            case UiSkin.SITE_LIST_FULL:
                return 1;
            case UiSkin.SITE_GRID_TILE:
                return 3;
            default:
                return 0;
        }
    }

    /** 纯文本的工具方法：分组标签等小控件跟着风格走。 */
    public static void styleGroupLabel(TextView view) {
        if (view == null) return;
        UiSkin skin = SkinRuntime.siteSkin();
        if (skin.id == 0) return;
        view.setTextColor(skin.siteItemText);
        view.setTextSize(skin.siteSize);
    }
}
