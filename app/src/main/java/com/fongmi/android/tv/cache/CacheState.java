package com.fongmi.android.tv.cache;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 单集缓存任务状态（纯数据），落盘在剧目录 .meta/state/f<线路>-e<集>.state。
 * 进程被杀后引擎靠扫这些文件恢复任务列表与续传进度。
 */
public final class CacheState {

    public static final String QUEUED = "QUEUED";
    public static final String DOWNLOADING = "DOWNLOADING";
    public static final String PAUSED = "PAUSED";
    public static final String DONE = "DONE";
    public static final String FAILED = "FAILED";

    public static final String KIND_M3U8 = "M3U8";
    public static final String KIND_FILE = "FILE";

    public String status = QUEUED;
    public String siteKey = "";
    public String vodId = "";
    public String title = "";
    public String year = "";
    public String pic = "";
    public String siteName = "";
    public String flag = "";
    public int flagIndex;
    public int episodeIndex;
    public int episodeCount = 1;
    public String episodeName = "";
    public String episodeUrl = "";
    /** 相对剧目录的成品路径（文件或 m3u8 文件夹名）。 */
    public String relPath = "";
    public String kind = "";
    public String quality = "";
    public boolean belowMin;
    public int totalSegments;
    public int doneSegments;
    public long totalBytes;
    public String error = "";

    /** 内部身份（只出现在 .meta 与进程内，不进可见文件名）。 */
    public String id() {
        return siteKey + "|" + vodId + "|" + flagIndex + "|" + episodeIndex;
    }

    public String fileName() {
        return "f" + flagIndex + "-e" + episodeIndex + ".state";
    }

    public boolean isDone() {
        return DONE.equals(status);
    }

    public boolean isActive() {
        return QUEUED.equals(status) || DOWNLOADING.equals(status);
    }

    public void save(File stateDir) throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("status", status);
        m.put("siteKey", siteKey);
        m.put("vodId", vodId);
        m.put("title", title);
        m.put("year", year);
        m.put("pic", pic);
        m.put("siteName", siteName);
        m.put("flag", flag);
        m.put("flagIndex", String.valueOf(flagIndex));
        m.put("episodeIndex", String.valueOf(episodeIndex));
        m.put("episodeCount", String.valueOf(episodeCount));
        m.put("episodeName", episodeName);
        m.put("episodeUrl", episodeUrl);
        m.put("relPath", relPath);
        m.put("kind", kind);
        m.put("quality", quality);
        m.put("belowMin", String.valueOf(belowMin));
        m.put("totalSegments", String.valueOf(totalSegments));
        m.put("doneSegments", String.valueOf(doneSegments));
        m.put("totalBytes", String.valueOf(totalBytes));
        m.put("error", error);
        CacheKv.write(new File(stateDir, fileName()), m);
    }

    public static CacheState load(File file) {
        Map<String, String> m = CacheKv.read(file);
        if (m.isEmpty()) return null;
        CacheState s = new CacheState();
        s.status = m.getOrDefault("status", QUEUED);
        s.siteKey = m.getOrDefault("siteKey", "");
        s.vodId = m.getOrDefault("vodId", "");
        s.title = m.getOrDefault("title", "");
        s.year = m.getOrDefault("year", "");
        s.pic = m.getOrDefault("pic", "");
        s.siteName = m.getOrDefault("siteName", "");
        s.flag = m.getOrDefault("flag", "");
        s.flagIndex = parseInt(m.get("flagIndex"));
        s.episodeIndex = parseInt(m.get("episodeIndex"));
        s.episodeCount = Math.max(1, parseInt(m.get("episodeCount")));
        s.episodeName = m.getOrDefault("episodeName", "");
        s.episodeUrl = m.getOrDefault("episodeUrl", "");
        s.relPath = m.getOrDefault("relPath", "");
        s.kind = m.getOrDefault("kind", "");
        s.quality = m.getOrDefault("quality", "");
        s.belowMin = Boolean.parseBoolean(m.getOrDefault("belowMin", "false"));
        s.totalSegments = parseInt(m.get("totalSegments"));
        s.doneSegments = parseInt(m.get("doneSegments"));
        s.totalBytes = parseLong(m.get("totalBytes"));
        s.error = m.getOrDefault("error", "");
        return s;
    }

    private static int parseInt(String v) {
        try {
            return v == null ? 0 : Integer.parseInt(v);
        } catch (Exception e) {
            return 0;
        }
    }

    private static long parseLong(String v) {
        try {
            return v == null ? 0 : Long.parseLong(v);
        } catch (Exception e) {
            return 0;
        }
    }
}
