package com.fongmi.android.tv.utils.localize;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.impl.Callback;
import com.google.gson.reflect.TypeToken;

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

    private static void save() {
        LocalizeFiles.write(LocalizeFiles.registryFile(), App.gson().toJson(cache));
    }
}
