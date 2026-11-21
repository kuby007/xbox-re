package com.fongmi.android.tv.remote;

import android.text.TextUtils;

import com.fongmi.android.tv.api.Decoder;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Depot;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.android.tv.utils.localize.LocalizeEngine;
import com.github.catvod.utils.Json;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashSet;
import java.util.Set;

public final class RemoteConfigSiteParser {

    private static final String TAG = RemoteConfigSiteParser.class.getSimpleName();

    private RemoteConfigSiteParser() {
    }

    public static JsonObject parse(Config config, String selectedKey, String selectedName) throws Exception {
        if (config == null || config.isEmpty()) throw new IllegalArgumentException("Missing vod config url");
        // 与 VodConfig/LiveConfig 同一收口（P-11 同族）：本地包登记形态（裸路径/file:/）先规范化再 convert，
        // 否则远程控制/远程信任解析本地包配置时 OkHttp 拒收非 http 地址。
        JsonObject object = Json.parse(Decoder.getJson(UrlUtil.convert(LocalizeEngine.loadableUrl(config.getUrl())), TAG)).getAsJsonObject();
        if (object.has("msg")) throw new IllegalStateException(object.get("msg").getAsString());
        if (object.has("urls")) return parseDepot(config, object, selectedKey, selectedName);
        return sitesData(config, object, selectedKey, selectedName);
    }

    private static JsonObject parseDepot(Config config, JsonObject object, String selectedKey, String selectedName) throws Exception {
        for (Depot depot : Depot.arrayFrom(object.getAsJsonArray("urls").toString())) {
            if (depot == null || TextUtils.isEmpty(depot.getUrl())) continue;
            return parse(new Config().type(0).url(depot.getUrl()).name(depot.getName()), selectedKey, selectedName);
        }
        throw new IllegalStateException("Depot urls is empty");
    }

    private static JsonObject sitesData(Config config, JsonObject object, String selectedKey, String selectedName) {
        JsonObject data = new JsonObject();
        JsonArray sites = new JsonArray();
        Set<String> keys = new HashSet<>();
        String spider = Json.safeString(object, "spider");
        for (JsonElement element : Json.safeListElement(object, "sites")) {
            Site site = Site.objectFrom(element, spider);
            if (site == null || TextUtils.isEmpty(site.getKey())) continue;
            if (!keys.add(site.getKey())) continue;
            JsonObject item = new JsonObject();
            item.addProperty("key", site.getKey());
            item.addProperty("name", site.getName());
            item.addProperty("homePage", site.hasHomePage());
            item.addProperty("selected", isSelected(site, selectedKey, selectedName));
            sites.add(item);
        }
        data.add("sites", sites);
        data.addProperty("url", config.getUrl());
        data.addProperty("name", config.getName());
        return data;
    }

    private static boolean isSelected(Site site, String selectedKey, String selectedName) {
        if (!TextUtils.isEmpty(selectedKey)) return TextUtils.equals(site.getKey(), selectedKey);
        return !TextUtils.isEmpty(selectedName) && TextUtils.equals(site.getName(), selectedName);
    }
}
