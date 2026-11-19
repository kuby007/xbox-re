package com.fongmi.android.tv.api.loader;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.setting.SiteFeature;
import com.fongmi.chaquo.Loader;
import com.fongmi.chaquo.ProxyEnv;
import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderNull;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PyLoader {

    private final ConcurrentHashMap<String, Spider> spiders;
    private final ConcurrentHashMap<String, String> keyApis;
    private final Loader loader;
    private volatile String recent;

    public PyLoader() {
        spiders = new ConcurrentHashMap<>();
        keyApis = new ConcurrentHashMap<>();
        loader = new Loader();
    }

    public void clear() {
        spiders.values().forEach(Spider::destroy);
        spiders.clear();
        keyApis.clear();
        recent = null;
    }

    /**
     * 按脚本文件单清（导入插件覆盖同名脚本后调用）：销毁 api 指向该文件的
     * 蜘蛛实例，下次取用按新文件重建。本仓 SiteApi 无播放/首页结果缓存，
     * 星辰原版在此连带清的两级缓存于本仓不存在，无需处理。
     */
    public void invalidateScript(String absolutePath) {
        if (absolutePath == null) return;
        for (Map.Entry<String, String> e : keyApis.entrySet()) {
            if (!absolutePath.equals(e.getValue())) continue;
            Spider spider = spiders.remove(e.getKey());
            if (spider != null) spider.destroy();
            if (e.getKey().equals(recent)) recent = null;
        }
    }

    public void setRecent(String recent) {
        this.recent = recent;
    }

    public Spider getSpider(String key, String api, String ext) {
        if (api != null) keyApis.put(key, api);
        return spiders.computeIfAbsent(key, k -> {
            try {
                // Loader 构造时已启动 Python；按当前总闸刷新 os.environ，
                // 让 requests / urllib 立即走代理，无需重载脚本、无需改 ext。
                ProxyEnv.apply(SiteFeature.globalUrl());
                Spider spider = loader.spider(api, key);
                spider.siteKey = key;
                spider.init(App.get(), normalizeExt(ext));
                return spider;
            } catch (Throwable e) {
                e.printStackTrace();
                return new SpiderNull();
            }
        });
    }

    private String normalizeExt(String ext) {
        String value = TextUtils.isEmpty(ext) ? "" : ext.trim();
        // Many live Python spiders treat ext as an option object and call .get().
        // TV-style configs commonly express an empty extension as [], which would
        // otherwise deserialize to a list and crash those spiders during init.
        return "[]".equals(value) ? "{}" : ext;
    }

    public Object[] proxy(Map<String, String> params) throws Exception {
        if (recent == null) return null;
        Spider spider = spiders.get(recent);
        return spider != null ? spider.proxy(params) : null;
    }
}
