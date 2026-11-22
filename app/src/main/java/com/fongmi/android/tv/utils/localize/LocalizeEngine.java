package com.fongmi.android.tv.utils.localize;

import android.net.Uri;
import android.text.TextUtils;

import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.loader.BaseLoader;
import com.fongmi.android.tv.api.parser.LiveParser;
import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Json;
import com.github.catvod.utils.Path;
import com.github.catvod.utils.Util;
import com.google.gson.JsonParser;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Response;

/**
 * 本地化引擎：把一个在线接口按其编辑结果（启用区次序 / 停用区 / 代码编辑）转成本地包。
 *
 * 流水线：拉取 JSON → API 层模拟搜索预热（逐站实例化 spider + 一次搜索，请求形状与
 * 真实搜索一致，防触发接口的防下载）→ 逐站即时收割（jar 按 md5 对号 cache、py 主脚本
 * 与依赖按目录差分、js 按双引擎内存快照差分、直播列表原文快照并用 App 解析器校验）→
 * 改写引用为相对路径 → 暂存组装、校验、写清单 → 整包改名发布。
 * 没收到的文件与非文件引用一律保留远程全路径，产物不留悬空引用；停用区条目不进产物。
 * 全部方法为阻塞式，调用方须在后台线程执行。
 */
public final class LocalizeEngine {

    public interface Listener {
        void onEvent(String text);
    }

    /** 批量控制：暂停 / 继续 / 终止。 */
    public static final class Control {
        public volatile boolean stopped;
        private volatile boolean paused;

        public void setPaused(boolean paused) {
            this.paused = paused;
        }

        public boolean isPaused() {
            return paused;
        }

        /** 暂停时在此等待；返回 false 表示已终止。 */
        public boolean await() {
            while (paused && !stopped) {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return !stopped;
        }
    }

    public static final class FileRec {
        public String ref = "";
        public String local = "";
        public String md5 = "";
        public String status = "remote"; // ok | remote
    }

    public static final class Result {
        public boolean success;
        public String message = "";
        public File packageDir;
        public File jsonFile;
        public final List<FileRec> files = new ArrayList<>();
        public int okCount;
        public int remoteCount;
    }

    public static final class PackageInfo {
        public String name = "";
        public String sourceUrl = "";
        public String jsonName = "";
        public long time;
        public File dir;
        public File jsonFile;
    }

    private static final int WARM_TIMEOUT_SECONDS = 20;
    private static final Pattern REMOTE_REF = Pattern.compile("https?://[^\\s\"'\\\\)\\]}>]+");

    private final Control control;
    private final Listener listener;
    private final Result result = new Result();
    private final Map<String, String> poolByMd5 = new HashMap<>();
    private final Map<String, String> poolByName = new HashMap<>();
    private final Set<String> remoteRefs = new LinkedHashSet<>();
    private final Map<String, FileRec> recByRef = new HashMap<>();
    private File staging;
    private String baseUrl = "";
    private ExecutorService warmPool;

    /** pristine = 不读工作状态（批量本地化口径：不考虑单接口的启用区/停用区划分，整接口出包）。 */
    private final boolean pristine;

    private LocalizeEngine(Control control, Listener listener) {
        this(control, listener, false);
    }

    private LocalizeEngine(Control control, Listener listener, boolean pristine) {
        this.control = control == null ? new Control() : control;
        this.listener = listener;
        this.pristine = pristine;
    }

    // ---------------------------------------------------------------- 识别

    /** 扫保存路径下各包的清单，按原地址建索引（拷来的包同样认）。 */
    public static Map<String, PackageInfo> scanPackages() {
        Map<String, PackageInfo> map = new LinkedHashMap<>();
        File root = LocalizeSetting.saveRoot();
        File[] dirs = root.listFiles(File::isDirectory);
        if (dirs == null) return map;
        Arrays.sort(dirs, (a, b) -> a.getName().compareTo(b.getName()));
        for (File dir : dirs) {
            if (dir.getName().startsWith(".")) continue;
            PackageInfo info = readManifest(dir);
            if (info != null && !TextUtils.isEmpty(info.sourceUrl)) map.put(info.sourceUrl, info);
        }
        return map;
    }

    public static PackageInfo packageOf(String sourceUrl) {
        if (TextUtils.isEmpty(sourceUrl)) return null;
        return scanPackages().get(sourceUrl);
    }

