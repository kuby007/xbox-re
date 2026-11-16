package com.fongmi.android.tv.cache;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * m3u8 解析（纯逻辑，无 Android 依赖，可 JVM 单测）。
 * 支持：主列表多码率、相对地址、AES-128 加密（EXT-X-KEY）、fMP4 初始化段（EXT-X-MAP）。
 */
public final class M3u8 {

    private M3u8() {
    }

    public static final class Variant {
        public String uri;
        public long bandwidth;
        public int width;
        public int height;
    }

    public static final class Media {
        public final List<String> segments = new ArrayList<>();
        public String keyMethod = "";
        public String keyUri;
        public String initUri;
        public boolean endList;
    }

    public static boolean isMaster(String text) {
        return text != null && text.contains("#EXT-X-STREAM-INF");
    }

    public static boolean isPlaylist(String text) {
        return text != null && text.contains("#EXTM3U");
    }

    /** 相对地址解析为绝对地址（基于播放列表自身 URL）。 */
    public static String resolve(String base, String ref) {
        if (ref == null) return "";
        ref = ref.trim();
        if (ref.isEmpty()) return "";
        try {
            return URI.create(base).resolve(ref).toString();
        } catch (Exception e) {
            return ref;
        }
    }

    public static List<Variant> parseMaster(String text, String baseUri) {
        List<Variant> out = new ArrayList<>();
        if (text == null) return out;
        String[] lines = text.split("\\R");
        Variant current = null;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                current = new Variant();
                String bw = attr(line, "BANDWIDTH");
                if (bw != null) try {
                    current.bandwidth = Long.parseLong(bw);
                } catch (Exception ignored) {
                }
                String res = attr(line, "RESOLUTION");
                if (res != null) {
                    int x = res.toLowerCase().indexOf('x');
                    if (x > 0) {
                        try {
                            current.width = Integer.parseInt(res.substring(0, x).trim());
                            current.height = Integer.parseInt(res.substring(x + 1).trim());
                        } catch (Exception ignored) {
                        }
                    }
                }
            } else if (!line.isEmpty() && !line.startsWith("#") && current != null) {
                current.uri = resolve(baseUri, line);
                out.add(current);
                current = null;
            }
        }
        return out;
    }

    /**
     * 默认档：主列表的第一档。播放器（ExoPlayer 自适应选轨）在宿主侧没有可复用的
     * 选档方法，离线下载按「解析返回什么就下什么」口径取主列表第一档
     * （HLS 源站通常把推荐档放在第一位，播放器冷启也从第一档附近起播）。
     */
    public static Variant firstVariant(List<Variant> variants) {
        return variants == null || variants.isEmpty() ? null : variants.get(0);
    }

    public static Media parseMedia(String text, String baseUri) {
        Media media = new Media();
        if (text == null) return media;
        for (String raw : text.split("\\R")) {
            String line = raw.trim();
            if (line.startsWith("#EXT-X-KEY")) {
                String method = attr(line, "METHOD");
                media.keyMethod = method == null ? "" : method;
                String uri = attr(line, "URI");
                media.keyUri = uri == null ? null : resolve(baseUri, uri);
            } else if (line.startsWith("#EXT-X-MAP")) {
                String uri = attr(line, "URI");
                media.initUri = uri == null ? null : resolve(baseUri, uri);
            } else if (line.equals("#EXT-X-ENDLIST")) {
                media.endList = true;
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                media.segments.add(resolve(baseUri, line));
            }
        }
        return media;
    }

    /**
     * 生成本地播放列表：分片行替换为本地文件名（按顺序），KEY 的 URI 替换为本地 key 文件名，
     * MAP 的 URI 替换为本地初始化段文件名；其余标签原样保留。
     */
    public static String buildLocal(String text, List<String> segmentFiles, String keyFile, String initFile) {
        StringBuilder sb = new StringBuilder();
        int seg = 0;
        for (String raw : text.split("\\R")) {
            String line = raw.trim();
            if (line.startsWith("#EXT-X-KEY") && keyFile != null) {
                sb.append(replaceUri(line, keyFile)).append('\n');
            } else if (line.startsWith("#EXT-X-MAP") && initFile != null) {
                sb.append(replaceUri(line, initFile)).append('\n');
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                if (seg < segmentFiles.size()) sb.append(segmentFiles.get(seg++)).append('\n');
            } else {
                sb.append(raw).append('\n');
            }
        }
        return sb.toString();
    }

    private static final Pattern URI_ATTR = Pattern.compile("URI=\"[^\"]*\"");

    private static String replaceUri(String line, String value) {
        Matcher m = URI_ATTR.matcher(line);
        return m.find() ? m.replaceFirst("URI=\"" + value + "\"") : line;
    }

    private static String attr(String line, String name) {
        Matcher m = Pattern.compile(name + "=\"([^\"]*)\"").matcher(line);
        if (m.find()) return m.group(1);
        m = Pattern.compile(name + "=([^,\\s]+)").matcher(line);
        return m.find() ? m.group(1) : null;
    }
}
