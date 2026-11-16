package com.fongmi.android.tv.cache;

import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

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
 * 缓存引擎（Android 层）：任务队列 + 状态落盘 + 前台服务常驻通知 + 进程重启自动续。
 * 解析走既有解析链 SiteApi.playerContent（普通站与海阔同一入口，带 headers/extra），
 * 下载与播放共用 OkHttp.player() 客户端（同一代理总闸与请求头环境）；
 * 任务执行由 CacheService 前台服务承载，退出任何页面都不停；
 * 停止条件只有：流量且仅WiFi 开启、缓存空间上限已满、设备存储不足、进程被杀/强停。
 * m3u8/文件下载逻辑在纯逻辑下载器里。
 */
public final class CacheEngine {

    static final int NOTIFY_ID = 9911;

    /** 自动暂停拦截原因（与 CacheState.blockReason 落盘值一致）。 */
    public static final String BLOCK_WIFI = "wifi";
    public static final String BLOCK_SPACE = "space";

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
        /** 实时速度（字节/秒，1 秒采样 + 平滑），供选集列表显示；非运行期为 0。 */
        volatile long speedBps;
        volatile long liveBytes = -1;
        long sampleBytes = -1;
        long sampleTime;

        Task(CacheState state, File dramaDir) {
            this.state = state;
            this.dramaDir = dramaDir;
        }
    }

    public enum EnqueueResult {
        OK, EXISTS, WIFI_BLOCKED, SPACE_BLOCKED
    }

    private final Map<String, Task> tasks = new LinkedHashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    // 线程池上限 3，实际并发由 CacheConfig 的同时任务数（1/2/3）经闸门动态控制
    private final ExecutorService executor = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "video-cache");
        t.setDaemon(true);
        return t;
    });
    private final Object gateLock = new Object();
    private int runningCount;
    private final CacheHttp http = new OkHttpImpl();
    private boolean restored;
    /** 进程被杀前处于 QUEUED/DOWNLOADING 的任务（重启自动续候选），restore 时收集。 */
    private final List<Task> restoredCandidates = new ArrayList<>();
    private boolean tickerRunning;
    private ConnectivityManager.NetworkCallback networkCallback;
    private boolean watching;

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

    /**
     * 恢复：扫全部已知根的 state 文件建任务表。进程被杀前处于 QUEUED/DOWNLOADING 的
     * 任务记入自动续候选（由 resumeRestored 在启动时按条件续下）；总开关关闭时
     * 候选直接落 PAUSED（与「关总开关全暂停」口径一致）。用户手动暂停（PAUSED 落盘）
     * 与失败任务不自动续。
     */
    public synchronized void restore() {
        if (restored) return;
        restored = true;
        boolean enabled = CacheConfig.get().isEnabled();
        for (File root : CacheConfig.get().getRoots()) {
            for (File dramaDir : CacheStore.listDramaDirs(root)) {
                for (CacheState state : CacheStore.loadStates(dramaDir)) {
                    Task task = new Task(state, dramaDir);
                    if (tasks.putIfAbsent(state.id(), task) == null && state.isActive()) {
                        if (enabled) {
                            restoredCandidates.add(task);
                        } else {
                            state.status = CacheState.PAUSED;
                            saveQuiet(state, dramaDir);
                        }
                    }
                }
            }
        }
    }

    /**
     * 启动自动续（App 后台服务启动时调）：候选任务逐个过拦截门——
     * 仅WiFi 拦截 → PAUSED + blockReason=wifi 待网络恢复；空间上限拦截（无进度新任务）
     * → PAUSED + blockReason=space 待空间释放；其余直接重新入队开跑（前台服务随之拉起）。
     */
    public void resumeRestored() {
        List<Task> candidates;
        synchronized (this) {
            restore();
            candidates = new ArrayList<>(restoredCandidates);
            restoredCandidates.clear();
        }
        if (candidates.isEmpty() || !CacheConfig.get().isEnabled()) return;
        boolean wifiBlocked = isWifiBlocked();
        boolean spaceBlocked = isSpaceBlocked();
        for (Task task : candidates) {
            synchronized (this) {
                if (!task.state.isActive()) continue;
                if (wifiBlocked) {
                    task.state.status = CacheState.PAUSED;
                    task.state.blockReason = BLOCK_WIFI;
                    saveQuiet(task.state, task.dramaDir);
                    ensureWatch();
                } else if (spaceBlocked && task.state.doneSegments == 0 && task.state.totalBytes == 0) {
                    task.state.status = CacheState.PAUSED;
                    task.state.blockReason = BLOCK_SPACE;
                    task.state.error = ResUtil.getString(R.string.cache_space_blocked);
                    saveQuiet(task.state, task.dramaDir);
                } else {
                    task.state.status = CacheState.QUEUED;
                    task.state.blockReason = "";
                    task.state.error = "";
                    saveQuiet(task.state, task.dramaDir);
                    submit(task);
                }
            }
        }
        fireChanged();
        updateNotification();
    }

    /**
     * 条件恢复自动续：被拦截自动暂停（blockReason=wifi/space）的任务，在拦截条件
     * 解除时自动继续。触发点：网络切回 WiFi、外部删文件后（notifyExternalChange）、
     * 弹窗改设置后。用户手动暂停（blockReason 为空）永不被这里拉起。
     */
    public void resumeBlocked() {
        if (!CacheConfig.get().isEnabled()) return;
        List<Task> targets = new ArrayList<>();
        synchronized (this) {
            restore();
            for (Task t : tasks.values()) {
                if (!CacheState.PAUSED.equals(t.state.status)) continue;
                if (BLOCK_WIFI.equals(t.state.blockReason) && !isWifiBlocked()) targets.add(t);
                else if (BLOCK_SPACE.equals(t.state.blockReason) && !isSpaceBlocked()) targets.add(t);
            }
        }
        for (Task t : targets) resumeTask(t);
        if (!targets.isEmpty()) {
            fireChanged();
            updateNotification();
        }
    }

    /** 内部续跑（调用方已过拦截判定）：置 QUEUED、清拦截标记、提交执行。 */
    private boolean resumeTask(Task task) {
        synchronized (this) {
            if (task.state.isActive() || task.state.isDone()) return false;
            task.state.status = CacheState.QUEUED;
            task.state.blockReason = "";
            task.state.error = "";
            saveQuiet(task.state, task.dramaDir);
            submit(task);
        }
        return true;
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

    /**
     * 入队。拦截口径（定稿）：仅 WiFi 开启且当前不是 WiFi → 任务不入队（WIFI_BLOCKED）；
     * 已达空间上限 → 停新任务（SPACE_BLOCKED）；绝不自动删已有文件腾空间。
     */
    public EnqueueResult enqueue(CacheState state) {
        restore();
        if (isWifiBlocked()) return EnqueueResult.WIFI_BLOCKED;
        if (isSpaceBlocked()) return EnqueueResult.SPACE_BLOCKED;
        File dramaDir = CacheStore.dramaDir(CacheConfig.get().getRoot(), state.title, state.year);
        synchronized (this) {
            Task existing = tasks.get(state.id());
            if (existing != null && existing.state.isActive()) return EnqueueResult.EXISTS;
            Task task = new Task(state, dramaDir);
            tasks.put(state.id(), task);
            state.status = CacheState.QUEUED;
            state.error = "";
            saveQuiet(state, dramaDir);
            submit(task);
        }
        fireChanged();
        return EnqueueResult.OK;
    }

    public EnqueueResult resume(String id) {
        restore();
        if (isWifiBlocked()) return EnqueueResult.WIFI_BLOCKED;
        Task task;
        synchronized (this) {
            task = tasks.get(id);
        }
        if (task == null || !resumeTask(task)) return EnqueueResult.EXISTS;
        fireChanged();
        return EnqueueResult.OK;
    }

    public boolean isWifiBlocked() {
        return CacheConfig.get().isWifiOnly() && !isOnWifi();
    }

    public boolean isSpaceBlocked() {
        long limit = CacheConfig.get().getSpaceLimitBytes();
        return limit > 0 && currentUsageBytes() >= limit;
    }

    private boolean isOnWifi() {
        try {
            ConnectivityManager cm = (ConnectivityManager) App.get().getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network network = cm.getActiveNetwork();
            if (network == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception e) {
            return false;
        }
    }

    /** 当前总占用：全部已知根 video 目录的实际大小（含未完成的分片/.part）。 */
    public long currentUsageBytes() {
        long total = 0;
        for (File root : CacheConfig.get().getRoots()) total += CacheStore.dirSize(CacheStore.videoDir(root));
        return total;
    }

    /** 已缓存集数：全部已知根扫盘得到的成品集数。 */
    public int cachedEpisodeCount() {
        int count = 0;
        for (File root : CacheConfig.get().getRoots()) {
            for (CacheStore.Drama drama : CacheStore.scan(root)) count += drama.episodes.size();
        }
        return count;
    }

    /** 外部（文件管理/设置页）改动后通知各页面刷新，并顺带检查空间拦截是否已解除。 */
    public void notifyExternalChange() {
        fireChanged();
        resumeBlocked();
    }

    /** 清空全部缓存：先停并清任务，再删全部剧目录（调用方须在后台线程）。 */
    public void clearAll() {
        List<String> ids = new ArrayList<>();
        synchronized (this) {
            ids.addAll(tasks.keySet());
        }
        for (String id : ids) stopAndClean(id);
        for (File root : CacheConfig.get().getRoots()) {
            for (File dir : CacheStore.listDramaDirs(root)) CacheStore.deleteDrama(dir);
        }
        updateNotification();
        fireChanged();
    }

    /** 暂停单个任务（用户手动）：先取消在途 HTTP 连接（近即时生效），CancelFlag 块边界检查兜底；已下部分保留可续传。手动暂停清拦截标记，永不自动续。 */
    public void pause(String id) {
        Task task;
        synchronized (this) {
            task = tasks.get(id);
        }
        if (task == null) return;
        cancelInFlight(task);
        synchronized (this) {
            if (!task.state.isDone()) {
                task.state.status = CacheState.PAUSED;
                task.state.blockReason = "";
                saveQuiet(task.state, task.dramaDir);
            }
        }
        task.speedBps = 0;
        updateNotification();
        fireChanged();
        releaseWatchIfIdle();
    }

    /** 关闭总开关时联动：全部进行中任务暂停 + 停前台服务撤通知。 */
    public void pauseAll() {
        List<String> ids = new ArrayList<>();
        synchronized (this) {
            for (Task t : tasks.values()) if (t.state.isActive()) ids.add(t.state.id());
        }
        for (String id : ids) pause(id);
        updateNotification();
        fireChanged();
    }

    /** 取消并删除半成品（供删除流程先停任务）。 */
    public void stopAndClean(String id) {
        Task task;
        synchronized (this) {
            task = tasks.remove(id);
        }
        if (task == null) return;
        cancelInFlight(task);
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
        releaseWatchIfIdle();
    }

    /** 标记取消 + 取消该任务（以 Task 为 tag）的全部在途连接 + 中断任务线程。 */
    private void cancelInFlight(Task task) {
        task.cancelled = true;
        http.cancelTagged(task);
        if (task.future != null) task.future.cancel(true);
    }

    private void submit(Task task) {
        task.cancelled = false;
        ensureWatch();
        ensureTicker();
        task.future = executor.submit(() -> run(task));
    }

    // ===== 实时速度采样（1 秒节拍）：按任务在盘字节增量算速率，两次采样平滑，避免列表抖动 =====

    private void ensureTicker() {
        synchronized (this) {
            if (tickerRunning) return;
            tickerRunning = true;
        }
        App.post(this::tick, 1000);
    }

    private void tick() {
        boolean anyRunning = false;
        long now = System.currentTimeMillis();
        synchronized (this) {
            for (Task t : tasks.values()) {
                if (!t.running) {
                    t.speedBps = 0;
                    continue;
                }
                anyRunning = true;
                long bytes = diskBytes(t);
                t.liveBytes = bytes;
                if (t.sampleTime > 0 && bytes >= 0) {
                    double dt = (now - t.sampleTime) / 1000.0;
                    if (dt > 0.2) {
                        long delta = bytes - t.sampleBytes;
                        long inst = delta < 0 ? 0 : (long) (delta / dt);
                        t.speedBps = t.speedBps == 0 ? inst : (t.speedBps + inst) / 2;
                    }
                }
                if (bytes >= 0) {
                    t.sampleBytes = bytes;
                    t.sampleTime = now;
                }
            }
        }
        if (anyRunning) {
            fireChanged();
            App.post(this::tick, 1000);
        } else {
            synchronized (this) {
                tickerRunning = false;
            }
        }
    }

    /** 任务当前在盘字节：单文件看 .part（完成改名后看成品），m3u8 看整集目录。 */
    private long diskBytes(Task t) {
        try {
            CacheState s = t.state;
            if (s.relPath == null || s.relPath.isEmpty()) return -1;
            File target = new File(t.dramaDir, s.relPath);
            if (CacheState.KIND_FILE.equals(s.kind)) {
                File part = new File(target.getParentFile(), target.getName() + ".part");
                if (part.exists()) return part.length();
                return target.exists() ? target.length() : s.totalBytes;
            }
            return target.isDirectory() ? CacheStore.dirSize(target) : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    /** 某任务的实时速度（字节/秒），无任务/未运行返回 0。 */
    public long speedOf(String id) {
        synchronized (this) {
            Task t = tasks.get(id);
            return t == null ? 0 : t.speedBps;
        }
    }

    /** 某任务的实时在盘字节（单文件进度百分比用），未知返回 -1。 */
    public long liveBytesOf(String id) {
        synchronized (this) {
            Task t = tasks.get(id);
            return t == null ? -1 : t.liveBytes;
        }
    }

    // ===== 网络变化监听（「仅 WiFi」开启时，下载中途切到计费网络自动暂停；切回 WiFi 自动续） =====
    // 注册与注销配对：有进行中任务才注册（submit 时），无进行中任务即注销（暂停/完成/删除后检查），
    // 与宿主 PlaybackSystemConditionMonitor 同款 registerDefaultNetworkCallback 口径。

    private void ensureWatch() {
        synchronized (this) {
            if (watching) return;
            try {
                ConnectivityManager cm = (ConnectivityManager) App.get().getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
                if (cm == null) return;
                if (networkCallback == null) networkCallback = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                        // 判定与入队拦截同口径：默认网络不带 WIFI 传输 = 已切到流量
                        if (!CacheConfig.get().isWifiOnly()) return;
                        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) onMeteredNetwork();
                        else resumeBlocked();
                    }

                    @Override
                    public void onAvailable(Network network) {
                        resumeBlocked();
                    }

                    @Override
                    public void onLost(Network network) {
                        if (CacheConfig.get().isWifiOnly()) onMeteredNetwork();
                    }
                };
                cm.registerDefaultNetworkCallback(networkCallback);
                watching = true;
            } catch (Exception ignored) {
            }
        }
    }

    private void releaseWatchIfIdle() {
        synchronized (this) {
            if (!watching) return;
            for (Task t : tasks.values()) {
                if (t.state.isActive()) return;
                // 还有 WiFi 拦截中的任务时保持监听：切回 WiFi 要靠回调自动续
                if (BLOCK_WIFI.equals(t.state.blockReason)) return;
            }
            try {
                ConnectivityManager cm = (ConnectivityManager) App.get().getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
                if (cm != null && networkCallback != null) cm.unregisterNetworkCallback(networkCallback);
            } catch (Exception ignored) {
            }
            watching = false;
        }
    }

    /**
     * 切到计费网络：进行中任务全部暂停并标记 blockReason=wifi（区别于用户手动暂停），
     * 网络切回 WiFi 时由 resumeBlocked 自动续（S9 的「不自动恢复」口径已被二轮定稿推翻）。
     */
    private void onMeteredNetwork() {
        List<Task> active = new ArrayList<>();
        synchronized (this) {
            for (Task t : tasks.values()) if (t.state.isActive()) active.add(t);
        }
        if (active.isEmpty()) return;
        pauseAll();
        synchronized (this) {
            for (Task t : active) {
                if (!t.state.isDone()) {
                    t.state.blockReason = BLOCK_WIFI;
                    saveQuiet(t.state, t.dramaDir);
                }
            }
        }
        // pauseAll 过程中监听可能已被 releaseWatchIfIdle 注销，标记完重新挂上，保证切回 WiFi 能自动续
        ensureWatch();
        fireChanged();
    }

    /** 并发闸门：同时运行数不超过设置的同时任务数（改设置对排队中的任务即时生效）。 */
    private boolean acquireSlot(Task task) {
        synchronized (gateLock) {
            while (runningCount >= Math.max(1, CacheConfig.get().getMaxTasks())) {
                if (task.cancelled) return false;
                try {
                    gateLock.wait(500);
                } catch (InterruptedException e) {
                    return false;
                }
            }
            if (task.cancelled) return false;
            runningCount++;
            return true;
        }
    }

    private void releaseSlot() {
        synchronized (gateLock) {
            if (runningCount > 0) runningCount--;
            gateLock.notifyAll();
        }
    }

    private void run(Task task) {
        CacheState state = task.state;
        if (!acquireSlot(task)) {
            state.status = CacheState.PAUSED;
            saveQuiet(state, task.dramaDir);
            fireChanged();
            return;
        }
        task.running = true;
        state.status = CacheState.DOWNLOADING;
        saveQuiet(state, task.dramaDir);
        fireChanged();
        updateNotification();
        try {
            // 排队期间空间可能已被先行任务吃满：全新任务开跑前再查一次（已有进度的续传不拦）
            if (state.doneSegments == 0 && state.totalBytes == 0 && isSpaceBlocked()) {
                state.status = CacheState.PAUSED;
                state.blockReason = BLOCK_SPACE;
                state.error = ResUtil.getString(R.string.cache_space_blocked);
                return;
            }
            ensureDramaFiles(task);
            Result result = SiteApi.playerContent(state.siteKey, state.flag, state.episodeUrl);
            String url = result == null ? "" : result.getRealUrl();
            Map<String, String> headers = result == null ? null : result.getHeader();
            if (url == null || url.isEmpty()) throw new IOException(ResUtil.getString(R.string.cache_error_no_url));
            String flagFolder = CacheNaming.flagFolder(state.flag);
            String base = CacheNaming.episodeBase(state.title, state.episodeIndex, state.episodeCount, state.episodeName);
            File flagDir = new File(task.dramaDir, flagFolder);
            if (isM3u8(http, url, headers, task)) {
                state.kind = CacheState.KIND_M3U8;
                File epDir = new File(flagDir, base);
                state.relPath = flagFolder + "/" + base;
                saveQuiet(state, task.dramaDir);
                M3u8Downloader.Outcome outcome = M3u8Downloader.download(http, url, headers, task,
                        epDir,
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
                state.quality = outcome.height > 0 ? outcome.height + "P" : "";
            } else {
                state.kind = CacheState.KIND_FILE;
                String ext = CacheNaming.extensionOf(url);
                if (ext.isEmpty() || ".m3u8".equals(ext)) ext = ".mp4";
                File target = new File(flagDir, base + ext);
                state.relPath = flagFolder + "/" + base + ext;
                saveQuiet(state, task.dramaDir);
                state.totalBytes = FileDownloader.download(http, url, headers, target, task, () -> task.cancelled, null,
                        expected -> {
                            if (expected > 0 && state.expectedBytes != expected) {
                                state.expectedBytes = expected;
                                saveQuiet(state, task.dramaDir);
                            }
                        });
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
            task.speedBps = 0;
            releaseSlot();
            saveQuiet(state, task.dramaDir);
            ensureInfo(task);
            updateNotification();
            fireChanged();
            releaseWatchIfIdle();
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
                    byte[] bytes = http.getBytes(state.pic, null, task);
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
    private boolean isM3u8(CacheHttp http, String url, Map<String, String> headers, Object tag) {
        String ext = CacheNaming.extensionOf(url);
        if (".m3u8".equals(ext)) return true;
        if (!ext.isEmpty()) return false;
        try {
            CacheHttp.StreamResponse res = http.open(url, headers, 0, tag);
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

    // ===== 通知（前台服务承载：有进行中任务时服务常驻并显示总体进度，无任务即停服务撤通知） =====

    private void updateNotification() {
        boolean anyActive;
        synchronized (this) {
            anyActive = tasks.values().stream().anyMatch(t -> t.state.isActive());
        }
        if (!anyActive) {
            CacheService.stop(App.get());
            cancelNotification();
            return;
        }
        CacheService.start(App.get());
        CacheService.refresh();
    }

    /** 总体进度通知（CacheService 前台通知与刷新共用）：标题取首个进行中任务，多任务时正文汇总计数与聚合进度。 */
    android.app.Notification buildNotification(android.content.Context context) {
        List<CacheState> active = new ArrayList<>();
        synchronized (this) {
            for (Task t : tasks.values()) if (t.state.isActive()) active.add(t.state);
        }
        if (active.isEmpty()) return null;
        CacheState first = active.get(0);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, Notify.DEFAULT)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(ResUtil.getString(R.string.cache_notify_title, first.title))
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        long totalSeg = 0;
        long doneSeg = 0;
        for (CacheState s : active) {
            if (s.totalSegments > 0) {
                totalSeg += s.totalSegments;
                doneSeg += s.doneSegments;
            }
        }
        if (active.size() > 1) {
            builder.setContentText(ResUtil.getString(R.string.cache_notify_multi, active.size()));
        } else if (CacheState.KIND_M3U8.equals(first.kind) && first.totalSegments > 0) {
            builder.setContentText(first.episodeName + " " + first.doneSegments + "/" + first.totalSegments);
        } else {
            builder.setContentText(first.episodeName);
        }
        if (totalSeg > 0) builder.setProgress((int) totalSeg, (int) doneSeg, false);
        else builder.setProgress(0, 0, true);
        return builder.build();
    }

    private void cancelNotification() {
        try {
            NotificationManagerCompat.from(App.get()).cancel(NOTIFY_ID);
        } catch (Exception ignored) {
        }
    }

    // ===== OkHttp 实现（与播放同一套环境：同一客户端、同一代理注入、同一批请求头） =====
    //
    // 客户端：播放链用 OkHttp.player()（MediaSourceFactory / PlayerManager），下载也用它，
    // 不再用 OkHttp.client()。两者本出自 catvod OkHttp.getBuilder() 同一构建路径：
    // proxySelector(OkProxySelector 总闸) + proxyAuthenticator + 同一 dns/拦截器链
    // （catvod/src/main/java/com/github/catvod/net/OkHttp.java 的 getBuilder()），
    // player() 仅多挂快手 CDN 兜底拦截器与 debug 监听，对下载无副作用。
    // 代理开关/配置因此天然与播放一致，不另设分支（仓库 AGENTS.md §24 口径）。
    // 请求头：run() 把 playerContent 结果的 header 全量传入下载器，逐请求
    // （主/媒体列表、分片、AES key、mp4 直链、探测）都经 request() 发出；
    // 这里与播放侧 MediaSourceFactory.applyHeaders 同口径做净化（trim、剔空键/null 值），
    // 保证上线请求头与播放逐字一致（含 User-Agent / Referer）。

    private static final class OkHttpImpl implements CacheHttp {

        private okhttp3.OkHttpClient client() {
            return OkHttp.player();
        }

        private Request request(String url, Map<String, String> headers, long rangeFrom, Object tag) {
            Request.Builder builder = new Request.Builder().url(url);
            if (tag != null) builder.tag(tag);
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if (e.getKey() == null || e.getValue() == null) continue;
                    String key = e.getKey().trim();
                    if (key.isEmpty()) continue;
                    builder.header(key, e.getValue().trim());
                }
            }
            if (rangeFrom > 0) builder.header("Range", "bytes=" + rangeFrom + "-");
            return builder.build();
        }

        @Override
        public byte[] getBytes(String url, Map<String, String> headers, Object tag) throws IOException {
            try (Response res = client().newCall(request(url, headers, 0, tag)).execute()) {
                if (!res.isSuccessful()) throw new IOException("http " + res.code() + " for " + url);
                ResponseBody body = res.body();
                return body == null ? new byte[0] : body.bytes();
            }
        }

        @Override
        public String getText(String url, Map<String, String> headers, Object tag) throws IOException {
            try (Response res = client().newCall(request(url, headers, 0, tag)).execute()) {
                if (!res.isSuccessful()) throw new IOException("http " + res.code() + " for " + url);
                ResponseBody body = res.body();
                return body == null ? "" : body.string();
            }
        }

        @Override
        public StreamResponse open(String url, Map<String, String> headers, long rangeFrom, Object tag) throws IOException {
            Response res = client().newCall(request(url, headers, rangeFrom, tag)).execute();
            ResponseBody body = res.body();
            if (body == null) {
                res.close();
                throw new IOException("empty body for " + url);
            }
            return new StreamResponse(res.code(), body.contentLength(), body.byteStream());
        }

        /** 按 tag 取消该任务的全部在途/排队 Call（请求以 Task 为 tag）；tag 为 null 时取消全部。 */
        @Override
        public void cancelTagged(Object tag) {
            okhttp3.OkHttpClient client = client();
            for (okhttp3.Call call : client.dispatcher().runningCalls()) if (tag == null || tag.equals(call.request().tag())) call.cancel();
            for (okhttp3.Call call : client.dispatcher().queuedCalls()) if (tag == null || tag.equals(call.request().tag())) call.cancel();
        }
    }
}
