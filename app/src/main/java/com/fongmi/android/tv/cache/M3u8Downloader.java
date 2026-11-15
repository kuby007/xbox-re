package com.fongmi.android.tv.cache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * m3u8 下载器（纯逻辑 + CacheHttp 抽象）：主列表选档 → 分片并发下载（已下跳过，天然断点续传）
 * → key/初始化段落地 → 重写本地 index.m3u8。AES-128 分片保持加密原样，本地列表引用本地 key，
 * 播放器（ExoPlayer HLS）播放时解密，与在线播放同路径。
 */
public final class M3u8Downloader {

    public static final String INDEX_NAME = "index.m3u8";
    public static final String KEY_NAME = "key.key";
    /** 主列表嵌套深度上限：变体仍是主列表时递归再选一层，最多 2 层，防自环/多层环。 */
    private static final int MAX_MASTER_DEPTH = 2;

    public static final class Outcome {
        public int height;
        public long bandwidth;
        public boolean belowMin;
        public int segments;
        public long bytes;
    }

    public interface Listener {
        void onSegment(int done, int total);
    }

    private M3u8Downloader() {
    }

    public static Outcome download(CacheHttp http, String playlistUrl, Map<String, String> headers, Object tag,
                                   int minHeight, int maxHeight, File outDir,
                                   CacheHttp.CancelFlag cancel, Listener listener) throws IOException {
        if (!outDir.exists() && !outDir.mkdirs()) throw new IOException("cannot create dir: " + outDir);
        String text = http.getText(playlistUrl, headers, tag);
        if (!M3u8.isPlaylist(text)) throw new IOException("not an m3u8 playlist");
        Outcome outcome = new Outcome();
        String mediaText = text;
        String mediaUrl = playlistUrl;
        // 主列表选档：选中的变体仍是主列表时按同一画质上下限再选一层（深度上限防环）；
        // outcome 的画质/belowMin 以最终落到媒体列表的那一层选档为准。
        int depth = 0;
        while (M3u8.isMaster(mediaText)) {
            if (++depth > MAX_MASTER_DEPTH) throw new IOException("master playlist nested too deep");
            List<M3u8.Variant> variants = M3u8.parseMaster(mediaText, mediaUrl);
            M3u8.Selection sel = M3u8.selectVariant(variants, minHeight, maxHeight);
            if (sel.variant == null) throw new IOException("no variant in master playlist");
            outcome.height = sel.variant.height;
            outcome.bandwidth = sel.variant.bandwidth;
            outcome.belowMin = sel.belowMin;
            mediaUrl = sel.variant.uri;
            mediaText = http.getText(mediaUrl, headers, tag);
            if (!M3u8.isPlaylist(mediaText)) throw new IOException("not an m3u8 playlist");
        }
        M3u8.Media media = M3u8.parseMedia(mediaText, mediaUrl);
        if (media.segments.isEmpty()) throw new IOException("no segments in playlist");
        outcome.segments = media.segments.size();

        // key（AES-128）：先落地，本地列表引用本地 key
        String keyFile = null;
        if (media.keyUri != null && !"NONE".equalsIgnoreCase(media.keyMethod)) {
            byte[] key = http.getBytes(media.keyUri, headers, tag);
            Files.write(new File(outDir, KEY_NAME).toPath(), key);
            keyFile = KEY_NAME;
            outcome.bytes += key.length;
        }
        // fMP4 初始化段
        String initFile = null;
        if (media.initUri != null) {
            String ext = CacheNaming.extensionOf(media.initUri);
            initFile = "init" + (ext.isEmpty() ? ".mp4" : ext);
            File target = new File(outDir, initFile);
            if (!target.exists() || target.length() == 0) {
                outcome.bytes += FileDownloader.downloadTo(http, media.initUri, headers, target, tag, cancel);
            } else {
                outcome.bytes += target.length();
            }
        }

        // 分片并发下载
        List<String> segmentFiles = new ArrayList<>();
        for (int i = 0; i < media.segments.size(); i++) {
            String ext = CacheNaming.extensionOf(media.segments.get(i));
            segmentFiles.add(String.format("seg%04d%s", i + 1, ext.isEmpty() ? ".ts" : ext));
        }
        AtomicInteger done = new AtomicInteger();
        AtomicLong bytes = new AtomicLong(outcome.bytes);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < media.segments.size(); i++) {
                final int index = i;
                futures.add(pool.submit(() -> {
                    if (cancel != null && cancel.isCancelled()) return null;
                    File target = new File(outDir, segmentFiles.get(index));
                    if (target.exists() && target.length() > 0) {
                        bytes.addAndGet(target.length());
                    } else {
                        bytes.addAndGet(FileDownloader.downloadTo(http, media.segments.get(index), headers, target, tag, cancel));
                    }
                    int d = done.incrementAndGet();
                    if (listener != null) listener.onSegment(d, media.segments.size());
                    return null;
                }));
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (Exception e) {
                    throw new IOException("segment download failed: " + e.getMessage(), e);
                }
            }
        } finally {
            pool.shutdownNow();
        }
        if (cancel != null && cancel.isCancelled()) throw new IOException("cancelled");
        outcome.bytes = bytes.get();

        // 重写本地列表（全部就绪才写 index.m3u8，它的存在 = 本集缓存完成）
        String local = M3u8.buildLocal(mediaText, segmentFiles, keyFile, initFile);
        File tmp = new File(outDir, INDEX_NAME + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(local.getBytes(StandardCharsets.UTF_8));
        }
        File index = new File(outDir, INDEX_NAME);
        if (index.exists() && !index.delete()) throw new IOException("cannot replace index");
        if (!tmp.renameTo(index)) throw new IOException("cannot write index.m3u8");
        return outcome;
    }

    /** 工具：把流写满一个文件（供 FileDownloader 复用）。 */
    static long writeStream(InputStream in, File file, boolean append, CacheHttp.CancelFlag cancel) throws IOException {
        long total = 0;
        try (FileOutputStream out = new FileOutputStream(file, append)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (cancel != null && cancel.isCancelled()) throw new IOException("cancelled");
                out.write(buf, 0, n);
                total += n;
            }
        }
        return total;
    }
}
