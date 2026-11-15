package com.fongmi.android.tv.cache;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * m3u8 解析与选档（纯逻辑，无 Android 依赖，可 JVM 单测）。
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

    public static final class Selection {
        public Variant variant;
        public boolean belowMin;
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
     * 选档（定稿算法）：选不超过最高档的最高一档；全部档位都高于最高则选最低档；
     * 选出档位仍低于最低（源站最高就低于下限）时 belowMin=true（照下最高档并标注）。
     * 无分辨率信息时按码率同理（阈值按高度近似映射不可靠，故码率路径只在全部无高度时按码率取最高≤上限档，
     * 上限换算：1080P≈8Mbps、720P≈4Mbps、480P≈2Mbps）。
     */
    public static Selection selectVariant(List<Variant> variants, int minHeight, int maxHeight) {
        Selection sel = new Selection();
        if (variants == null || variants.isEmpty()) return sel;
        boolean anyHeight = false;
        for (Variant v : variants) if (v.height > 0) anyHeight = true;
        Variant best = null;
        if (anyHeight) {
            // 不超过上限的最高档
            for (Variant v : variants) {
                if (v.height <= 0) continue;
                if (maxHeight > 0 && v.height > maxHeight) continue;
                if (best == null || v.height > best.height || (v.height == best.height && v.bandwidth > best.bandwidth)) best = v;
            }
            if (best == null) {
                // 全部高于上限 → 最低档
                for (Variant v : variants) {
                    if (v.height <= 0) continue;
                    if (best == null || v.height < best.height) best = v;
                }
            }
            if (best == null) best = variants.get(0);
            sel.variant = best;
            sel.belowMin = minHeight > 0 && best.height > 0 && best.height < minHeight;
            return sel;
        }
        long maxBw = maxHeight <= 0 ? Long.MAX_VALUE : (maxHeight >= 1080 ? 8_000_000L : maxHeight >= 720 ? 4_000_000L : 2_000_000L);
        for (Variant v : variants) {
            if (v.bandwidth > maxBw) continue;
            if (best == null || v.bandwidth > best.bandwidth) best = v;
        }
        if (best == null) {
            for (Variant v : variants) if (best == null || v.bandwidth < best.bandwidth) best = v;
        }
        sel.variant = best;
        sel.belowMin = false;
        return sel;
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
