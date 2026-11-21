package com.fongmi.android.tv.utils;

import android.os.Environment;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.db.AppDatabase;

import com.github.catvod.utils.Path;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 脚本文件落进「脚本文件夹」（LocalScriptSource 本地包）的共用核心：
 * 分享总门（mobile ImportActivity）与局域网接收（leanback 服务端）共用同一套
 * 文件夹规则与落盘口径，UI 选择（多个文件夹时弹窗）留在各自调用方。
 * <p>
 * 文件夹三档：已登记 0 个 → 建默认包根并登记；1 个 → 直用；多个 → 调用方选。
 * 落盘后不需要手动重扫：VodConfig.load 遇本包的 store url 时自带
 * LocalScriptSource.refresh + buildJson，加载即最新。
 */
public final class ScriptImport {

    /** 默认包根：/storage/emulated/0/Download/oktvpro/本地包 */
    public static File defaultRoot() {
        return new File(Environment.getExternalStorageDirectory(), "Download/oktvpro/本地包");
    }

    /** 已登记的脚本文件夹（绝对路径） */
    public static List<String> roots() {
        return LocalScriptSource.dirs();
    }

    /**
     * 默认包根就绪：建 py/js/html 子夹并登记进脚本文件夹列表（已登记则原样返回）。
     * 建夹或登记失败返回 null。
     */
    public static File ensureDefaultRoot() {
        File root = defaultRoot();
        try {
            for (String kind : new String[]{"py", "js", "html"}) {
                File sub = new File(root, kind);
                if (!sub.exists() && !sub.mkdirs()) return null;
            }
        } catch (Exception e) {
            return null;
        }
        String path = root.getAbsolutePath();
        if (!LocalScriptSource.dirs().contains(path) && !LocalScriptSource.addDir(path)) return null;
        return root;
    }

