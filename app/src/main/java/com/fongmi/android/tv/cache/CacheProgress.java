package com.fongmi.android.tv.cache;

/**
 * 缓存进度/速度/时长的纯格式化逻辑（无 Android 依赖，可 JVM 单测）：
 * 选集列表的状态文案由 CacheDetailActivity 拼装，数字口径统一走这里。
 */
public final class CacheProgress {

    private CacheProgress() {
    }

    /**
     * 进度百分比（0-100），未知返回 -1：
     * m3u8 按分片数；单文件按在盘字节/期望字节（liveBytes 为引擎实时采样，
     * 传 -1 时用 state.totalBytes 兜底）。已完成恒 100。
     */
    public static int percent(CacheState state, long liveBytes) {
        if (state == null) return -1;
        if (state.isDone()) return 100;
        if (CacheState.KIND_M3U8.equals(state.kind) || state.totalSegments > 0) {
            if (state.totalSegments <= 0) return -1;
            return clamp((int) (state.doneSegments * 100L / state.totalSegments));
        }
        long bytes = liveBytes >= 0 ? liveBytes : state.totalBytes;
        if (state.expectedBytes <= 0 || bytes < 0) return -1;
        return clamp((int) (bytes * 100L / state.expectedBytes));
    }

    private static int clamp(int value) {
        return value < 0 ? 0 : Math.min(value, 100);
    }

    /** 速度文案：如 "0 B/s"、"512 KB/s"、"1.2 MB/s"（一位小数，整数不带小数）。 */
    public static String speedLabel(long bytesPerSecond) {
        if (bytesPerSecond < 0) bytesPerSecond = 0;
        return sizeLabel(bytesPerSecond) + "/s";
    }

    /** 字节数文案（与 FileUtil.byteCountToDisplaySize 同口径的纯逻辑版，供冒烟与列表共用）。 */
    public static String sizeLabel(long size) {
        if (size <= 0) return "0 B";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int group = (int) (Math.log10(size) / Math.log10(1024));
        if (group >= units.length) group = units.length - 1;
        double value = size / Math.pow(1024, group);
        String text = value >= 100 || value == Math.floor(value)
                ? String.valueOf(Math.round(value))
                : String.format(java.util.Locale.US, "%.1f", value);
        return text + " " + units[group];
    }

    /** 已看位置文案 mm:ss（超过 1 小时为 h:mm:ss），position 为毫秒。 */
    public static String positionLabel(long positionMs) {
        if (positionMs < 0) positionMs = 0;
        long totalSeconds = positionMs / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) return String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        return String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds);
    }
}
