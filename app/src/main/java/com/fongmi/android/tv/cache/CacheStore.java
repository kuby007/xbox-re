package com.fongmi.android.tv.cache;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 缓存目录的扫盘/落盘（纯文件逻辑）：以文件为准、无 DB。
 * 结构：<根>/video/<剧名 (年份)>/海报.jpg + 影片信息.txt + .meta/ + <线路>/<集文件或同名文件夹>。
 * 扫盘不解析文件名：有 .meta 按 meta 认领，没有 meta 的用户搬入目录按文件夹名照样列出。
 */
public final class CacheStore {

    public static final String VIDEO_DIR = "video";
    public static final String META_DIR = ".meta";
    public static final String COVER_NAME = "海报.jpg";
    public static final String INFO_NAME = "影片信息.txt";

    private CacheStore() {
    }

    public static final class EpisodeFile {
        public String flagName = "";
        public String displayName = "";
        /** 可播放文件：单文件为其本身，m3u8 为文件夹内的 index.m3u8。 */
        public File playable;
        /** 删除单位：单文件为其本身，m3u8 为整个集文件夹。 */
        public File target;
        public boolean m3u8;
        public long size;
    }

    public static final class Drama {
        public File dir;
        public String folderName = "";
        public Map<String, String> meta = new LinkedHashMap<>();
        public final List<EpisodeFile> episodes = new ArrayList<>();
        public long totalSize;
        /** 宫格计数（fillCounts 填充）：缓存范围内总集数 / 已完成集数。 */
        public int totalCount;
        public int doneCount;

        public String title() {
            String t = meta.getOrDefault("title", "");
            return t.isEmpty() ? folderName : t;
        }

        public String pic() {
            return meta.getOrDefault("pic", "");
        }

        public File coverFile() {
            return new File(dir, COVER_NAME);
        }
    }

    public static File videoDir(File root) {
        return new File(root, VIDEO_DIR);
    }

    public static File dramaDir(File root, String title, String year) {
        return new File(videoDir(root), CacheNaming.dramaFolder(title, year));
    }

    public static File metaDir(File dramaDir) {
        return new File(dramaDir, META_DIR);
    }

    public static File stateDir(File dramaDir) {
        return new File(metaDir(dramaDir), "state");
    }

    public static void writeMeta(File dramaDir, Map<String, String> meta) throws IOException {
        CacheKv.write(new File(metaDir(dramaDir), "meta.txt"), meta);
    }

    public static Map<String, String> readMeta(File dramaDir) {
        return CacheKv.read(new File(metaDir(dramaDir), "meta.txt"));
    }

    public static List<CacheState> loadStates(File dramaDir) {
        List<CacheState> out = new ArrayList<>();
        File[] files = stateDir(dramaDir).listFiles((d, n) -> n.endsWith(".state"));
        if (files == null) return out;
        for (File f : files) {
            CacheState s = CacheState.load(f);
            if (s != null) out.add(s);
        }
        out.sort(Comparator.comparingInt((CacheState s) -> s.flagIndex).thenComparingInt(s -> s.episodeIndex));
        return out;
    }

    /**
     * 宫格计数：总集数 = 缓存范围内集数（有 state 时以 state 数为准，
     * 无 state 的用户搬入目录以扫盘集数为准）；已缓 = 在盘成品集数（文件为准）。
     */
    public static void fillCounts(Drama drama) {
        if (drama == null) return;
        List<CacheState> states = loadStates(drama.dir);
        drama.doneCount = drama.episodes.size();
        drama.totalCount = states.isEmpty() ? drama.episodes.size() : Math.max(states.size(), drama.episodes.size());
    }

    /** 扫一个根目录（<根> 本身，不是 video 子目录）。 */
    public static List<Drama> scan(File root) {
        List<Drama> out = new ArrayList<>();
        File video = videoDir(root);
        File[] dirs = video.listFiles(File::isDirectory);
        if (dirs == null) return out;
        for (File dir : dirs) {
            Drama drama = scanDrama(dir);
            if (drama != null) out.add(drama);
        }
        out.sort(Comparator.comparing(Drama::title));
        return out;
    }

    public static Drama scanDrama(File dir) {
        if (dir == null || !dir.isDirectory()) return null;
        Drama drama = new Drama();
        drama.dir = dir;
        drama.folderName = dir.getName();
        drama.meta = readMeta(dir);
        File[] children = dir.listFiles();
        if (children == null) return drama;
        for (File child : children) {
            if (child.isDirectory()) {
                if (META_DIR.equals(child.getName())) continue;
                collectEpisodes(drama, child, child.getName());
            } else if (isVideoFile(child)) {
                drama.episodes.add(toEpisode("", child));
            }
        }
        drama.episodes.sort(Comparator.comparing((EpisodeFile e) -> e.flagName).thenComparing(e -> e.displayName));
        long size = 0;
        for (EpisodeFile e : drama.episodes) size += e.size;
        drama.totalSize = size;
        return drama;
    }

