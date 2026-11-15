package com.fongmi.android.tv.cache;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import com.fongmi.android.tv.App;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 视频缓存配置（照 HkConfig/LabConfig 模式：独立 SharedPreferences）。
 * 总开关默认关；开启后才可管理存放目录与最高/最低画质。
 */
public final class CacheConfig {

    private static final String PREF = "video_cache";
    private static final String KEY_ENABLED = "cache_enabled";
    private static final String KEY_ROOT = "cache_root";
    private static final String KEY_KNOWN_ROOTS = "cache_known_roots";
    private static final String KEY_MAX_QUALITY = "cache_max_quality";
    private static final String KEY_MIN_QUALITY = "cache_min_quality";

    private static class Loader {
        static final CacheConfig INSTANCE = new CacheConfig();
    }

    public static CacheConfig get() {
        return Loader.INSTANCE;
    }

    private SharedPreferences sp() {
        return App.get().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public boolean isEnabled() {
        return sp().getBoolean(KEY_ENABLED, false);
    }

    public void setEnabled(boolean value) {
        sp().edit().putBoolean(KEY_ENABLED, value).apply();
    }

    /** 当前存放根目录（默认 Download/oktvpro）。 */
    public File getRoot() {
        String path = sp().getString(KEY_ROOT, "");
        if (path == null || path.isEmpty()) {
            return new File(Environment.getExternalStorageDirectory(), "Download/oktvpro");
        }
        return new File(path);
    }

    public String getRootPath() {
        return getRoot().getAbsolutePath();
    }

    /** 改目录：只影响新任务；新旧目录都记入已知根，扫盘时一并认领不丢列表。 */
    public void setRoot(String path) {
        if (path == null || path.isEmpty()) return;
        Set<String> known = new LinkedHashSet<>(sp().getStringSet(KEY_KNOWN_ROOTS, new LinkedHashSet<>()));
        known.add(getRootPath());
        known.add(path);
        sp().edit().putStringSet(KEY_KNOWN_ROOTS, known).putString(KEY_ROOT, path).apply();
    }

    /** 全部已知根（当前根在前），扫盘/恢复任务时逐个扫。 */
    public List<File> getRoots() {
        LinkedHashSet<String> paths = new LinkedHashSet<>();
        paths.add(getRootPath());
        Set<String> known = sp().getStringSet(KEY_KNOWN_ROOTS, null);
        if (known != null) paths.addAll(known);
        List<File> out = new ArrayList<>();
        for (String p : paths) if (p != null && !p.isEmpty()) out.add(new File(p));
        return out;
    }

    public int getMaxHeight() {
        return CacheQuality.maxHeight(sp().getInt(KEY_MAX_QUALITY, 0));
    }

    public int getMaxQualityIndex() {
        return sp().getInt(KEY_MAX_QUALITY, 0);
    }

    public void setMaxQualityIndex(int index) {
        int[] clamped = CacheQuality.clamp(CacheQuality.maxHeight(index), getMinHeight());
        sp().edit().putInt(KEY_MAX_QUALITY, index).putInt(KEY_MIN_QUALITY, minIndexOf(clamped[1])).apply();
    }

    public int getMinHeight() {
        return CacheQuality.minHeight(sp().getInt(KEY_MIN_QUALITY, 0));
    }

    public int getMinQualityIndex() {
        return sp().getInt(KEY_MIN_QUALITY, 0);
    }

    public void setMinQualityIndex(int index) {
        int[] clamped = CacheQuality.clamp(getMaxHeight(), CacheQuality.minHeight(index));
        sp().edit().putInt(KEY_MIN_QUALITY, minIndexOf(clamped[1])).apply();
    }

    private int minIndexOf(int height) {
        for (int i = 0; i < CacheQuality.MIN_HEIGHTS.length; i++) if (CacheQuality.MIN_HEIGHTS[i] == height) return i;
        return 0;
    }
}
