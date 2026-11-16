package com.fongmi.android.tv.ui.activity;

import com.fongmi.android.tv.utils.AdaptiveLayout;

final class EpisodeGridLayoutPolicy {

    private EpisodeGridLayoutPolicy() {
    }

    /** 选集最大列数按布局可用宽度（dp）分档：小屏 3 / 常规 4 / 大屏 5–6。 */
    static int getMaxSpan(int widthDp) {
        return AdaptiveLayout.episodeSpan(widthDp);
    }

    static int getAvailableWidth(int measuredWidth, int screenWidth, int screenHeight, int fallbackInset, boolean landscapeLayout, boolean landscapeConfiguration) {
        if (measuredWidth > 0 && landscapeLayout == landscapeConfiguration) return measuredWidth;
        int layoutWidth = landscapeLayout ? Math.max(screenWidth, screenHeight) : Math.min(screenWidth, screenHeight);
        return Math.max(1, layoutWidth - Math.max(0, fallbackInset));
    }
}
