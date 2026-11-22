package com.fongmi.android.tv.utils.localize;

import android.net.Uri;
import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.utils.LocalScriptSource;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * 接口名册：接口管理界面的全部已知接口（名称 + 原始地址 + 上线状态）。
 * 上线 = 该接口在 App 的接口列表（Config 表 type=0）中存在；下线 = 接口管理
 * 主动移出列表，名册条目保留。名册每次读取时与 Config 表对账：列表里新增的
 * 接口自动入册（上线）；名册记为上线却已不在列表里的接口，视为在点播接口
 * 切换里被真删除，名册同步注销并清其工作状态；记为下线的条目不受影响。
 */
public final class InterfaceRegistry {

    private static final int TYPE_VOD = 0;

    public static final class Entry {
        public String name;
        public String url;
        public boolean reg;

        public Entry() {
        }

        Entry(String name, String url, boolean reg) {
            this.name = name;
            this.url = url;
            this.reg = reg;
        }
    }

    private static List<Entry> cache;

    private InterfaceRegistry() {
    }

    /** 名册文件被外部整表替换（如备份恢复）后调用：丢弃内存缓存，下次读取按新文件重载。 */
    public static synchronized void invalidate() {
        cache = null;
    }

    public static synchronized List<Entry> load() {
        if (cache == null) {
            cache = new ArrayList<>();
            String json = LocalizeFiles.read(LocalizeFiles.registryFile());
            if (!TextUtils.isEmpty(json)) {
                try {
                    Type type = TypeToken.getParameterized(List.class, Entry.class).getType();
                    List<Entry> saved = App.gson().fromJson(json, type);
                    if (saved != null) {
                        for (Entry e : saved) if (e != null && !TextUtils.isEmpty(e.url)) cache.add(e);
                    }
                } catch (Exception ignored) {
                    cache.clear();
                }
            }
        }
        syncWithConfigs();
        return new ArrayList<>(cache);
    }

    public static synchronized Entry find(String url) {
        load();
        return findLocked(url);
    }

    /** 新增接口进名册（默认下线，上线由调用方决定）；已存在则只更新名称。 */
    public static synchronized Entry add(String name, String url) {
        if (TextUtils.isEmpty(url)) return null;
        load();
        Entry entry = findLocked(url);
        if (entry == null) {
            entry = new Entry(name, url, false);
            cache.add(entry);
        } else if (!TextUtils.isEmpty(name)) {
            entry.name = name;
        }
        save();
        return entry;
    }

    /** 按给定顺序重排名册并落盘（统一卡接口管理卡的排序即注册，UM 可见即可得）。 */
    public static synchronized void saveOrder(List<Entry> ordered) {
        load();
        List<Entry> next = new ArrayList<>();
        for (Entry e : ordered) if (e != null && cache.contains(e)) next.add(e);
        for (Entry e : cache) if (!next.contains(e)) next.add(e);
        cache.clear();
        cache.addAll(next);
        save();
    }

    public static synchronized void remove(Entry entry) {
        if (entry == null) return;
        load();
        if (entry.reg) Config.delete(entry.url, TYPE_VOD);
        cache.remove(entry);
        InterfaceWorkState.delete(entry.url);
        save();
    }

    /** 批量注销（卡1 批量删/弃）：一次读、一次写；工作状态文件逐条清（各自独立文件）。 */
    public static synchronized void removeAll(List<Entry> entries) {
        if (entries == null || entries.isEmpty()) return;
        load();
        Set<String> urls = new HashSet<>();
        for (Entry e : entries) if (e != null && !TextUtils.isEmpty(e.url)) urls.add(e.url);
        if (urls.isEmpty()) return;
        for (String url : urls) {
            Entry e = findLocked(url);
            if (e == null) continue;
            if (e.reg) Config.delete(url, TYPE_VOD);
            cache.remove(e);
            InterfaceWorkState.delete(url);
        }
        save();
    }

    /**
     * 批量互换分区（卡1 ⇄）：一次读、一次写，中途不做任何接口加载——旧逐条
     * setOnline 每条都整表读+写+查一遍 Config，当前接口被下线还会整包加载接替者，
     * 几十个条目连环触发就是严重卡顿（P-37）。全部落定后若当前接口已下线，
     * 最多整包加载一次接替接口；一个上线接口都不剩时不强行加载，保留内存中的
     * 当前配置（用户主动全下线的收尾，不反复加载空转）。
     */
    public static synchronized void swapOnline(Set<String> toOnline, Set<String> toOffline) {
        if (toOnline.isEmpty() && toOffline.isEmpty()) return;
        load();
        String current = currentUrl();
        boolean currentOffline = false;
        for (Entry e : cache) {
            if (toOnline.contains(e.url) && !e.reg) {
                Config.find(e.url, e.name, TYPE_VOD);
                e.reg = true;
            } else if (toOffline.contains(e.url) && e.reg) {
                Config.delete(e.url, TYPE_VOD);
                e.reg = false;
                if (e.url.equals(current)) currentOffline = true;
            }
        }
        save();
        if (currentOffline) {
            for (Entry next : cache) {
                if (next.reg) {
                    VodConfig.load(Config.find(next.url, next.name, TYPE_VOD), new Callback());
                    break;
                }
            }
        }
    }