    private static PackageInfo readManifest(File dir) {
        String text = LocalizeFiles.read(new File(dir, "manifest.json"));
        if (TextUtils.isEmpty(text)) return null;
        try {
            JSONObject json = new JSONObject(text);
            PackageInfo info = new PackageInfo();
            info.name = json.optString("name", "");
            info.sourceUrl = json.optString("sourceUrl", "");
            info.jsonName = json.optString("json", "");
            info.time = json.optLong("time", 0);
            info.dir = dir;
            info.jsonFile = TextUtils.isEmpty(info.jsonName) ? null : new File(dir, info.jsonName);
            return info;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- 入口

    /** 本地地址（file: 或绝对路径）的接口本身就在本地，不参与本地化。 */
    public static boolean isLocalUrl(String url) {
        return !TextUtils.isEmpty(url) && (url.startsWith("file:") || url.startsWith("/"));
    }

    /** 本地化包的防重名后缀（用户定版）：在线原接口 {名称}，本地包 {名称}|本。 */
    public static final String LOCAL_SUFFIX = "|本";

    /** 本地化包的显示名：原名 + |本（已带后缀不重复加）。 */
    public static String localName(String name) {
        String base = name == null ? "" : name.trim();
        return base.endsWith(LOCAL_SUFFIX) ? base : base + LOCAL_SUFFIX;
    }

    /**
     * 加载管线收口规范化：本地文件地址一律换成 file:// + 绝对路径——这是 UrlUtil.convert
     * 唯一认得并能转成本机服务地址的形态。登记侧存量形态（裸路径、file:/ 单斜杠）不改存储，
     * 只在 VodConfig/LiveConfig 加载时过一遍本方法；否则 convert 原样放行、OkHttp 拒收非 http
     * 地址，本地化包在订阅切换弹窗里就加载不出来（卡内直读磁盘不受影响，曾掩盖此问题）。
     */
    public static String loadableUrl(String url) {
        if (!isLocalUrl(url)) return url;
        File file = localFile(url);
        return file == null ? url : "file://" + file.getAbsolutePath();
    }

    public static Result run(InterfaceRegistry.Entry entry, Control control, Listener listener) {
        return new LocalizeEngine(control, listener).localize(entry);
    }

    /** 批量专用：忽略该接口在站点管理卡里的启用区/停用区划分与条目编辑，整接口本地化。 */
    public static Result runPristine(InterfaceRegistry.Entry entry, Control control, Listener listener) {
        return new LocalizeEngine(control, listener, true).localize(entry);
    }

    /** 按次序逐个本地化，每个接口按自己的编辑结果；控制信号在接口之间与站点之间都生效。 */
    public static void runAll(List<InterfaceRegistry.Entry> entries, Control control, Listener listener) {
        Control c = control == null ? new Control() : control;
        for (InterfaceRegistry.Entry entry : entries) {
            if (!c.await()) return;
            run(entry, c, listener);
        }
    }

    // ---------------------------------------------------------------- 主流程

    private Result localize(InterfaceRegistry.Entry entry) {
        try {
            if (entry == null || TextUtils.isEmpty(entry.url)) return fail("接口地址为空");
            if (isLocalUrl(entry.url)) return fail("本地接口无需本地化");
            event("拉取接口：" + entry.name);
            baseUrl = entry.url;
            InterfaceParser.Parsed parsed = InterfaceParser.parse(InterfaceParser.fetchText(entry.url));
            InterfaceWorkState state = pristine ? new InterfaceWorkState() : InterfaceWorkState.load(entry.url);
            List<InterfaceParser.Frag> work = workFrags(parsed, state);
            Set<String> workIds = new HashSet<>();
            for (InterfaceParser.Frag frag : work) workIds.add(frag.id);
            // 黑名单口径同脚本：停用区条目保留进产物 sites_bac/lives_bac，不进生效区。
            // 已初始化状态以状态为准；源自带的 bac 条目（本地包再本地化）默认续进黑名单。
            List<String> recOrder = new ArrayList<>();
            if (state.initialized) for (String id : state.rec) if (parsed.frag(id) != null && !workIds.contains(id)) recOrder.add(id);
            for (InterfaceParser.Frag frag : parsed.frags) if (frag.bac && !workIds.contains(frag.id) && !recOrder.contains(frag.id)) recOrder.add(frag.id);
            Set<String> recIds = new HashSet<>(recOrder);

            File root = LocalizeSetting.saveRoot();
            if (!root.exists() && !root.mkdirs()) return fail("保存路径不可用：" + root.getAbsolutePath());
            String baseName = sanitize(entry.name);
            staging = new File(root, ".staging-" + baseName + "-" + System.currentTimeMillis());
            if (!staging.mkdirs()) return fail("暂存目录创建失败");
            warmPool = Executors.newCachedThreadPool();

            if (!control.await()) return fail("已终止");
            String spiderBase = parsed.spiderRaw;
            String spiderEdit = state.edits.get(InterfaceWorkState.spiderId());
            if (spiderEdit != null && !TextUtils.isEmpty(spiderEdit.trim())) spiderBase = spiderEdit.trim();
            String spiderResolved = resolveRef(spiderBase);
            String productSpider = spiderResolved;
            InterfaceParser.Frag spiderFrag = parsed.frag(InterfaceWorkState.spiderId());
            if (spiderFrag != null && work.contains(spiderFrag)) {
                productSpider = processSpider(spiderBase);
            }

            JSONArray productSites = new JSONArray();
            JSONArray productLives = new JSONArray();
            for (InterfaceParser.Frag frag : work) {
                if (!control.await()) return fail("已终止");
                if (InterfaceParser.KIND_SITE.equals(frag.kind)) {
                    event("处理站点：" + frag.label);
                    productSites.put(processSite(frag, effective(frag, state), spiderResolved));
                } else if (InterfaceParser.KIND_LIVE.equals(frag.kind)) {
                    event("处理直播：" + frag.label);
                    productLives.put(processLive(frag, effective(frag, state), spiderResolved));
                }
            }

            // 发布前最后一道终止检查：在最后一个站点处理中按的停止，不能把包照常发出去
            if (!control.await()) return fail("已终止");
            JSONObject product = new JSONObject(parsed.text);
            if (!TextUtils.isEmpty(parsed.spiderRaw)) product.put("spider", productSpider);
            String logoLocal = processLogo(parsed.root.optString("logo", ""));
            if (logoLocal != null) product.put("logo", logoLocal);
            product.put("sites", productSites);
            if (parsed.root.has("lives") || productLives.length() > 0) product.put("lives", productLives);
            JSONArray bacSites = new JSONArray();
            JSONArray bacLives = new JSONArray();
            for (String id : recOrder) {
                InterfaceParser.Frag frag = parsed.frag(id);
                if (frag == null) continue;
                if (InterfaceParser.KIND_SITE.equals(frag.kind)) bacSites.put(bacEntry(frag, state));
                else if (InterfaceParser.KIND_LIVE.equals(frag.kind)) bacLives.put(bacEntry(frag, state));
            }
            if (bacSites.length() > 0) product.put("sites_bac", bacSites); else product.remove("sites_bac");
            if (bacLives.length() > 0) product.put("lives_bac", bacLives); else product.remove("lives_bac");

            // 防重名（用户定版）：包内 JSON 名为 {名称}|本.json，在线原接口保持 {名称}；
            // 后缀在 sanitize 之后拼接（sanitize 会把 | 替成 _，不能走它）。
            String jsonName = baseName + LOCAL_SUFFIX + ".json";
            LocalizeFiles.write(new File(staging, jsonName), LocalizeFiles.unescapeSlashes(product.toString()));
            writeManifest(entry, jsonName);
            if (!validate(product)) return fail("产物校验失败：存在指向缺失文件的相对引用");

            File target = publish(baseName, entry.url);
            result.packageDir = target;
            result.jsonFile = new File(target, jsonName);
            result.success = true;
            result.message = "本地化完成：" + result.okCount + " 个文件已本地化，" + result.remoteCount + " 条保留远程";
            event(result.message);
            return result;
        } catch (Exception e) {
            return fail("本地化失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        } finally {
            if (warmPool != null) warmPool.shutdownNow();
            if (staging != null && staging.exists() && !result.success) deleteRecursive(staging);
        }
    }

    private List<InterfaceParser.Frag> workFrags(InterfaceParser.Parsed parsed, InterfaceWorkState state) {
        List<InterfaceParser.Frag> work = new ArrayList<>();
        if (!state.initialized) {
            for (InterfaceParser.Frag frag : parsed.frags) if (!frag.bac) work.add(frag);
            return work;
        }
        for (String id : state.work) {
            InterfaceParser.Frag frag = parsed.frag(id);
            if (frag != null) work.add(frag);
        }
        Set<String> known = new HashSet<>(state.work);
        known.addAll(state.rec);
        for (InterfaceParser.Frag frag : parsed.frags) if (!known.contains(frag.id) && !frag.bac) work.add(frag);
        return work;
    }

    /** 黑名单条目原文保留（带编辑态），仅把 ./ ../ 相对引用展开成全路径，不收割、不改内容。 */
    private JSONObject bacEntry(InterfaceParser.Frag frag, InterfaceWorkState state) throws Exception {
        JSONObject entry = new JSONObject(effective(frag, state).toString());
        for (String key : new String[]{"api", "jar", "ext"}) {
            String value = entry.optString(key, "");
            if (!TextUtils.isEmpty(value)) entry.put(key, resolveRef(value));
        }
        return entry;
    }

    /** 本地文件是否为本地化产物：同目录有 manifest.json 且其 json 字段指向该文件。 */
    public static boolean isPackageFile(String url) {
        File file = localFile(url);
        if (file == null || !file.isFile()) return false;
        File manifest = new File(file.getParentFile(), "manifest.json");
        if (!manifest.isFile()) return false;
        try {
            JSONObject json = new JSONObject(LocalizeFiles.read(manifest));
            return file.getName().equals(json.optString("json", ""));
        } catch (Exception e) {
            return false;
        }
    }

    /** file:// 或绝对路径 → File；其余（http 等）返回 null。 */
    public static File localFile(String url) {
        if (TextUtils.isEmpty(url)) return null;
        // file: 形式一律走 app 的 Path.local 解析：configUrl/文件选择器存的是相对存储根的
        // file:/本地包/... 形式，Uri.getPath()+new File 会得到不存在的 /本地包/... ——
        // 脚本扫描.json 在站点管理加载失败正是这个根因。Path.local 会按存储根锚定。
        if (url.startsWith("file:")) {
            File file = Path.local(url);
            if (file.exists()) return file;
            // 兜底 file://Download/... 混合形式（scheme 后直接跟相对路径，Path.local 锚定落空）：
            // 剥 scheme 与前导斜杠后按存储根重新锚定。
            String rel = url.substring(5).replaceFirst("^/+", "");
            if (!rel.isEmpty()) {
                File anchored = new File(Path.root(), rel);
                if (anchored.exists()) return anchored;
            }
            return file;
        }
        return url.startsWith("/") ? new File(url) : null;
    }

    /**
     * 本地接口的显示路径：统一显示解析后的裸绝对路径（如 /storage/emulated/0/本地包/脚本扫描.json，
     * 与脚本管理卡的路径行同口径），远程地址原样。仅显示层使用，注册地址与取数解析（localFile）各自独立。
     */
    public static String displayUrl(String url) {
        if (!isLocalUrl(url)) return url;
        File file = localFile(url);
        if (file == null) return url;
        return file.getAbsolutePath();
    }

    private JSONObject effective(InterfaceParser.Frag frag, InterfaceWorkState state) {
        String edit = state.edits.get(frag.id);
        if (edit != null) {
            try {
                return new JSONObject(edit);
            } catch (Exception ignored) {
            }
        }
        return frag.json;
    }

    // ---------------------------------------------------------------- spider / jar

    /**
     * 与 App 的 Decoder.fix 同口径：./ ../ 相对引用按配置自身地址展开成远程全路径。
     * App 运行时用的、缓存里对号的都是展开后的地址；产物里也不留会指向空气的 ./ 引用。
     */
    private String resolveRef(String ref) {
        if (TextUtils.isEmpty(ref) || !baseUrl.startsWith("http")) return ref == null ? "" : ref;
        String[] parts = InterfaceParser.splitMd5(ref);
        String url = parts[0];
        if (!url.startsWith("./") && !url.startsWith("../")) return ref;
        String resolved = UrlUtil.resolve(baseUrl, url);
        if (TextUtils.isEmpty(resolved) || resolved.equals(url)) return ref;
        return parts[1] == null ? resolved : resolved + ";md5;" + parts[1];
    }

    private static final String[] FILE_EXTS = {".js", ".py", ".jar", ".json", ".txt", ".html", ".css", ".gif", ".png", ".jpg", ".jpeg", ".webp"};

    /** 是否像一个静态文件引用（带已知文件扩展名）；API 基址、内联对象、多值串不算。 */
    private boolean isFileRef(String url) {
        if (TextUtils.isEmpty(url) || !url.startsWith("http")) return false;
        String clean = url;
        int q = clean.indexOf('?');
        if (q > 0) clean = clean.substring(0, q);
        int f = clean.indexOf('#');
        if (f > 0) clean = clean.substring(0, f);
        String lower = clean.toLowerCase();
        for (String ext : FILE_EXTS) if (lower.endsWith(ext)) return true;
        return false;
    }

    /** 直下静态文件（ext 文件 / logo 用，不走脚本缓存）；超限或失败返回 null。 */
    private byte[] downloadBytes(String url, int cap) {
        try (Response res = OkHttp.newCall(OkHttp.client(), url).execute()) {
            if (!res.isSuccessful() || res.body() == null) return null;
            if (res.body().contentLength() > cap) return null;
            byte[] data = res.body().bytes();
            return data.length <= cap ? data : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 顶层 logo 是文件引用时一并提取到包根；失败时相对引用写展开全路径，不留悬空 ./ 。 */
    private String processLogo(String ref) {
        if (TextUtils.isEmpty(ref)) return null;
        String resolved = resolveRef(ref);
        String url = InterfaceParser.splitMd5(resolved)[0];
        String name = InterfaceParser.fileName(url);
        if (!isFileRef(url) || TextUtils.isEmpty(name)) return resolved.equals(ref) ? null : resolved;
        FileRec rec = rec(ref);
        byte[] data = downloadBytes(url, 8 * 1024 * 1024);
        if (data == null) return resolved.equals(ref) ? null : resolved;
        try {
            String rel = putBytes("", name, data);
            markOk(rec, rel, md5Hex(data));
            return rel;
        } catch (Exception e) {
            return resolved.equals(ref) ? null : resolved;
        }
    }

    private String processSpider(String spiderRaw) {
        String resolved = resolveRef(spiderRaw);
        try {
            BaseLoader.get().parseJar(resolved, false);
        } catch (Throwable ignored) {
        }
        String local = harvestJar(spiderRaw, "spider");
        return local == null ? resolved : local;
    }

    /**
     * 按 md5(原地址) 对号 cache/jar 取回 jar；带 ;md5; 的先验内容 MD5。
     * 返回改写后的引用（相对路径 + 原后缀），取不到返回 null（保留远程）。
     */
    private String harvestJar(String ref, String fallbackName) {
        String[] parts = InterfaceParser.splitMd5(resolveRef(ref));
        String url = parts[0];
        String expect = parts[1];
        FileRec rec = rec(ref);
        if (!url.startsWith("http")) return null;
        File cache = Path.jar(url);
        if (!cache.exists()) {
            String rawUrl = InterfaceParser.splitMd5(ref)[0];
            if (!rawUrl.equals(url)) cache = Path.jar(rawUrl);
        }
        if (!cache.exists()) return null;
        byte[] data = readBytes(cache);
        if (data == null) return null;
        String md5 = md5Hex(data);
        if (expect != null && isHexMd5(expect) && !expect.equalsIgnoreCase(md5)) return null;
        String name = InterfaceParser.fileName(url);
        if (TextUtils.isEmpty(name)) name = fallbackName + ".jar";
        try {
            String rel = putBytes("jar", name, data);
            markOk(rec, rel, md5);
            return expect == null ? rel : rel + ";md5;" + expect;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- 站点

    private JSONObject processSite(InterfaceParser.Frag frag, JSONObject effSite, String spiderResolved) {
        JSONObject out = copy(effSite);
        if (out == null) return effSite;
        String rawApi = effSite.optString("api", "");
        String rawJar = effSite.optString("jar", "");
        String api = resolveRef(rawApi);
        String jar = resolveRef(rawJar);
        if (!api.equals(rawApi)) put(out, "api", api);
        if (!jar.equals(rawJar)) put(out, "jar", jar);
        if (!TextUtils.isEmpty(jar) && !jar.equals(spiderResolved)) {
            String local = harvestJar(rawJar, "site");
            if (local != null) put(out, "jar", local);
        }
        boolean js = api.contains(".js");
        boolean py = api.contains(".py");
        if (js || py || api.startsWith("csp_")) {
            boolean warm = LocalizeSetting.isWarmAll() || effSite.optInt("searchable", 1) != 0;
            Map<String, String> jsBefore = js && warm ? jsSnapshot() : null;
            Set<String> pyBefore = py && warm ? pyDirNames() : null;
            if (warm) {
                JSONObject warmJson = copy(effSite);
                if (warmJson != null) {
                    put(warmJson, "api", api);
                    put(warmJson, "jar", jar);
                    Site bean = toSite(warmJson, spiderResolved);
                    if (bean != null) warmSpider(bean);
                }
            }
            if (js) harvestJs(api, rawApi, jsBefore, out, "api");
            if (py) harvestPy(api, rawApi, pyBefore, out, "api");
        }
        harvestExt(effSite, out);
        return out;
    }

    private void warmSpider(Site site) {
        Future<?> future = warmPool.submit(() -> {
            try {
                site.spider();
            } catch (Throwable ignored) {
            }
            try {
                SiteApi.searchContent(site, "电影", false, "1");
            } catch (Throwable ignored) {
            }
        });
        awaitWarm(future);
    }

    /** 等待预热完成：200ms 一片轮询，终止信号一到立刻取消预热任务返回——停止钮不等满 20 秒预热超时。 */
    private void awaitWarm(Future<?> future) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WARM_TIMEOUT_SECONDS);
        while (System.nanoTime() < deadline) {
            if (control.stopped) {
                future.cancel(true);
                return;
            }
            try {
                future.get(200, TimeUnit.MILLISECONDS);
                return;
            } catch (TimeoutException e) {
                // 未完成：继续轮询下一片
            } catch (Exception e) {
                future.cancel(true);
                return;
            }
        }
        future.cancel(true);
    }

    /** JS 收割：主文件按 fetch 名精确对号（全量快照），同目录新模块按预热差分归属本机。 */
    private void harvestJs(String api, String rawApi, Map<String, String> jsBefore, JSONObject out, String field) {
        FileRec rec = rec(rawApi);
        Map<String, String> after = jsSnapshot();
        String content = after.get(api);
        if (content == null && !rawApi.equals(api)) content = after.get(rawApi);
        if (content == null) return;
        String name = InterfaceParser.fileName(api);
        if (TextUtils.isEmpty(name)) return;
        try {
            String rel = putText("js", name, content);
            markOk(rec, rel, md5Hex(content.getBytes(StandardCharsets.UTF_8)));
            put(out, field, rel);
            scanRemoteRefs(content);
        } catch (Exception e) {
            return;
        }
        if (jsBefore == null) return;
        for (Map.Entry<String, String> e : after.entrySet()) {
            String key = e.getKey();
            if (key.equals(api) || key.equals(rawApi) || key.startsWith("assets")) continue;
            String old = jsBefore.get(key);
            if (old != null && old.equals(e.getValue())) continue;
            String sibling = InterfaceParser.fileName(key);
            if (TextUtils.isEmpty(sibling) || !sibling.contains(".")) continue;
            try {
                FileRec sib = rec(key);
                String rel = putText("js", sibling, e.getValue());
                markOk(sib, rel, md5Hex(e.getValue().getBytes(StandardCharsets.UTF_8)));
                scanRemoteRefs(e.getValue());
            } catch (Exception ignored) {
            }
        }
    }

    /** PY 收割：主脚本按 md5(api) 对号 cache/py，依赖按预热前后目录差分同目录平铺。 */
    private void harvestPy(String api, String rawApi, Set<String> pyBefore, JSONObject out, String field) {
        FileRec rec = rec(rawApi);
        String scriptName = Util.md5(api) + (api.toLowerCase().contains(".py") ? ".py" : ".script");
        String rawScriptName = Util.md5(rawApi) + (rawApi.toLowerCase().contains(".py") ? ".py" : ".script");
        File main = Path.py(scriptName);
        if (!main.exists() && !rawScriptName.equals(scriptName) && Path.py(rawScriptName).exists()) {
            main = Path.py(rawScriptName);
            scriptName = rawScriptName;
        }
        if (!main.exists()) return;
        byte[] data = readBytes(main);
        if (data == null) return;
        String name = InterfaceParser.fileName(api);
        if (TextUtils.isEmpty(name)) name = scriptName;
        try {
            String rel = putBytes("py", name, data);
            markOk(rec, rel, md5Hex(data));
            put(out, field, rel);
            scanRemoteRefs(new String(data, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return;
        }
        if (pyBefore == null) return;
        for (String dep : pyDirNames()) {
            if (pyBefore.contains(dep) || dep.equals(scriptName) || dep.equals(rawScriptName)) continue;
            byte[] depData = readBytes(Path.py(dep));
            if (depData == null) continue;
            try {
                FileRec depRec = rec(dep);
                String rel = putBytes("py", dep, depData);
                markOk(depRec, rel, md5Hex(depData));
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * ext 若是单个静态文件引用（脚本 / 数据文件），与 api 同等提取改写；
     * 内联对象、多值域名串、API 基址等非文件 ext 原样透传，相对引用至少展开为全路径。
     */
    private void harvestExt(JSONObject eff, JSONObject out) {
        String rawExt = eff.optString("ext", "");
        String ext = rawExt.trim();
        if (TextUtils.isEmpty(ext) || ext.contains(",") || ext.contains(" ") || ext.startsWith("{") || ext.startsWith("[")) return;
        String resolved = resolveRef(ext);
        String url = InterfaceParser.splitMd5(resolved)[0];
        if (!isFileRef(url)) {
            if (!resolved.equals(ext)) put(out, "ext", resolved);
            return;
        }
        FileRec rec = rec(rawExt);
        byte[] data = downloadBytes(url, 4 * 1024 * 1024);
        if (data == null) {
            if (!resolved.equals(ext)) put(out, "ext", resolved);
            return;
        }
        String name = InterfaceParser.fileName(url);
        if (TextUtils.isEmpty(name)) return;
        try {
            String rel = putBytes(extSub(url), name, data);
            markOk(rec, rel, md5Hex(data));
            put(out, "ext", rel);
            if (url.contains(".js") || url.contains(".py")) scanRemoteRefs(new String(data, StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    private String extSub(String url) {
        String lower = url.toLowerCase();
        if (lower.contains(".js")) return "js";
        if (lower.contains(".py")) return "py";
        if (lower.contains(".jar")) return "jar";
        return "ext";
    }

    // ---------------------------------------------------------------- 直播

    private JSONObject processLive(InterfaceParser.Frag frag, JSONObject effLive, String spiderResolved) {
        JSONObject out = copy(effLive);
        if (out == null) return effLive;
        String rawApi = effLive.optString("api", "");
        String rawJar = effLive.optString("jar", "");
        String api = resolveRef(rawApi);
        String jar = resolveRef(rawJar);
        if (!api.equals(rawApi)) put(out, "api", api);
        if (!jar.equals(rawJar)) put(out, "jar", jar);
        if (!TextUtils.isEmpty(jar) && !jar.equals(spiderResolved)) {
            String local = harvestJar(rawJar, "live");
            if (local != null) put(out, "jar", local);
        }
        JSONObject warmJson = copy(effLive);
        if (warmJson != null) {
            put(warmJson, "api", api);
            put(warmJson, "jar", jar);
        }
        Live bean = warmJson == null ? null : toLive(warmJson, spiderResolved);
        if (!TextUtils.isEmpty(api) && bean != null) {
            Map<String, String> jsBefore = api.contains(".js") ? jsSnapshot() : null;
            Set<String> pyBefore = api.contains(".py") ? pyDirNames() : null;
            Future<?> future = warmPool.submit(() -> {
                try {
                    bean.spider();
                } catch (Throwable ignored) {
                }
            });
            awaitWarm(future);
            if (api.contains(".js")) harvestJs(api, rawApi, jsBefore, out, "api");
            if (api.contains(".py")) harvestPy(api, rawApi, pyBefore, out, "api");
        }
        harvestExt(effLive, out);
        String rawUrl = effLive.optString("url", "");
        String url = resolveRef(rawUrl);
        if (!url.equals(rawUrl)) put(out, "url", url);
        if (LocalizeSetting.isLiveSnapshot() && bean != null && !TextUtils.isEmpty(url)) {
            FileRec rec = rec(rawUrl);
            String text = fetchLiveText(bean, url);
            if (text != null && validateLive(warmJson == null ? effLive : warmJson, spiderResolved, text)) {
                try {
                    String rel = putText("live", snapshotName(url, frag.label, text), text);
                    markOk(rec, rel, md5Hex(text.getBytes(StandardCharsets.UTF_8)));
                    put(out, "url", rel);
                } catch (Exception ignored) {
                }
            }
        }
        return out;
    }

    /** 快照文件名：原名带列表扩展名则保留，否则用直播名 + 按内容判定的扩展名（不再出现裸域名/.php 名）。 */
    private String snapshotName(String url, String label, String text) {
        String name = InterfaceParser.fileName(url);
        String lower = name.toLowerCase();
        if (lower.endsWith(".txt") || lower.endsWith(".m3u") || lower.endsWith(".m3u8") || lower.endsWith(".json")) return name;
        String base = sanitize(label);
        if (TextUtils.isEmpty(base)) base = "live";
        String head = text.trim();
        if (head.startsWith("#EXTM3U")) return base + ".m3u";
        if (head.startsWith("[") || head.startsWith("{")) return base + ".json";
        return base + ".txt";
    }

    /** 与 LiveParser.getText 同口径取列表原文。 */
    private String fetchLiveText(Live live, String url) {
        try {
            if (!live.getApi().isEmpty()) return live.spider().liveContent(url);
            return OkHttp.string(UrlUtil.convert(url), live.getHeaders());
        } catch (Exception e) {
            return null;
        }
    }

    /** 用 App 自己的解析器校验快照：解析出至少一个分组才算成功。 */
    private boolean validateLive(JSONObject effLive, String spiderRaw, String text) {
        try {
            if (Json.isArray(text)) return !Group.arrayFrom(text).isEmpty();
            Live probe = toLive(effLive, spiderRaw);
            if (probe == null) return false;
            LiveParser.text(probe, text);
            return !probe.getGroups().isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- 文件池 / 发布

    private String putText(String sub, String name, String content) throws Exception {
        return putBytes(sub, name, content.getBytes(StandardCharsets.UTF_8));
    }

    /** 内容 MD5 去重只存一份；重名不同内容加 -{数字} 后缀。返回 ./sub/name 相对引用。 */
    private String putBytes(String sub, String name, byte[] data) throws Exception {
        String md5 = md5Hex(data);
        String hit = poolByMd5.get(md5);
        if (hit != null) return hit;
        String clean = sanitizeFile(name);
        if (TextUtils.isEmpty(clean)) clean = "file-" + md5.substring(0, 8);
        String candidate = clean;
        int n = 2;
        while (poolByName.containsKey(poolKey(sub, candidate))) candidate = suffix(clean, n++);
        File dir = TextUtils.isEmpty(sub) ? staging : new File(staging, sub);
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("mkdir failed: " + sub);
        try (FileOutputStream out = new FileOutputStream(new File(dir, candidate))) {
            out.write(data);
        }
        String rel = TextUtils.isEmpty(sub) ? "./" + candidate : "./" + sub + "/" + candidate;
        poolByMd5.put(md5, rel);
        poolByName.put(poolKey(sub, candidate), md5);
        return rel;
    }

    private String poolKey(String sub, String name) {
        return TextUtils.isEmpty(sub) ? name : sub + "/" + name;
    }

    /** 只校验本引擎实际写入并改写的相对引用（透传参数里的 ./ 文本不归我们管）。 */
    private boolean validate(JSONObject product) {
        for (String rel : poolByMd5.values()) {
            String path = rel.substring(2);
            if (!new File(staging, path).exists()) return false;
        }
        return true;
    }

    private void writeManifest(InterfaceRegistry.Entry entry, String jsonName) throws Exception {
        JSONObject manifest = new JSONObject();
        manifest.put("name", localName(entry.name));
        manifest.put("sourceUrl", entry.url);
        manifest.put("json", jsonName);
        manifest.put("time", System.currentTimeMillis());
        JSONArray files = new JSONArray();
        for (FileRec rec : result.files) {
            JSONObject item = new JSONObject();
            item.put("ref", rec.ref);
            item.put("local", rec.local);
            item.put("md5", rec.md5);
            item.put("status", rec.status);
            files.put(item);
        }
        manifest.put("files", files);
        JSONArray refs = new JSONArray();
        for (String ref : remoteRefs) refs.put(ref);
        manifest.put("remoteRefs", refs);
        LocalizeFiles.write(new File(staging, "manifest.json"), LocalizeFiles.unescapeSlashes(manifest.toString()));
    }

    private File publish(String baseName, String sourceUrl) throws Exception {
        File root = LocalizeSetting.saveRoot();
        File target = new File(root, baseName);
        if (target.exists()) {
            PackageInfo existing = readManifest(target);
            boolean sameSource = existing != null && sourceUrl.equals(existing.sourceUrl);
            if (sameSource && LocalizeSetting.getRefreshMode() == LocalizeSetting.MODE_OVERWRITE) {
                File trash = new File(root, ".trash-" + System.currentTimeMillis());
                if (!target.renameTo(trash)) throw new IllegalStateException("旧包移走失败");
                if (!staging.renameTo(target)) {
                    trash.renameTo(target);
                    throw new IllegalStateException("新包发布失败");
                }
                deleteRecursive(trash);
                return target;
            }
            int n = 2;
            File alt;
            do {
                alt = new File(root, baseName + "-" + n++);
            } while (alt.exists());
            target = alt;
        }
        if (!staging.renameTo(target)) throw new IllegalStateException("包发布失败");
        return target;
    }

    // ---------------------------------------------------------------- 工具

    private Site toSite(JSONObject json, String spider) {
        try {
            return Site.objectFrom(JsonParser.parseString(json.toString()), spider);
        } catch (Throwable e) {
            return null;
        }
    }

    private Live toLive(JSONObject json, String spider) {
        try {
            return Live.objectFrom(JsonParser.parseString(json.toString()), spider);
        } catch (Throwable e) {
            return null;
        }
    }

    private Map<String, String> jsSnapshot() {
        Map<String, String> out = new LinkedHashMap<>();
        try {
            out.putAll(com.fongmi.quickjs.utils.Module.snapshotAllSources());
        } catch (Throwable ignored) {
        }
        try {
            out.putAll(com.fongmi.quickjs.ng.utils.Module.snapshotAllSources());
        } catch (Throwable ignored) {
        }
        return out;
    }

    private Set<String> pyDirNames() {
        String[] names = Path.py().list();
        return names == null ? new HashSet<>() : new HashSet<>(Arrays.asList(names));
    }

    private void scanRemoteRefs(String content) {
        if (content == null || remoteRefs.size() >= 50) return;
        Matcher matcher = REMOTE_REF.matcher(content);
        while (matcher.find() && remoteRefs.size() < 50) remoteRefs.add(matcher.group());
    }

    private FileRec rec(String ref) {
        String key = ref == null ? "" : ref;
        FileRec exist = recByRef.get(key);
        if (exist != null) return exist;
        FileRec rec = new FileRec();
        rec.ref = key;
        recByRef.put(key, rec);
        result.files.add(rec);
        result.remoteCount++;
        return rec;
    }

    private void markOk(FileRec rec, String local, String md5) {
        if (!"ok".equals(rec.status)) {
            result.okCount++;
            result.remoteCount--;
        }
        rec.local = local;
        rec.md5 = md5;
        rec.status = "ok";
    }

    private JSONObject copy(JSONObject json) {
        try {
            return new JSONObject(json.toString());
        } catch (Exception e) {
            return null;
        }
    }

    private void put(JSONObject json, String key, String value) {
        try {
            json.put(key, value);
        } catch (Exception ignored) {
        }
    }

    private Result fail(String message) {
        result.success = false;
        result.message = message;
        event(message);
        return result;
    }

    private void event(String text) {
        if (listener != null) listener.onEvent(text);
    }

    private static byte[] readBytes(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int off = 0;
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n < 0) break;
                off += n;
            }
            return Arrays.copyOf(data, off);
        } catch (Exception e) {
            return null;
        }
    }

    private static String md5Hex(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean isHexMd5(String text) {
        if (text == null || text.length() != 32) return false;
        for (int i = 0; i < text.length(); i++) if (Character.digit(text.charAt(i), 16) < 0) return false;
        return true;
    }

    private static String suffix(String name, int n) {
        int dot = name.lastIndexOf('.');
        if (dot > 0) return name.substring(0, dot) + "-" + n + name.substring(dot);
        return name + "-" + n;
    }

    private static String sanitize(String name) {
        String clean = sanitizeFile(name);
        return TextUtils.isEmpty(clean) ? "interface" : clean;
    }

    private static String sanitizeFile(String name) {
        if (name == null) return "";
        StringBuilder sb = new StringBuilder();
        for (char c : name.trim().toCharArray()) {
            if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|' || c < 0x20) sb.append('_');
            else sb.append(c);
        }
        return sb.toString().trim();
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteRecursive(child);
        file.delete();
    }
}
