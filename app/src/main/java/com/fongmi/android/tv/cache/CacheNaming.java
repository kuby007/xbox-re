package com.fongmi.android.tv.cache;

import java.util.regex.Pattern;

/**
 * 缓存文件命名（纯逻辑，无 Android 依赖，可 JVM 单测）。
 * 硬规则（liam 定）：可见名全人话，零 ID/哈希/时间戳/站点代码；
 * 集数补零保证文件管理排序 = 播放顺序；非法字符替换；超长截断保扩展名。
 */
public final class CacheNaming {

    private static final Pattern ILLEGAL = Pattern.compile("[/\\\\:*?\"<>|\\p{Cntrl}]");
    private static final Pattern EP_PREFIX = Pattern.compile("^(第\\s*\\d+\\s*[集话回期]|ep\\s*\\d+|e\\s*\\d+|\\d+)[\\s\\-_:：、.]*", Pattern.CASE_INSENSITIVE);
    private static final int MAX_FOLDER = 80;
    private static final int MAX_FILE_BASE = 110;

    private CacheNaming() {
    }

    /** 清洗单个路径段：非法字符换空格、多空格折叠、去首尾空格与尾点。 */
    public static String sanitize(String name) {
        if (name == null) return "";
        String s = ILLEGAL.matcher(name).replaceAll(" ");
        s = s.replaceAll("\\s+", " ").trim();
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1).trim();
        return s;
    }

    /** 截断到 max 字符（按 char 计，中文文件名远低于文件系统 255 字节上限）。 */
    public static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max).trim();
    }

    /** 剧目录名：剧名 (年份)；年份不是 4 位数字则不加。 */
    public static String dramaFolder(String title, String year) {
        String name = sanitize(title);
        if (name.isEmpty()) name = "未命名";
        name = truncate(name, MAX_FOLDER);
        if (year != null && year.trim().matches("\\d{4}")) return name + " (" + year.trim() + ")";
        return name;
    }

    /** 线路目录名。 */
    public static String flagFolder(String flag) {
        String name = sanitize(flag);
        return truncate(name.isEmpty() ? "默认线路" : name, 40);
    }

    /**
     * 源站集名是否有真实含义：纯数字、"第N集"、"EP01" 这类编号型名字返回 false（丢弃重编）；
     * 带真实标题文字（如 "第12集 大结局"、"番外篇"）返回去掉编号前缀后的标题，否则返回空串。
     */
    public static String meaningfulEpisodeTitle(String rawName) {
        if (rawName == null) return "";
        String s = sanitize(rawName);
        if (s.isEmpty()) return "";
        if (s.matches("\\d+")) return "";
        String rest = EP_PREFIX.matcher(s).replaceFirst("").trim();
        if (rest.isEmpty()) return "";
        if (rest.matches("\\d+")) return "";
        // 电影常见占位集名不算真实标题
        if (rest.equals("正片") || rest.equals("全集") || rest.equals("完整版") || rest.equals("高清") || rest.equalsIgnoreCase("HD")) return "";
        // 剩余部分至少要有一个非数字字符才算标题
        if (!rest.matches(".*[^\\d\\s].*")) return "";
        return rest;
    }

    /**
     * 集文件基础名（不含扩展名）：
     * 电视剧："剧名 - 第01集"（有真实集名追加 " - 集名"）；集数两位补零，总集数或序号 >99 用三位。
     * 电影（单集且集名无编号含义、index=0 且 total=1）：直接 "剧名"。
     */
    public static String episodeBase(String dramaTitle, int index, int total, String rawEpisodeName) {
        String drama = sanitize(dramaTitle);
        if (drama.isEmpty()) drama = "未命名";
        String title = meaningfulEpisodeTitle(rawEpisodeName);
        if (total <= 1 && title.isEmpty()) return truncate(drama, MAX_FILE_BASE);
        int num = index + 1;
        int pad = (total > 99 || num > 99) ? 3 : 2;
        StringBuilder sb = new StringBuilder();
        sb.append(drama).append(" - 第");
        String n = String.valueOf(num);
        for (int i = n.length(); i < pad; i++) sb.append('0');
        sb.append(n).append("集");
        if (!title.isEmpty()) sb.append(" - ").append(title);
        return truncate(sb.toString(), MAX_FILE_BASE);
    }

    /** 完整文件名：基础名 + 扩展名（扩展名带点，如 ".mp4"），截断时保扩展名。 */
    public static String fileName(String base, String ext) {
        String e = ext == null ? "" : ext;
        String b = truncate(sanitize(base), MAX_FILE_BASE);
        if (b.isEmpty()) b = "未命名";
        return b + e;
    }

    /** 从 URL 路径猜扩展名（".m3u8"/".mp4"/".ts" 等），猜不到返回空串。 */
    public static String extensionOf(String url) {
        if (url == null) return "";
        String path = url;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        int h = path.indexOf('#');
        if (h >= 0) path = path.substring(0, h);
        int slash = path.lastIndexOf('/');
        int dot = path.lastIndexOf('.');
        if (dot > slash && dot >= 0) {
            String ext = path.substring(dot).toLowerCase();
            if (ext.length() >= 2 && ext.length() <= 6 && ext.matches("\\.[a-z0-9]+")) return ext;
        }
        return "";
    }
}