    /**
     * 切换上线状态。上线 = 确保 Config 记录存在；下线 = 删除 Config 记录。
     * 若被下线的是当前正在用的接口，自动加载名册里下一个上线接口顶上。
     */
    public static synchronized void setOnline(Entry entry, boolean online) {
        if (entry == null || TextUtils.isEmpty(entry.url)) return;
        load();
        if (online) {
            Config.find(entry.url, entry.name, TYPE_VOD);
            entry.reg = true;
            save();
            return;
        }
        boolean wasCurrent = entry.url.equals(currentUrl());
        Config.delete(entry.url, TYPE_VOD);
        entry.reg = false;
        save();
        if (wasCurrent) {
            for (Entry next : cache) {
                if (next != entry && next.reg) {
                    VodConfig.load(Config.find(next.url, next.name, TYPE_VOD), new Callback());
                    break;
                }
            }
        }
    }

    private static Entry findLocked(String url) {
        if (url == null) return null;
        for (Entry e : cache) if (url.equals(e.url)) return e;
        return null;
    }

    private static String currentUrl() {
        try {
            return VodConfig.getUrl();
        } catch (Exception e) {
            return null;
        }
    }

    private static void syncWithConfigs() {
        boolean changed = false;
        Set<String> urls = new HashSet<>();
        for (Config config : Config.getAll(TYPE_VOD)) {
            if (config == null || TextUtils.isEmpty(config.getUrl())) continue;
            urls.add(config.getUrl());
            if (findLocked(config.getUrl()) == null) {
                String name = TextUtils.isEmpty(config.getName()) ? config.getDisplayName() : config.getName();
                cache.add(new Entry(name, config.getUrl(), true));
                changed = true;
            }
        }
        Iterator<Entry> it = cache.iterator();
        while (it.hasNext()) {
            Entry e = it.next();
            // 名称修复：历史条目的名称是原始地址本身（旧版显示名对本地地址原样返回）时，
            // 按本地命名口径重算——脚本订阅源用文件夹名，直接选的 json 用文件名去扩展名。
            // 本地化包条目名称没带 |本 后缀的（存量包）同样重算补齐，与在线原接口防重名。
            if (isRawAddressName(e) || (LocalizeEngine.isPackageFile(e.url) && !e.name.endsWith(LocalizeEngine.LOCAL_SUFFIX))) {
                String fixed = nameForUrl(e.url);
                if (!TextUtils.isEmpty(fixed) && !fixed.equals(e.name)) {
                    e.name = fixed;
                    changed = true;
                }
            }
            if (urls.contains(e.url)) {
                if (!e.reg) {
                    e.reg = true;
                    changed = true;
                }
            } else if (e.reg) {
                // 名册记为上线、点播列表里却已消失 = 在点播接口切换里被真删除：
                // 名册同步注销并清工作状态（接口管理自己的下线走 setOnline，不经这里）
                it.remove();
                InterfaceWorkState.delete(e.url);
                changed = true;
            }
        }
        if (changed) save();
    }

    /** 条目名称是否还是原始地址本身（未命名/旧版原样登记）。 */
    private static boolean isRawAddressName(Entry e) {
        return TextUtils.isEmpty(e.name) || e.name.equals(e.url) || e.name.startsWith("file:") || e.name.startsWith("/");
    }

    /** 按地址推导显示名（本地命名口径）：脚本订阅源取文件夹名，本地文件取文件名去扩展名；远程或推导不出返回空。 */
    static String nameForUrl(String url) {
        if (TextUtils.isEmpty(url)) return "";
        if (LocalScriptSource.isStoreUrl(url)) {
            String dir = LocalScriptSource.dirOfUrl(url);
            if (!TextUtils.isEmpty(dir)) return new File(dir).getName();
        }
        if (!LocalizeEngine.isLocalUrl(url)) return "";
        File file = LocalizeEngine.localFile(url);
        String name = file == null ? "" : file.getName();
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        if (name.isEmpty()) return "";
        name = Uri.decode(name);
        // 本地化包与在线原接口防重名：包的显示名一律带 |本 后缀（用户定版）。
        // 新包的 JSON 文件名已自带（{名称}|本.json）；存量包文件名没带时在名册显示层补齐，文件不动。
        if (LocalizeEngine.isPackageFile(url) && !name.endsWith(LocalizeEngine.LOCAL_SUFFIX)) name += LocalizeEngine.LOCAL_SUFFIX;
        return name;
    }

    private static void save() {
        LocalizeFiles.write(LocalizeFiles.registryFile(), App.gson().toJson(cache));
    }
}
