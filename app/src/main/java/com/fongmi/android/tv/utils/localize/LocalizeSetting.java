package com.fongmi.android.tv.utils.localize;

import android.text.TextUtils;

import com.github.catvod.utils.Prefers;

import java.io.File;

/**
 * 接口本地化的持久化设置：保存路径、直播列表快照、全站预热、刷新模式。
 * 全局不区分移动网络与 WiFi（用户定稿口径），这里也没有网络类型开关。
 */
public final class LocalizeSetting {

    public static final String DEFAULT_PATH = "/storage/emulated/0/Download/oktvpro/本地包";
    public static final int MODE_OVERWRITE = 0;
    public static final int MODE_SAVE_AS = 1;

    private static final String KEY_PATH = "localize_path";
    private static final String KEY_LIVE_SNAPSHOT = "localize_live_snapshot";
    private static final String KEY_WARM_ALL = "localize_warm_all";
    private static final String KEY_REFRESH_MODE = "localize_refresh_mode";

    private LocalizeSetting() {
    }

    public static String getPath() {
        String path = Prefers.getString(KEY_PATH, DEFAULT_PATH);
        return TextUtils.isEmpty(path) ? DEFAULT_PATH : path;
    }

    public static void setPath(String path) {
        if (!TextUtils.isEmpty(path)) Prefers.put(KEY_PATH, path.trim());
    }

    public static File saveRoot() {
        return new File(getPath());
    }

    /** 直播频道列表原文快照进 live/（默认开）。 */
    public static boolean isLiveSnapshot() {
        return Prefers.getBoolean(KEY_LIVE_SNAPSHOT, true);
    }

    public static void setLiveSnapshot(boolean value) {
        Prefers.put(KEY_LIVE_SNAPSHOT, value);
    }

    /** 预热覆盖全部站点（含 searchable=0 的站；默认开）。关 = 只暖可搜索站。 */
    public static boolean isWarmAll() {
        return Prefers.getBoolean(KEY_WARM_ALL, true);
    }

    public static void setWarmAll(boolean value) {
        Prefers.put(KEY_WARM_ALL, value);
    }

    /** 刷新模式：0=覆盖（整包替换并清旧文件），1=另存 -{数字} 新包。默认覆盖。 */
    public static int getRefreshMode() {
        return Prefers.getInt(KEY_REFRESH_MODE, MODE_OVERWRITE);
    }

    public static void setRefreshMode(int mode) {
        Prefers.put(KEY_REFRESH_MODE, mode == MODE_SAVE_AS ? MODE_SAVE_AS : MODE_OVERWRITE);
    }
}
