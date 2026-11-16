package com.fongmi.android.tv.cache;

import java.io.File;
import java.io.IOException;
import java.util.Map;

/**
 * 单文件下载（纯逻辑）：.part 临时文件 + Range 断点续传，完成才改正式名。
 * 服务器忽略 Range（返回 200）时自动整文件重下，不拼坏文件。
 */
public final class FileDownloader {

    private FileDownloader() {
    }

    /** 下载到 target 本身（无 .part 语义，供 m3u8 分片/key/init 用：写 .part 再改名，半截不算数）。 */
    public static long downloadTo(CacheHttp http, String url, Map<String, String> headers, File target, Object tag, CacheHttp.CancelFlag cancel) throws IOException {
        File part = new File(target.getParentFile(), target.getName() + ".part");
        long written = transfer(http, url, headers, part, tag, cancel);
        if (target.exists() && !target.delete()) throw new IOException("cannot replace: " + target);
        if (!part.renameTo(target)) throw new IOException("cannot rename part: " + target);
        return written;
    }

    /** 下载到 target：.part 续传，完成改正式名，返回文件总字节。 */
    public static long download(CacheHttp http, String url, Map<String, String> headers, File target, Object tag, CacheHttp.CancelFlag cancel, CacheHttp.Progress progress) throws IOException {
        return download(http, url, headers, target, tag, cancel, progress, null);
    }

    /**
     * 同上，另以 expectedSink 回报期望总字节（响应 Content-Length 口径：
     * 206 续传 = 已下 + 本次长度；200 全量 = 本次长度；未知 = -1），供进度百分比。
     */
    public static long download(CacheHttp http, String url, Map<String, String> headers, File target, Object tag, CacheHttp.CancelFlag cancel, CacheHttp.Progress progress, java.util.function.LongConsumer expectedSink) throws IOException {
        File part = new File(target.getParentFile(), target.getName() + ".part");
        long total = transferResume(http, url, headers, part, tag, cancel, progress, expectedSink);
        if (target.exists() && !target.delete()) throw new IOException("cannot replace: " + target);
        if (!part.renameTo(target)) throw new IOException("cannot rename part: " + target);
        return total;
    }

    private static long transfer(CacheHttp http, String url, Map<String, String> headers, File part, Object tag, CacheHttp.CancelFlag cancel) throws IOException {
        if (part.getParentFile() != null && !part.getParentFile().exists()) part.getParentFile().mkdirs();
        CacheHttp.StreamResponse res = http.open(url, headers, 0, tag);
        try {
            if (res.status < 200 || res.status >= 300) throw new IOException("http " + res.status + " for " + url);
            return M3u8Downloader.writeStream(res.body, part, false, cancel);
        } finally {
            try {
                res.body.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static long transferResume(CacheHttp http, String url, Map<String, String> headers, File part, Object tag, CacheHttp.CancelFlag cancel, CacheHttp.Progress progress, java.util.function.LongConsumer expectedSink) throws IOException {
        if (part.getParentFile() != null && !part.getParentFile().exists()) part.getParentFile().mkdirs();
        long resumeFrom = part.exists() ? part.length() : 0;
        CacheHttp.StreamResponse res = http.open(url, headers, resumeFrom, tag);
        try {
            boolean append;
            if (resumeFrom > 0 && res.status == 206) {
                append = true;
            } else if (res.status >= 200 && res.status < 300) {
                append = false; // 服务器忽略 Range：整段重下
                resumeFrom = 0;
            } else {
                throw new IOException("http " + res.status + " for " + url);
            }
            if (expectedSink != null) expectedSink.accept(res.contentLength < 0 ? -1 : (append ? resumeFrom : 0) + res.contentLength);
            // 进度由调用方按 .part 文件长度轮询，不在此包流
            long total = M3u8Downloader.writeStream(res.body, part, append, cancel);
            return (append ? resumeFrom : 0) + total;
        } finally {
            try {
                res.body.close();
            } catch (Exception ignored) {
            }
        }
    }
}