    /**
     * 原子落盘：先写临时文件再改名，同名直接覆盖，不留半截文件。
     *
     * @param relPath 相对包根的路径（如 py/山楂4K.py），中间目录自动建
     * @return 落盘文件；失败返回 null
     */
    public static File landBytes(File root, String relPath, byte[] bytes) {
        if (root == null || relPath == null || bytes == null) return null;
        File dest = new File(root, relPath);
        File dir = dest.getParentFile();
        if (dir == null) return null;
        File tmp = null;
        try {
            String rootPath = root.getCanonicalPath() + File.separator;
            if (!dest.getCanonicalPath().startsWith(rootPath)) return null;
            if (!dir.exists() && !dir.mkdirs()) return null;
            tmp = File.createTempFile(dest.getName() + ".imp.", ".tmp", dir);
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(bytes);
            }
            if (tmp.renameTo(dest)) return dest;
            // 改名失败多为目标被普通文件占用：删掉旧文件再改名一次；仍失败则报错保旧文件，不直写目标
            if (dest.isFile() && dest.delete() && tmp.renameTo(dest)) return dest;
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (tmp != null && tmp.exists()) tmp.delete();
        }
    }

    /** 文件名 → 脚本类型目录（py/js/html）；.wv 归 js；认不出返回 null */
    public static String kindOfName(String name) {
        if (name == null) return null;
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".py")) return "py";
        if (lower.endsWith(".js") || lower.endsWith(".wv")) return "js";
        if (lower.endsWith(".html")) return "html";
        return null;
    }

    /** 避让缀号（与 PluginFileJudge 同口径）：基名尾部的「(数字)」「（数字）」不是脚本名的一部分 */
    private static final java.util.regex.Pattern AVOID_SUFFIX =
            java.util.regex.Pattern.compile("\\s*[\\(（][0-9]+[\\)）]$");

    /**
     * 基名归一（与 PluginFileJudge.canonicalName 同口径）：逐层剥避让缀号，
     * 扩展名原样保留；无扩展名或基名剥空时原样返回。.wv 换 .js（脚本文件夹只认 .js）。
     */
    public static String canonicalScriptName(String name) {
        if (name == null) return null;
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return name;
        String base = name.substring(0, dot);
        while (true) {
            java.util.regex.Matcher m = AVOID_SUFFIX.matcher(base);
            if (!m.find()) break;
            base = base.substring(0, m.start());
            if (base.isEmpty()) return name;
        }
        String canonical = base + name.substring(dot);
        if (canonical.toLowerCase(java.util.Locale.ROOT).endsWith(".wv")) {
            canonical = canonical.substring(0, canonical.length() - 3) + ".js";
        }
        return canonical;
    }

    /**
     * zip 条目落盘相对路径（分享总门与脚本管理共用）：已在 py/js/html 子夹里的
     * 保持内部结构，否则按类型归入对应子夹；基名走 canonicalScriptName 归一。
     * 含 .. 段的条目返回 null（防穿出包根）。
     */
    public static String zipScriptRel(String entryName, String kind) {
        if (entryName == null || kind == null) return null;
        String name = entryName.replace('\\', '/');
        while (name.startsWith("/")) name = name.substring(1);
        for (String seg : name.split("/")) if ("..".equals(seg)) return null;
        String base = name.substring(name.lastIndexOf('/') + 1);
        String canonical = canonicalScriptName(base);
        if (canonical.isEmpty()) return null;
        name = name.substring(0, name.length() - base.length()) + canonical;
        String first = name.contains("/") ? name.substring(0, name.indexOf('/')) : "";
        if ("py".equals(first) || "js".equals(first) || "html".equals(first)) return name;
        return kind + "/" + name;
    }

    /**
     * 包根对应的点播配置（登记口径与 ScriptManageDialog 一致：
     * Config.create(0, configUrl, 文件夹名)；已登记同 url 的直接复用）。
     */
    public static Config configFor(File root) {
        String url = LocalScriptSource.configUrl(root.getAbsolutePath());
        Config exists = AppDatabase.get().getConfigDao().find(url, 0);
        // create(type,url,name) 内部已 insert，与 ScriptManageDialog 登记口径一致
        return exists != null ? exists : Config.create(0, url, root.getName());
    }

    /**
     * 在当前已加载配置的站点里按落盘文件找站点：py/js 的 api、html 的
     * homePage 都是 file:// + 绝对路径（LocalScriptSource.newItem 口径）。
     * 须在该包配置 load 成功后调用；找不到返回 null。
     */
    public static Site findSite(File landed) {
        if (landed == null) return null;
        String raw = "file://" + landed.getAbsolutePath();
        // 站点对象经 Site.objectFrom 时 api/homePage 已被 UrlUtil.convert 改写成本地服务地址，
        // 只比 file:// 原形永远匹配不上——分享导入切了接口却切不到刚加入的站点即此因。两种形态都比。
        String converted = UrlUtil.convert(raw);
        try {
            for (Site site : VodConfig.get().getSites()) {
                if (raw.equals(site.getApi()) || converted.equals(site.getApi())
                        || raw.equals(site.getHomePage()) || converted.equals(site.getHomePage())) return site;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private ScriptImport() {
    }

    /* ---------------- 脚本压缩包落地（staging 全量校验后整体发布） ---------------- */

    public static final int ZIP_MAX_SCANNED = 1000;
    public static final int ZIP_MAX_LANDED = 200;
    public static final long ZIP_MAX_TOTAL_BYTES = 256L * 1024 * 1024;

    /**
     * 脚本 zip 落包：先全量解到包内唯一 staging 并校验（条目数/单条/总量/数量），
     * 全部通过才逐个发布到正式目录；损坏或超限整包拒绝，staging 在 finally 清除。
     *
     * @return 落地数量；整包拒绝返回 -1；包内无脚本返回 0
     */
    /** landScriptZip 的结果：count<0 整包拒绝；first 为第一个落地文件（count>0 时非空） */
    public static final class ZipOutcome {
        public final int count;
        public final File first;

        ZipOutcome(int count, File first) {
            this.count = count;
            this.first = first;
        }
    }

    public static int landScriptZip(File root, byte[] zipBytes, int entryCap) {
        return landScriptZipCore(root, zipBytes, entryCap).count;
    }

    public static ZipOutcome landScriptZipOutcome(File root, byte[] zipBytes, int entryCap) {
        return landScriptZipCore(root, zipBytes, entryCap);
    }

    private static ZipOutcome landScriptZipCore(File root, byte[] zipBytes, int entryCap) {
        if (root == null || zipBytes == null || zipBytes.length == 0) return new ZipOutcome(0, null);
        File staging = new File(root, ".import-staging-" + UUID.randomUUID());
        try {
            if (!staging.mkdirs()) return new ZipOutcome(-1, null);
            LinkedHashSet<String> rels = new LinkedHashSet<>();
            long total = 0;
            int scanned = 0;
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes), zipCharset(zipBytes))) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if (++scanned > ZIP_MAX_SCANNED) return new ZipOutcome(-1, null);
                    if (entry.isDirectory()) continue;
                    String entryName = entry.getName().replace('\\', '/');
                    if (entryName.contains("__MACOSX")) continue;
                    String base = entryName.substring(entryName.lastIndexOf('/') + 1);
                    if (base.startsWith(".")) continue;
                    String kind = kindOfName(base);
                    if (kind == null) continue;
                    String rel = zipScriptRel(entryName, kind);
                    if (rel == null) continue;
                    byte[] bytes = readEntryCapped(zip, entryCap);
                    if (bytes == null) return new ZipOutcome(-1, null);
                    if (bytes.length == 0) continue;
                    total += bytes.length;
                    if (total > ZIP_MAX_TOTAL_BYTES) return new ZipOutcome(-1, null);
                    if (landBytes(staging, rel, bytes) == null) return new ZipOutcome(-1, null);
                    rels.add(rel);
                    if (rels.size() > ZIP_MAX_LANDED) return new ZipOutcome(-1, null);
                }
            } catch (Exception e) {
                return new ZipOutcome(-1, null);
            }
            int landed = 0;
            File first = null;
            for (String rel : rels) {
                byte[] bytes;
                try (java.io.InputStream in = new java.io.FileInputStream(new File(staging, rel))) {
                    bytes = readEntryCapped(in, entryCap);
                } catch (Exception e) {
                    return new ZipOutcome(-1, null);
                }
                File dest = bytes == null ? null : landBytes(root, rel, bytes);
                if (dest == null) return new ZipOutcome(-1, null);
                if (first == null) first = dest;
                landed++;
            }
            return new ZipOutcome(landed, first);
        } finally {
            Path.clear(staging);
            staging.delete();
        }
    }

    private static byte[] readEntryCapped(java.io.InputStream in, int cap) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            if (out.size() > cap) return null;
        }
        return out.toByteArray();
    }

    /** 条目名 charset 预检：UTF-8 解出替换字符说明是无 UTF-8 标志的旧式包，整包改用 GBK */
    private static java.nio.charset.Charset zipCharset(byte[] zipBytes) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().indexOf('\uFFFD') >= 0) return java.nio.charset.Charset.forName("GBK");
            }
        } catch (Exception ignored) {
        }
        return java.nio.charset.StandardCharsets.UTF_8;
    }

    /** 无扩展名脚本的内容嗅探兜底（只认强特征，判不出返回 null 维持拒绝） */
    public static String kindOfContent(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        int start = 0;
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) start = 3;
        String head = new String(bytes, start, Math.min(bytes.length - start, 8192), java.nio.charset.StandardCharsets.UTF_8);
        String trimmed = head.trim().toLowerCase(java.util.Locale.ROOT);
        if (trimmed.startsWith("<!doctype html") || trimmed.startsWith("<html")) return "html";
        if (head.contains("from base.spider import") || head.contains("class Spider(BaseSpider)")) return "py";
        if (trimmed.startsWith("#!") && trimmed.contains("python")) return "py";
        if (head.contains("__JS_SPIDER__") || head.contains("export default")
                || head.contains("function homeContent") || head.contains("async homeContent")) return "js";
        return null;
    }

    /* ---------------- 远程脚本下载专用客户端（平台证书校验） ---------------- */

    private static volatile okhttp3.OkHttpClient secureClient;

    /**
     * 脚本/压缩包下载专用：克隆全仓共享客户端（保留代理总闸与拦截器），但把 TLS
     * 换回平台默认证书与主机名校验——全仓 trust-all 不能保护可执行代码下载。
     * 构建失败时退到裸 OkHttpClient（仍是平台校验），绝不退回 trust-all。
     */
    public static okhttp3.OkHttpClient secureDownloadClient() {
        if (secureClient != null) return secureClient;
        synchronized (ScriptImport.class) {
            if (secureClient != null) return secureClient;
            okhttp3.OkHttpClient built;
            try {
                javax.net.ssl.TrustManagerFactory tmf = javax.net.ssl.TrustManagerFactory
                        .getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
                tmf.init((java.security.KeyStore) null);
                javax.net.ssl.X509TrustManager platform = null;
                for (javax.net.ssl.TrustManager tm : tmf.getTrustManagers()) {
                    if (tm instanceof javax.net.ssl.X509TrustManager) platform = (javax.net.ssl.X509TrustManager) tm;
                }
                javax.net.ssl.SSLContext context = javax.net.ssl.SSLContext.getInstance("TLS");
                context.init(null, new javax.net.ssl.TrustManager[]{platform}, null);
                built = com.github.catvod.net.OkHttp.client().newBuilder()
                        .sslSocketFactory(context.getSocketFactory(), platform)
                        .hostnameVerifier(javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier())
                        .build();
            } catch (Exception e) {
                built = new okhttp3.OkHttpClient();
            }
            secureClient = built;
            return secureClient;
        }
    }
}