    private static void collectEpisodes(Drama drama, File flagDir, String flagName) {
        File[] entries = flagDir.listFiles();
        if (entries == null) return;
        for (File entry : entries) {
            if (entry.isDirectory()) {
                File index = new File(entry, M3u8Downloader.INDEX_NAME);
                if (index.exists()) {
                    EpisodeFile ep = new EpisodeFile();
                    ep.flagName = flagName;
                    ep.displayName = entry.getName();
                    ep.playable = index;
                    ep.target = entry;
                    ep.m3u8 = true;
                    ep.size = dirSize(entry);
                    drama.episodes.add(ep);
                }
            } else if (isVideoFile(entry)) {
                drama.episodes.add(toEpisode(flagName, entry));
            }
        }
    }

    private static EpisodeFile toEpisode(String flagName, File file) {
        EpisodeFile ep = new EpisodeFile();
        ep.flagName = flagName;
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        ep.displayName = dot > 0 ? name.substring(0, dot) : name;
        ep.playable = file;
        ep.target = file;
        ep.size = file.length();
        return ep;
    }

    public static boolean isVideoFile(File f) {
        if (f == null || !f.isFile()) return false;
        String n = f.getName().toLowerCase();
        if (n.endsWith(".part") || n.endsWith(".tmp")) return false;
        return n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".ts") || n.endsWith(".mov") || n.endsWith(".m4v") || n.endsWith(".webm") || n.endsWith(".avi");
    }

    /** 已缓存（DONE 且成品在盘）的角标键集合：siteKey|vodId|flagIndex|episodeIndex。 */
    public static List<String> doneKeys(List<File> roots) {
        List<String> keys = new ArrayList<>();
        for (File root : roots) {
            for (Drama drama : scan(root)) {
                for (CacheState s : loadStates(drama.dir)) {
                    if (!s.isDone()) continue;
                    if (s.relPath == null || s.relPath.isEmpty()) continue;
                    if (new File(drama.dir, s.relPath).exists()) keys.add(s.id());
                }
            }
        }
        return keys;
    }

    /** 重写影片信息.txt（人可读，脱离 app 也能看懂这一夹是什么）。 */
    public static void writeInfo(File dramaDir, Map<String, String> meta, List<CacheState> states) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append("剧名：").append(meta.getOrDefault("title", dramaDir.getName())).append('\n');
            if (!meta.getOrDefault("year", "").isEmpty()) sb.append("年份：").append(meta.get("year")).append('\n');
            if (!meta.getOrDefault("siteName", "").isEmpty()) sb.append("来源：").append(meta.get("siteName")).append('\n');
            if (!meta.getOrDefault("vodId", "").isEmpty()) sb.append("详情地址：").append(meta.get("vodId")).append('\n');
            sb.append('\n').append("已缓存：\n");
            for (CacheState s : states) {
                if (!s.isDone()) continue;
                sb.append("- [").append(s.flag).append("] ").append(s.episodeName);
                if (!s.quality.isEmpty()) sb.append("（").append(s.quality).append("）");
                sb.append('\n');
            }
            Files.write(new File(dramaDir, INFO_NAME).toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    /** 删一集：删成品（文件或整夹）+ 对应 state；线路空了删线路，剧空了整剧目录连带清。 */
    public static void deleteEpisode(File dramaDir, EpisodeFile ep, CacheState state) {
        if (ep != null) deleteRecursive(ep.target);
        if (state != null) new File(stateDir(dramaDir), state.fileName()).delete();
        if (ep != null && ep.target != null && ep.target.getParentFile() != null) {
            File flagDir = ep.target.getParentFile();
            if (!flagDir.equals(dramaDir)) {
                File[] left = flagDir.listFiles();
                if (left == null || left.length == 0) flagDir.delete();
            }
        }
        Drama after = scanDrama(dramaDir);
        if (after != null && after.episodes.isEmpty() && loadStates(dramaDir).stream().noneMatch(CacheState::isActive)) {
            deleteRecursive(dramaDir);
        }
    }

    public static void deleteDrama(File dramaDir) {
        deleteRecursive(dramaDir);
    }

    public static long dirSize(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long size = 0;
        File[] files = f.listFiles();
        if (files != null) for (File c : files) size += dirSize(c);
        return size;
    }

    public static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] files = f.listFiles();
            if (files != null) for (File c : files) deleteRecursive(c);
        }
        f.delete();
    }

    public static List<File> listDramaDirs(File root) {
        File[] dirs = videoDir(root).listFiles(File::isDirectory);
        if (dirs == null) return Collections.emptyList();
        List<File> out = new ArrayList<>();
        Collections.addAll(out, dirs);
        return out;
    }
}
