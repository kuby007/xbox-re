package com.fongmi.android.tv;

import android.content.Context;
import android.os.Build;
import android.view.DisplayCutout;

import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.utils.MobileWindow;
import com.fongmi.android.tv.utils.ResUtil;

public class Product {

    public static int getDeviceType() {
        return 1;
    }

    public static int getColumn(Context context) {
        return clampColumn(Math.abs(PlayerSetting.getSize() - (MobileWindow.isWide(context) ? 7 : 5) - (ResUtil.isPad() ? 1 : 0)));
    }

    public static int getColumn(Context context, Style style) {
        return clampColumn(style.isLand() ? getColumn(context) - 1 : getColumn(context));
    }

    /** 列数恒在 [1,8]：存值被改坏也算不出非法列数（P-45）。 */
    private static int clampColumn(int column) {
        return Math.max(1, Math.min(8, column));
    }

    public static int[] getSpec(Context context) {
        return getSpec(context, Style.rect());
    }

    public static int[] getSpec(Context context, int column) {
        return getSpec(context, column, Style.rect());
    }

    /** 按指定列数与样式算宫格尺寸（首页宫格模式专用；现有调用方行为不变）。 */
    public static int[] getSpec(Context context, int column, Style style) {
        int space = ResUtil.dp2px(32) + ResUtil.dp2px(PlayerSetting.getGridGap() * (column - 1)) + getCutout(context);
        if (style.isOval()) space += ResUtil.dp2px(column * 16);
        return getSpec(context, space, column, style);
    }

    /** 首页宫格模式对应的样式（接口未自带样式时用）：1/2 竖版、3 横版 16:9、4/5 列表（P-46）。 */
    public static Style gridModeStyle(int mode) {
        return switch (mode) {
            case 3 -> new Style("rect", 1.78f);
            case 4, 5 -> Style.list();
            // 模式 1/2 竖版海报比例（P-52，用户真机定）：0.75→0.85，容器矮约 12%，
            // 一屏多露一行卡片。只改模式兜底，Style.rect() 全局默认与接口自带样式不动。
            default -> new Style("rect", 0.85f);
        };
    }

    /** 首页宫格模式的列数（列表模式返回 0 表示走线性布局）。 */
    public static int gridModeColumns(int mode) {
        return mode == 1 ? 3 : mode == 2 ? 2 : mode == 3 ? 1 : 0;
    }

    /** 宫格圆角半径（dp）：大 16 / 小 8 / 方 0。 */
    public static int gridCornerDp() {
        int corner = PlayerSetting.getGridCorner();
        return corner == PlayerSetting.GRID_CORNER_LARGE ? 16 : corner == PlayerSetting.GRID_CORNER_SQUARE ? 0 : 8;
    }

    /** 把宫格圆角应用到海报图：topOnly 时只有上两角（下方接片名底条），否则四角一致。 */
    public static void applyGridCorners(com.google.android.material.imageview.ShapeableImageView image, boolean topOnly) {
        float radius = ResUtil.dp2px(gridCornerDp());
        com.google.android.material.shape.ShapeAppearanceModel.Builder builder = image.getShapeAppearanceModel().toBuilder();
        if (topOnly) builder.setTopLeftCornerSize(radius).setTopRightCornerSize(radius).setBottomLeftCornerSize(0f).setBottomRightCornerSize(0f);
        else builder.setAllCornerSizes(radius);
        image.setShapeAppearanceModel(builder.build());
    }

    /** 片名底条背景（下圆角与圆角档位对应）。 */
    public static int gridNameBgRes() {
        int corner = PlayerSetting.getGridCorner();
        return corner == PlayerSetting.GRID_CORNER_LARGE ? com.fongmi.android.tv.R.drawable.shape_vod_name_l
                : corner == PlayerSetting.GRID_CORNER_SQUARE ? com.fongmi.android.tv.R.drawable.shape_vod_name_s
                : com.fongmi.android.tv.R.drawable.shape_vod_name;
    }

    public static int[] getSpec(Context context, Style style) {
        int column = getColumn(context, style);
        int space = ResUtil.dp2px(32) + ResUtil.dp2px(PlayerSetting.getGridGap() * (column - 1)) + getCutout(context);
        if (style.isOval()) space += ResUtil.dp2px(column * 16);
        return getSpec(context, space, column, style);
    }

    /** 宫格条目外边距（px）：间距的一半，四边一致（P-43 运行时应用，XML 里的 4dp 是标准档默认值）。 */
    public static int gridMarginPx() {
        return ResUtil.dp2px(PlayerSetting.getGridGap()) / 2;
    }

    /** 宫格列表外沿补偿（px）：外沿总宽恒为 16dp（内边距 + 条目边距），间距越小内边距越大。 */
    public static int gridEdgePx() {
        return ResUtil.dp2px(16) - gridMarginPx();
    }

    /** 宫格列表顶部外沿补偿（px）：顶部总宽恒为 8dp。 */
    public static int gridTopPx() {
        return ResUtil.dp2px(8) - gridMarginPx();
    }

    /** 把当前间距应用到宫格条目根视图的四边外边距；参数不是 MarginLayoutParams 时静默跳过（保持 XML 默认）。 */
    public static void applyGridMargins(android.view.View root) {
        android.view.ViewGroup.LayoutParams params = root.getLayoutParams();
        if (!(params instanceof android.view.ViewGroup.MarginLayoutParams)) return;
        int margin = gridMarginPx();
        android.view.ViewGroup.MarginLayoutParams mp = (android.view.ViewGroup.MarginLayoutParams) params;
        if (mp.leftMargin == margin && mp.topMargin == margin && mp.rightMargin == margin && mp.bottomMargin == margin) return;
        mp.setMargins(margin, margin, margin, margin);
        root.setLayoutParams(mp);
    }

    /** 把当前间距应用到独立宫格页列表：左右/底部外沿恒 16、顶部负边距跟随条目边距（与 XML 的 -4dp 默认同构）。 */
    public static void applyGridInsets(androidx.recyclerview.widget.RecyclerView recycler) {
        int edge = gridEdgePx();
        recycler.setPadding(edge, recycler.getPaddingTop(), edge, edge);
        android.view.ViewGroup.LayoutParams params = recycler.getLayoutParams();
        if (params instanceof android.view.ViewGroup.MarginLayoutParams) {
            android.view.ViewGroup.MarginLayoutParams mp = (android.view.ViewGroup.MarginLayoutParams) params;
            if (mp.topMargin != -gridMarginPx()) {
                mp.topMargin = -gridMarginPx();
                recycler.setLayoutParams(mp);
            }
        }
    }

    private static int[] getSpec(Context context, int space, int column, Style style) {
        int base = MobileWindow.getWidth(context) - space;
        int width = base / column;
        int height = (int) (width / style.getRatio());
        return new int[]{width, height};
    }

    private static int getCutout(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0;
        DisplayCutout cutout = ResUtil.getDisplay(context).getCutout();
        if (cutout == null) return 0;
        int left = cutout.getSafeInsetLeft();
        int right = cutout.getSafeInsetRight();
        return left + right;
    }
}
