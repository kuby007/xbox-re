package com.fongmi.android.tv.utils;

import android.os.Environment;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.db.AppDatabase;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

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
        try {
            if (!dir.exists() && !dir.mkdirs()) return null;
            File tmp = new File(dir, dest.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(bytes);
            }
            if (!tmp.renameTo(dest)) {
                try (FileOutputStream out = new FileOutputStream(dest)) {
                    out.write(bytes);
                }
                tmp.delete();
            }
            return dest;
        } catch (Exception e) {
            return null;
        }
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
        String target = "file://" + landed.getAbsolutePath();
        try {
            for (Site site : VodConfig.get().getSites()) {
                if (target.equals(site.getApi()) || target.equals(site.getHomePage())) return site;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private ScriptImport() {
    }
}
