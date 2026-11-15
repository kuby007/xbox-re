package com.fongmi.android.tv.cache;

/**
 * 缓存画质档位（纯逻辑）。高度以像素计：0 对最高档表示无限制、对最低档表示不限。
 */
public final class CacheQuality {

    /** 设置页最高画质选项（索引 → 高度上限，0=无限制）。 */
    public static final int[] MAX_HEIGHTS = {0, 1080, 720, 480};
    /** 设置页最低画质选项（索引 → 高度下限，0=不限）。 */
    public static final int[] MIN_HEIGHTS = {0, 480, 720, 1080};

    private CacheQuality() {
    }

    public static int maxHeight(int index) {
        return index >= 0 && index < MAX_HEIGHTS.length ? MAX_HEIGHTS[index] : 0;
    }

    public static int minHeight(int index) {
        return index >= 0 && index < MIN_HEIGHTS.length ? MIN_HEIGHTS[index] : 0;
    }

    /** 钳制：最低不得高于最高（两者都有限时），返回 {maxHeight, minHeight}。 */
    public static int[] clamp(int maxHeight, int minHeight) {
        if (maxHeight > 0 && minHeight > maxHeight) minHeight = maxHeight;
        if (maxHeight < 0) maxHeight = 0;
        if (minHeight < 0) minHeight = 0;
        return new int[]{maxHeight, minHeight};
    }

    /** 高度 → 显示名，如 1080 → "1080P"，0 → ""。 */
    public static String label(int height) {
        return height > 0 ? height + "P" : "";
    }
}
