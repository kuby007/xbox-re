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
        Style style = Style.rect();
        int space = ResUtil.dp2px(32) + ResUtil.dp2px(PlayerSetting.getGridGap() * (column - 1)) + getCutout(context);
        return getSpec(context, space, column, style);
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
