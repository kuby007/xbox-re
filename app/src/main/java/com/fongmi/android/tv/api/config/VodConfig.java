package com.fongmi.android.tv.api.config;

import android.text.TextUtils;
import android.util.Log;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.CatSource;
import com.fongmi.android.tv.api.CspWarmup;
import com.fongmi.android.tv.api.Decoder;
import com.fongmi.android.tv.api.loader.BaseLoader;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Depot;
import com.fongmi.android.tv.bean.Parse;
import com.fongmi.android.tv.bean.Rule;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.setting.SiteFeature;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.setting.CustomCspSetting;
import com.fongmi.android.tv.utils.LocalScriptSource;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.android.tv.utils.localize.LocalizeEngine;
import com.fongmi.android.tv.web.ext.WebHomeExtensionRegistry;
import com.github.catvod.bean.Doh;
import com.github.catvod.bean.Header;
import com.github.catvod.bean.Proxy;
import com.github.catvod.utils.Json;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class VodConfig extends BaseConfig {

    private static final String TAG = VodConfig.class.getSimpleName();

    private Site home;
    private String wall;
    private Parse parse;
    private List<Doh> doh;
    private List<Rule> rules;
    private List<Site> sites;
    private List<String> ads;
    private List<String> flags;
    private List<Parse> parses;
    /** 动态注册站点（导入插件在内存里现拼的 Site，只活在内存、永不写入配置；自星辰 VodConfig 摘段，漏改2 补）。 */
    private final java.util.concurrent.ConcurrentHashMap<String, Site> dynamicSites = new java.util.concurrent.ConcurrentHashMap<>();

    public static VodConfig get() {
        return Loader.INSTANCE;
    }

    public static int getCid() {
        return get().getConfig().getId();
    }

    public static String getUrl() {
        return get().getConfig().getUrl();
    }

    public static String getDesc() {
        return get().getConfig().getDesc();
    }

    public static int getHomeIndex() {
        return get().getSites().indexOf(get().getHome());
    }

    public static boolean hasParse() {
        return !get().getParses().isEmpty();
    }

    public static void load(Config config, Callback callback) {
        get().clear().config(config).load(callback);
    }

    public VodConfig init() {
        return config(Config.vod());
    }

    public VodConfig config(Config config) {
        this.config = config;
        return this;
    }

    public VodConfig clear() {
        ads = null;
        doh = null;
        home = null;
        wall = null;
        parse = null;
        sites = null;
        flags = null;
        rules = null;
        parses = null;
        WebHomeExtensionRegistry.get().setGlobalSources(null, "");
        BaseLoader.get().clear();
        RuleConfig.get().invalidate();
        return this;
    }

    @Override
    protected String getTag() {
        return TAG;
    }

    @Override
    protected Config defaultConfig() {
        return Config.vod();
    }

    @Override
    protected void postEvent() {
        super.postEvent();
        ConfigEvent.vod();
    }

    @Override
    protected void load(Config config) throws Throwable {
        String url = config.getUrl();
        // 猫源地址是 Node bundle（*.js.md5）：先在本机把 Node 服务跑起来，
        // 再读它的 /config，并做 normalize，原配置加载逻辑完全不变。
        if (CatSource.isBundle(url)) {
            String serveUrl = CatSource.serve(url);
            String json = Decoder.getJson(serveUrl, TAG);
            checkJson(config, CatSource.normalize(serveUrl, Json.parse(json)));
            return;
        }
        String dir = "";
        try {
            dir = LocalScriptSource.dirOfUrl(url);
        } catch (Throwable ignored) {
        }
        String json;
        if (!TextUtils.isEmpty(dir)) {
            // 脚本文件夹订阅源：重扫目录后直接读只含 sites 的配置。
            // 不走 file:/ → 本机 HTTP 转换：该路径下 OkHttp 无法解析 file: 协议，
            // 会让站点列表始终为空（脚本管理弹窗有数据、切站列表没有的根因）。
            try {
                LocalScriptSource.refresh(dir);
                json = LocalScriptSource.buildJson(dir);
            } catch (Throwable ignored) {
                json = Decoder.getJson(UrlUtil.convert(LocalizeEngine.loadableUrl(url)), TAG);
            }
        } else {
            // 本地文件（本地化包/选文件登记）先规范化成 file:// 形态再 convert，
            // 裸路径与 file:/ 单斜杠形态 convert 不认、OkHttp 拒收（订阅切换加载失败的根因）。
            json = Decoder.getJson(UrlUtil.convert(LocalizeEngine.loadableUrl(url)), TAG);
        }
        checkJson(config, Json.parse(json).getAsJsonObject());
    }

    @Override
    protected boolean isLoaded() {
        return !getSites().isEmpty();
    }

    @Override
    protected void beforeLoad() {
        CspWarmup.reset();
    }

    @Override
    protected void onLoadSuccess() {
        CspWarmup.schedule("vod-config-loaded");
    }

    private void checkJson(Config config, JsonObject object) throws Throwable {
        if (object.has("msg")) {
            throw new Exception(object.get("msg").getAsString());
        } else if (object.has("urls")) {
            parseDepot(config, object);
        } else {
            parseConfig(config, object);
        }
    }

    private void parseDepot(Config config, JsonObject object) throws Throwable {
        List<Depot> items = Depot.arrayFrom(object.getAsJsonArray("urls").toString());
        List<Config> configs = new ArrayList<>();
        for (Depot item : items) configs.add(Config.find(item, VOD));
        if (configs.isEmpty()) throw new Exception("Depot urls is empty");
        load(this.config = configs.get(0));
        Config.delete(config.getUrl());
    }

    private void parseConfig(Config config, JsonObject object) {
        CustomCspSetting.inject(object);
        initList(object);
        initLive(config, object);
        initWall(config, object);
        initSite(config, object);
        initParse(config, object);
        WebHomeExtensionRegistry.get().setGlobalSources(object.get("webHomeExtensions"), config.getUrl());
        config.setLogo(Json.safeString(object, "logo"));
        config.setNotice(Json.safeString(object, "notice"));
        config.setDanmaku(Json.safeString(object, "danmaku"));
    }

    private void initList(JsonObject object) {
        setHeaders(Header.arrayFrom(fetchArray(object, "headers")));
        setProxy(Proxy.arrayFrom(fetchArray(object, "proxy")));
        setRules(Rule.arrayFrom(fetchArray(object, "rules")));
        setDoh(Doh.arrayFrom(fetchArray(object, "doh")));
        setFlags(Json.safeListString(object, "flags"));
        setHosts(Json.safeListString(object, "hosts"));
        setAds(Json.safeListString(object, "ads"));
    }

    private void initLive(Config config, JsonObject object) {
        if (Json.isEmpty(object, "lives")) return;
        Config temp = Config.find(config, LIVE).save();
        boolean sync = LiveConfig.get().needSync(config.getUrl());
        if (sync) LiveConfig.get().config(temp.update()).parse(object);
    }

    private void initWall(Config config, JsonObject object) {
        if (Json.isEmpty(object, "wallpaper")) return;
        this.wall = Json.safeString(object, "wallpaper");
        Config temp = Config.find(wall, config.getName(), WALL).save();
        boolean sync = WallConfig.get().needSync(wall);
        if (sync) WallConfig.get().config(temp.update());
    }

    private void initSite(Config config, JsonObject object) {
        String spider = Json.safeString(object, "spider");
        BaseLoader.get().parseJar(spider, true);
        setSites(Json.safeListElement(object, "sites").stream().map(e -> Site.objectFrom(e, spider)).distinct().collect(Collectors.toCollection(ArrayList::new)));
        Map<String, Site> items = Site.findAll().stream().collect(Collectors.toMap(Site::getKey, Function.identity()));
        getSites().forEach(site -> { site.sync(items.get(site.getKey())); SiteFeature.onConfigParsed(site); });
        CustomCspSetting.Result custom = CustomCspSetting.inject(getSites());
        Site home = !custom.home().isEmpty() ? custom.home() : getSites().stream().filter(item -> item.getKey().equals(config.getHome())).findFirst().orElse(getSites().isEmpty() ? new Site() : getSites().get(0));
        setHome(config, home, false);
    }

    /** 站点切换弹窗「刷新」专用：只替换站点列表数据（脚本文件夹重扫解析后调用），处理与
     *  initSite 的站点段一致（同步持久状态、特性钩子、自定义源注入、当前站选中标记），
     *  但不重载配置、不清爬虫、不发任何事件——首页宫格数据不受影响（用户口径）。 */
    public void refreshSites(List<Site> newSites) {
        setSites(newSites);
        Map<String, Site> items = Site.findAll().stream().collect(Collectors.toMap(Site::getKey, Function.identity()));
        getSites().forEach(site -> { site.sync(items.get(site.getKey())); SiteFeature.onConfigParsed(site); });
        CustomCspSetting.Result custom = CustomCspSetting.inject(getSites());
        Site current = getHome();
        Site match = !custom.home().isEmpty() ? custom.home() : getSites().stream().filter(item -> item.getKey().equals(current.getKey())).findFirst().orElse(getSites().isEmpty() ? new Site() : getSites().get(0));
        home = match;
        match.setSelected(true);
        getSites().forEach(item -> item.setSelected(match));
    }

    private void initParse(Config config, JsonObject object) {
        setParses(Json.safeListElement(object, "parses").stream().map(Parse::objectFrom).distinct().collect(Collectors.toCollection(ArrayList::new)));
        setParse(config, getParses().isEmpty() ? new Parse() : getParses().stream().filter(item -> item.getName().equals(config.getParse())).findFirst().orElse(getParses().get(0)), false);
    }

    public List<Site> getSites() {
        return sites == null ? Collections.emptyList() : sites;
    }

    private void setSites(List<Site> sites) {
        this.sites = sites;
    }

    public List<Parse> getParses() {
        return parses == null ? Collections.emptyList() : parses;
    }

    private void setParses(List<Parse> parses) {
        if (!parses.isEmpty()) parses.add(0, Parse.god());
        this.parses = parses;
    }

    public List<Doh> getDoh() {
        List<Doh> items = Doh.get(App.get());
        if (doh == null) return items;
        items.removeAll(doh);
        items.addAll(doh);
        return items;
    }

    private void setDoh(List<Doh> doh) {
        this.doh = doh;
    }

    public List<Rule> getRules() {
        return rules == null ? Collections.emptyList() : rules;
    }

    private void setRules(List<Rule> rules) {
        this.rules = rules;
        RuleConfig.get().invalidate();
    }

    public List<Parse> getParses(int type) {
        return getParses().stream().filter(item -> item.getType() == type).toList();
    }

    public List<Parse> getParses(int type, String flag) {
        List<Parse> items = getParses(type);
        List<Parse> filter = items.stream().filter(item -> item.getExt().getFlag().contains(flag)).toList();
        return filter.isEmpty() ? items : filter;
    }

    public List<String> getFlags() {
        return flags == null ? Collections.emptyList() : flags;
    }

    private void setFlags(List<String> flags) {
        this.flags = flags;
    }

    public List<String> getAds() {
        return ads == null ? Collections.emptyList() : ads;
    }

    private void setAds(List<String> ads) {
        this.ads = ads;
        RuleConfig.get().invalidate();
    }

    public Parse getParse() {
        return parse == null ? new Parse() : parse;
    }

    public void setParse(Parse parse) {
        setParse(getConfig(), parse, true);
    }

    public Site getHome() {
        return home == null ? new Site() : home;
    }

    public void setHome(Site site) {
        setHome(getConfig(), site, true);
        RefreshEvent.home();
    }

    public String getWall() {
        return TextUtils.isEmpty(wall) ? "" : wall;
    }

    public Parse getParse(String name) {
        return getParses().stream().filter(item -> item.getName().equals(name)).findFirst().orElse(new Parse());
    }

    public Site getSite(String key) {
        Site site = getSites().stream().filter(item -> item.getKey().equals(key)).findFirst().orElse(null);
        if (site == null) site = dynamicSites.get(key);
        return site == null ? new Site() : site;
    }

    /**
     * 注册动态站点（如导入插件现拼的 py/js 脚本源），使详情/播放能按 key
     * 经 {@link #getSite(String)} 解析到它。只进内存，永不写入配置。
     */
    public void registerDynamicSite(Site site) {
        if (site != null && !TextUtils.isEmpty(site.getKey())) dynamicSites.put(site.getKey(), site);
    }

    // ── 导入待开标记（确定性打开的凭据，自星辰 VodConfig 摘段，漏改2 补）──
    // setHome 发的 RefreshEvent.home 是普通 EventBus 事件：首页 Fragment 尚不存在
    // （冷开）或其生命周期时点对不上时就丢了。改走持久标记：导入成功登记目标 key，
    // 首页 Fragment 在 initView／onResume／切回可见任一时点自查消费——只要它最终
    // 露面就必然补开，不依赖事件送达。标记落 SharedPreferences，进程被杀也不丢。
    private static final String IMPORT_PREFS = "xc_import";
    private static final String KEY_PENDING_IMPORT = "pending_home_key";
    private volatile String pendingImportKey;

    /** 导入成功且 setHome 已落到当前 home 后登记待开目标（调用方负责核对 home key）。
     *  @return 持久化是否成功；失败时内存标记仍在（本进程内可消费），但进程被杀后会丢。 */
    public boolean markImportedHome(String key) {
        if (TextUtils.isEmpty(key)) return false;
        pendingImportKey = key;
        try {
            // commit 同步落盘回成败：apply 的异步写失败无从感知，标记会静默丢失。
            boolean ok = App.get().getSharedPreferences(IMPORT_PREFS, android.content.Context.MODE_PRIVATE)
                    .edit().putString(KEY_PENDING_IMPORT, key).commit();
            if (!ok) Log.e(TAG, "markImportedHome persist failed key=" + key);
            return ok;
        } catch (Throwable t) {
            Log.e(TAG, "markImportedHome persist failed", t);
            return false;
        }
    }

    /** 读待开目标（不消费）；没有返回 null。 */
    public String pendingImportedHome() {
        if (pendingImportKey != null) return pendingImportKey;
        try {
            pendingImportKey = App.get().getSharedPreferences(IMPORT_PREFS, android.content.Context.MODE_PRIVATE)
                    .getString(KEY_PENDING_IMPORT, null);
        } catch (Throwable t) {
            Log.e(TAG, "pendingImportedHome read failed", t);
        }
        return pendingImportKey;
    }

    /** 首页已按待开目标补开后清除标记。 */
    public void clearImportedHome() {
        pendingImportKey = null;
        try {
            App.get().getSharedPreferences(IMPORT_PREFS, android.content.Context.MODE_PRIVATE)
                    .edit().remove(KEY_PENDING_IMPORT).apply();
        } catch (Throwable ignored) {
        }
    }

    private void setParse(Config config, Parse parse, boolean save) {
        this.parse = parse;
        this.parse.setSelected(true);
        config.setParse(parse.getName());
        getParses().forEach(item -> item.setSelected(parse));
        if (save) config.save();
    }

    private void setHome(Config config, Site site, boolean save) {
        home = site;
        home.setSelected(true);
        config.setHome(home.getKey());
        if (save) config.save();
        getSites().forEach(item -> item.setSelected(home));
        SiteFeature.apply();
    }

    private static class Loader {
        static volatile VodConfig INSTANCE = new VodConfig();
    }
}
