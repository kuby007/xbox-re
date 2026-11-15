package com.fongmi.android.tv.cache;

import android.Manifest;
import android.content.pm.PackageManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.github.catvod.net.OkHttp;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 缓存引擎（Android 层）：任务队列（串行）+ 状态落盘 + 通知 + 进程重启恢复。
 * 解析走既有解析链 SiteApi.playerContent（普通站与海阔同一入口，带 headers/extra），
 * 下载走既有 OkHttp 栈；m3u8/文件下载逻辑在纯逻辑下载器里。
 */
public final class CacheEngine {

    private static final int NOTIFY_ID = 9911;

    public interface Listener {
        void onTasksChanged();
    }

    private static class Loader {
        static final CacheEngine INSTANCE = new CacheEngine();
    }

    public static CacheEngine get() {
        return Loader.INSTANCE;
    }

    private static final class Task {
        final CacheState state;
        final File dramaDir;
        volatile boolean cancelled;
        volatile boolean running;
        Future<?> future;

        Task(CacheState state, File dramaDir) {
            this.state = state;
            this.dramaDir = dramaDir;
        }
    }

    private final Map<String, Task> tasks = new LinkedHashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "video-cache");
        t.setDaemon(true);
        return t;
    });
    private final CacheHttp http = new OkHttpImpl();
    private boolean restored;

    private CacheEngine() {
    }

    public void addListener(Listener listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void fireChanged() {
        App.post(() -> {
            for (Listener l : listeners) l.onTasksChanged();
        });
    }

    /** 恢复：扫全部已知根的 state 文件，未完成任务一律落为 PAUSED 等用户继续。 */
    public synchronized void restore() {
        if (restored) return;
        restored = true;
        for (File root : CacheConfig.get().getRoots()) {
            for (File dramaDir : CacheStore.listDramaDirs(root)) {
                for (CacheState state : CacheStore.loadStates(dramaDir)) {
                    if (state.isActive()) {
                        state.status = CacheState.PAUSED;
                        saveQuiet(state, dramaDir);
                    }
                    tasks.putIfAbsent(state.id(), new Task(state, dramaDir));
                }
            }
        }
    }

    public synchronized List<CacheState> snapshot() {
        restore();
        List<CacheState> out = new ArrayList<>();
        for (Task t : tasks.values()) out.add(t.state);
        return out;
    }

    public synchronized CacheState find(String siteKey, String vodId, int flagIndex, int episodeIndex) {
        restore();
        Task t = tasks.get(siteKey + "|" + vodId + "|" + flagIndex + "|" + episodeIndex);
        return t == null ? null : t.state;
    }

    /** 入队（新任务或继续 PAUSED/FAILED 的任务）。state 的剧目录按当前根计算。 */
    public void enqueue(CacheState state) {
        restore();
        File dramaDir = CacheStore.dramaDir(CacheConfig.get().getRoot(), state.title, state.year);
        synchronized (this) {
            Task existing = tasks.get(state.id());
            if (existing != null && existing.state.isActive()) return;
            Task task = new Task(state, dramaDir);
            tasks.put(state.id(), task);
            state.status = CacheState.QUEUED;
            state.error = "";
            saveQuiet(state, dramaDir);
            submit(task);
        }
        fireChanged();
    }

    public void resume(String id) {
        restore();
        synchronized (this) {
            Task task = tasks.get(id);
            if (task == null || task.state.isActive() || task.state.isDone()) return;
            task.state.status = CacheState.QUEUED;
            task.state.error = "";
            saveQuiet(task.state, task.dramaDir);
            submit(task);
        }
        fireChanged();
    }

    /** 暂停单个任务（协作式：当前分片/数据块走完即停，已下部分保留可续传）。 */
    public void pause(String id) {
        Task task;
        synchronized (this) {
            task = tasks.get(id);
        }
        if (task == null) return;
        task.cancelled = true;
        if (task.future != null) task.future.cancel(true);
        synchronized (this) {
            if (!task.state.isDone()) {
                task.state.status = CacheState.PAUSED;
                saveQuiet(task.state, task.dramaDir);
            }
        }
        updateNotification();
        fireChanged();
    }

    /** 关闭总开关时联动：全部进行中任务暂停 + 撤通知。 */
    public void pauseAll() {
        List<String> ids = new ArrayList<>();
        synchronized (this) {
            for (Task t : tasks.values()) if (t.state.isActive()) ids.add(t.state.id());
        }
        for (String id : ids) pause(id);
        cancelNotification();
        fireChanged();
    }

    /** 取消并删除半成品（供删除流程先停任务）。 */
    public void stopAndClean(String id) {
        Task task;
        synchronized (this) {
            task = tasks.remove(id);
        }
        if (task == null) return;
        task.cancelled = true;
        if (task.future != null) task.future.cancel(true);
        if (task.state.relPath != null && !task.state.relPath.isEmpty()) {
            CacheStore.deleteRecursive(new File(task.dramaDir, task.state.relPath));
            File parent = new File(task.dramaDir, task.state.relPath).getParentFile();
            if (parent != null) {
                File[] parts = parent.listFiles((d, n) -> n.endsWith(".part"));
                if (parts != null) for (File p : parts) p.delete();
            }
        }
        new File(CacheStore.stateDir(task.dramaDir), task.state.fileName()).delete();
        fireChanged();
    }

    private void submit(Task task) {
        task.cancelled = false;
        task.future = executor.submit(() -> run(task));
    }

    private void run(Task task) {
        CacheState state = task.state;
        task.running = true;
        state.status = CacheState.DOWNLOADING;
        saveQuiet(state, task.dramaDir);
        fireChanged();
        updateNotification();
        try {
            ensureDramaFiles(task);
            Result result = SiteApi.playerContent(state.siteKey, state.flag, state.episodeUrl);
            String url = result == null ? "" : result.getRealUrl();
            Map<String, String> headers = result == null ? null : result.getHeader();
            if (url == null || url.isEmpty()) throw new IOException(ResUtil.getString(R.string.cache_error_no_url));
            String flagFolder = CacheNaming.flagFolder(state.flag);
            String base = CacheNaming.episodeBase(state.title, state.episodeIndex, state.episodeCount, state.episodeName);
            File flagDir = new File(task.dramaDir, flagFolder);
            if (isM3u8(http, url, headers)) {
                state.kind = CacheState.KIND_M3U8;
                File epDir = new File(flagDir, base);
                state.relPath = flagFolder + "/" + base;
                saveQuiet(state, task.dramaDir);
                M3u8Downloader.Outcome outcome = M3u8Downloader.download(http, url, headers,
                        CacheConfig.get().getMinHeight(), CacheConfig.get().getMaxHeight(), epDir,
                        () -> task.cancelled,
                        (done, total) -> {
                            state.doneSegments = done;
                            state.totalSegments = total;
                            saveQuiet(state, task.dramaDir);
                            updateNotification();
                            fireChanged();
                        });
                state.totalSegments = outcome.segments;
                state.doneSegments = outcome.segments;
                state.totalBytes = outcome.bytes;
                state.quality = outcome.height > 0 ? CacheQuality.label(outcome.height) : "";
                state.belowMin = outcome.belowMin;
            } else {
                state.kind = CacheState.KIND_FILE;
                String ext = CacheNaming.extensionOf(url);
                if (ext.isEmpty() || ".m3u8".equals(ext)) ext = ".mp4";
                File target = new File(flagDir, base + ext);
                state.relPath = flagFolder + "/" + base + ext;
                saveQuiet(state, task.dramaDir);
                state.totalBytes = FileDownloader.download(http, url, headers, target, () -> task.cancelled, null);
            }
            if (task.cancelled) {
                state.status = CacheState.PAUSED;
            } else {
                state.status = CacheState.DONE;
                state.error = "";
            }
        } catch (Throwable e) {
            if (task.cancelled) {
                state.status = CacheState.PAUSED;
            } else {
                state.status = CacheState.FAILED;
                state.error = e.getMessage() == null ? String.valueOf(e) : e.getMessage();
            }
        } finally {
            task.running = false;
            saveQuiet(state, task.dramaDir);
            ensureInfo(task);
            updateNotification();
            fireChanged();
        }
    }

    /** 剧目录的 meta/封面/信息文件：入队首集时备齐，后续集完成时刷新信息。 */
    private void ensureDramaFiles(Task task) {
        try {
            CacheState state = task.state;
            Map<String, String> meta = CacheStore.readMeta(task.dramaDir);
            if (meta.isEmpty()) {
                meta.put("title", state.title);
                meta.put("year", state.year);
                meta.put("siteKey", state.siteKey);
                meta.put("vodId", state.vodId);
                meta.put("siteName", state.siteName);
                meta.put("pic", state.pic);
                CacheStore.writeMeta(task.dramaDir, meta);
            }
            File cover = new File(task.dramaDir, CacheStore.COVER_NAME);
            if (!cover.exists() && state.pic != null && state.pic.startsWith("http")) {
                try {
                    byte[] bytes = http.getBytes(state.pic, null);
                    if (bytes != null && bytes.length > 0) {
                        java.nio.file.Files.write(cover.toPath(), bytes);
                    }
                } catch (Exception ignored) {
                }
            }
            ensureInfo(task);
        } catch (Exception ignored) {
        }
    }

    private void ensureInfo(Task task) {
        try {
            CacheStore.writeInfo(task.dramaDir, CacheStore.readMeta(task.dramaDir), CacheStore.loadStates(task.dramaDir));
        } catch (Exception ignored) {
        }
    }

    /** 是否 m3u8：先看扩展名；无扩展名时探测首 2KB 是否以 #EXTM3U 开头（探测流随即关闭）。 */
    private boolean isM3u8(CacheHttp http, String url, Map<String, String> headers) {
        String ext = CacheNaming.extensionOf(url);
        if (".m3u8".equals(ext)) return true;
        if (!ext.isEmpty()) return false;
        try {
            CacheHttp.StreamResponse res = http.open(url, headers, 0);
            try {
                byte[] buf = new byte[2048];
                int n = 0;
                InputStream in = res.body;
                while (n < buf.length) {
                    int r = in.read(buf, n, buf.length - n);
                    if (r == -1) break;
                    n += r;
                    if (n >= 7) break;
                }
                String head = new String(buf, 0, Math.max(0, n), StandardCharsets.UTF_8);
                return head.contains("#EXTM3U");
            } finally {
                try {
                    res.body.close();
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            return false;
        }
    }

    private void saveQuiet(CacheState state, File dramaDir) {
        try {
            state.save(CacheStore.stateDir(dramaDir));
        } catch (Exception ignored) {
        }
    }

    // ===== 通知 =====

    private void updateNotification() {
        Task active = null;
        synchronized (this) {
            for (Task t : tasks.values()) if (t.state.isActive()) {
                active = t;
                break;
            }
        }
        if (active == null) {
            cancelNotification();
            return;
        }
        if (ContextCompat.checkSelfPermission(App.get(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        CacheState s = active.state;
        NotificationCompat.Builder builder = new NotificationCompat.Builder(App.get(), Notify.DEFAULT)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(ResUtil.getString(R.string.cache_notify_title, s.title))
                .setContentText(s.episodeName)
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (CacheState.KIND_M3U8.equals(s.kind) && s.totalSegments > 0) {
            builder.setProgress(s.totalSegments, s.doneSegments, false);
            builder.setContentText(s.episodeName + " " + s.doneSegments + "/" + s.totalSegments);
        } else {
            builder.setProgress(0, 0, true);
        }
        NotificationManagerCompat.from(App.get()).notify(NOTIFY_ID, builder.build());
    }

    private void cancelNotification() {
        try {
            NotificationManagerCompat.from(App.get()).cancel(NOTIFY_ID);
        } catch (Exception ignored) {
        }
    }

    // ===== OkHttp 实现（走既有栈，含代理总闸） =====

    private static final class OkHttpImpl implements CacheHttp {

        private okhttp3.OkHttpClient client() {
            return OkHttp.client();
        }

        private Request request(String url, Map<String, String> headers, long rangeFrom) {
            Request.Builder builder = new Request.Builder().url(url);
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) builder.header(e.getKey(), e.getValue());
                }
            }
            if (rangeFrom > 0) builder.header("Range", "bytes=" + rangeFrom + "-");
            return builder.build();
        }

        @Override
        public byte[] getBytes(String url, Map<String, String> headers) throws IOException {
            try (Response res = client().newCall(request(url, headers, 0)).execute()) {
                if (!res.isSuccessful()) throw new IOException("http " + res.code() + " for " + url);
                ResponseBody body = res.body();
                return body == null ? new byte[0] : body.bytes();
            }
        }

        @Override
        public String getText(String url, Map<String, String> headers) throws IOException {
            try (Response res = client().newCall(request(url, headers, 0)).execute()) {
                if (!res.isSuccessful()) throw new IOException("http " + res.code() + " for " + url);
                ResponseBody body = res.body();
                return body == null ? "" : body.string();
            }
        }

        @Override
        public StreamResponse open(String url, Map<String, String> headers, long rangeFrom) throws IOException {
            Response res = client().newCall(request(url, headers, rangeFrom)).execute();
            ResponseBody body = res.body();
            if (body == null) {
                res.close();
                throw new IOException("empty body for " + url);
            }
            return new StreamResponse(res.code(), body.contentLength(), body.byteStream());
        }
    }
}
