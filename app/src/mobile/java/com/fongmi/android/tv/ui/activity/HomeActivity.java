package com.fongmi.android.tv.ui.activity;

import android.app.PendingIntent;
import android.app.SearchManager;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.TextUtils;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.lab.LabActivity;
import com.fongmi.android.tv.cache.CacheConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.databinding.ActivityHomeBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.event.ServerEvent;
import com.fongmi.android.tv.event.StateEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.google.android.material.color.MaterialColors;
import com.fongmi.android.tv.player.Source;
import com.fongmi.android.tv.receiver.ShortcutReceiver;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.setting.HomeButtonSetting;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.dialog.ExitConfirmDialog;
import com.fongmi.android.tv.ui.custom.FragmentStateManager;
import com.fongmi.android.tv.ui.fragment.SettingPersonalFragment;
import com.fongmi.android.tv.ui.fragment.SettingEnhanceFragment;
import com.fongmi.android.tv.ui.fragment.SettingDanmakuFragment;
import com.fongmi.android.tv.ui.fragment.SettingFragment;
import com.fongmi.android.tv.ui.fragment.SettingPlayerFragment;
import com.fongmi.android.tv.ui.fragment.VodFragment;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.MobileWindow;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.android.tv.utils.Util;
import com.fongmi.android.tv.web.WebHomeChromeStartup;
import com.fongmi.android.tv.web.WebHomeViewport;
import com.github.catvod.net.OkHttp;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.widget.ImageViewCompat;

import com.fongmi.android.tv.utils.ResUtil;
import com.google.gson.JsonObject;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class HomeActivity extends BaseActivity implements WebHomeChromeController.Host {

    public static final String EXTRA_NAV_POSITION = "nav_position";
    private static final String STATE_RETURN_VOD_FROM_ENHANCE = "returnVodFromEnhance";
    private static final String STATE_CURRENT_POSITION = "currentPosition";

    private FragmentStateManager mManager;
    private ActivityHomeBinding mBinding;
    private WebHomeChromeController mChrome;
    private Config mStartupConfig;
    private boolean wideWindow;
    private int currentPosition;
    private boolean returnVodFromEnhance;
    private int mNavRevision = -1;

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityHomeBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        checkAction(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.Theme_App);
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        wideWindow = MobileWindow.isWide(this);
        returnVodFromEnhance = savedInstanceState != null && savedInstanceState.getBoolean(STATE_RETURN_VOD_FROM_ENHANCE);
        currentPosition = savedInstanceState == null ? 0 : savedInstanceState.getInt(STATE_CURRENT_POSITION, 0);
        mStartupConfig = Config.vod();
        mChrome = new WebHomeChromeController(this, mBinding, this, savedInstanceState, WebHomeChromeStartup.restore(mStartupConfig));
        mBinding.getRoot().addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> checkWindowShape(right - left, bottom - top));
        applyHomeChrome();
        PermissionUtil.requestFile(this, allGranted -> PermissionUtil.requestNotify(this));
        initFragment(savedInstanceState);
        initConfig();
    }

    // 悬浮胶囊图层关闭时（P-75，P-85 改自绘行）：底栏撤悬浮——宽度拉回通栏、去四周留白与内距、改主题实底贴底，内容区改停靠其上方（高度仍 48dp）；格子在 setNavigation 里按关层态 weight 均分。五个设置页的悬浮让位经片段生命周期回调归零。开启时布局即现状、不做任何处理。
    private void applyHomeChrome() {
        if (PlayerSetting.isHomeChrome()) return;
        RelativeLayout.LayoutParams navParams = (RelativeLayout.LayoutParams) mBinding.navigation.getLayoutParams();
        navParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
        navParams.setMarginStart(0);
        navParams.setMarginEnd(0);
        navParams.bottomMargin = 0;
        mBinding.navigation.setLayoutParams(navParams);
        mBinding.navigation.setPadding(0, 0, 0, 0);
        mBinding.navigation.setBackgroundColor(MaterialColors.getColor(mBinding.navigation, com.google.android.material.R.attr.colorSurface, 0xFF000000));
        RelativeLayout.LayoutParams containerParams = (RelativeLayout.LayoutParams) mBinding.container.getLayoutParams();
        containerParams.addRule(RelativeLayout.ABOVE, R.id.navigation);
        mBinding.container.setLayoutParams(containerParams);
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(new FragmentManager.FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f, @NonNull View v, @Nullable Bundle savedInstanceState) {
                if (f instanceof SettingFragment || f instanceof SettingPlayerFragment || f instanceof SettingEnhanceFragment || f instanceof SettingDanmakuFragment || f instanceof SettingPersonalFragment) {
                    NestedScrollView scroll = findNestedScroll(v);
                    if (scroll != null) scroll.setPadding(scroll.getPaddingLeft(), scroll.getPaddingTop(), scroll.getPaddingRight(), 0);
                }
            }
        }, true);
    }

    private static NestedScrollView findNestedScroll(View view) {
        if (view instanceof NestedScrollView scroll) return scroll;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                NestedScrollView found = findNestedScroll(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 首页按钮定制变更后（实验室弹窗改「显示入口」也会 bump 版本号），
        // 回到首页按配置版本号决定是否重建底部导航。
        if (mNavRevision != HomeButtonSetting.revision()) setNavigation();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putBoolean(STATE_RETURN_VOD_FROM_ENHANCE, returnVodFromEnhance);
        outState.putInt(STATE_CURRENT_POSITION, currentPosition);
        if (mChrome != null) mChrome.save(outState);
        super.onSaveInstanceState(outState);
    }

    private void checkAction(Intent intent) {
        if (intent.hasExtra(EXTRA_NAV_POSITION)) {
            change(intent.getIntExtra(EXTRA_NAV_POSITION, 0));
            intent.removeExtra(EXTRA_NAV_POSITION);
        } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            PermissionUtil.requestFile(this, allGranted -> checkType(intent));
        } else if (Intent.ACTION_SEARCH.equals(intent.getAction())) {
            String keyword = intent.getStringExtra(SearchManager.QUERY);
            if (!TextUtils.isEmpty(keyword)) SearchActivity.start(this, keyword);
        }
    }

    // SEND 分享已收口到总门 ImportActivity 一个组件：本页的 SEND 清单申报已摘除，
    // 分诊逻辑在总门 onCreate（网址文本推送播放、其余文本转交海阔、文件流走嗅探分发）。
    // 此前本页与总门各申报一半 SEND，文件管理器以 */* 类型分享时两个组件同时命中，
    // 分享面板里出现两个同名 OK影视+——收口后只剩一个。

    private void checkType(Intent intent) {
        if ("text/plain".equals(intent.getType()) || UrlUtil.path(intent.getData()).endsWith(".m3u")) {
            loadLive("file:/" + FileChooser.getPathFromUri(intent.getData()));
        } else {
            VideoActivity.push(this, intent.getData().toString());
        }
    }

    private void initFragment(Bundle savedInstanceState) {
        mManager = new FragmentStateManager(mBinding.container, getSupportFragmentManager(), position -> switch (position) {
            case 0 -> VodFragment.newInstance();
            case 1 -> SettingFragment.newInstance();
            case 2 -> SettingPlayerFragment.newInstance();
            case 3 -> SettingEnhanceFragment.newInstance();
            case 4 -> SettingDanmakuFragment.newInstance();
            case 5 -> SettingPersonalFragment.newInstance();
            default -> null;
        });
        if (savedInstanceState == null) change(0);
        else restorePosition(currentPosition);
    }

    private void restorePosition(int position) {
        setNavigation();
        syncNavigationSelection();
        changeFragment(position <= 0 ? 0 : position);
    }

    private void initConfig() {
        VodConfig.get().config(mStartupConfig == null ? Config.vod() : mStartupConfig).load(getCallback());
        LiveConfig.get().init().load();
        WallConfig.get().init();
    }

    private Callback getCallback() {
        return new Callback() {
            @Override
            public void success() {
                checkAction(getIntent());
            }

            @Override
            public void error(String msg) {
                resetVodChrome();
                checkAction(getIntent());
                StateEvent.empty();
                Notify.show(msg);
            }
        };
    }

    private void loadLive(String url) {
        LiveConfig.load(Config.find(url, 1), new Callback() {
            @Override
            public void success() {
                openLive();
            }
        });
    }

    /**
     * 底部导航按「首页按钮定制」配置全量重建：点播/设置固定居首尾、直播居点播之后
     * （三者位置/顺序/显隐不可定制，直播仍按 LiveConfig.hasUrl() 业务显隐），中间是
     * 底部区里可见的可动按钮（历史/收藏/缓存/小程序/实验室）。缓存总开关关时缓存
     * 按钮强制隐藏（渲染层门）。重建后重挂直播长按快捷方式监听。
     * 拼装总数硬钳制在 HomeButtonSetting.MAX_BOTTOM_ITEMS 内（上限 6：胶囊收拢宽度的
     * 合理边界，计数口径与旧菜单时代一致——直播无论是否渲染都占一个计数位）：
     * 模型层已做容量约束与存量自愈，这里是渲染兜底——异常配置只少渲染尾部可动项。
     */
    private void setNavigation() {
        mBinding.navigation.removeAllViews();
        int count = 0;
        addNavCell(R.id.vod, R.drawable.ic_nav_vod, R.string.nav_vod);
        count++;
        if (LiveConfig.hasUrl()) addNavCell(R.id.live, R.drawable.ic_nav_live, R.string.nav_live);
        count++;
        for (String id : HomeButtonSetting.getVisibleList(HomeButtonSetting.AREA_BOTTOM)) {
            if (HomeButtonSetting.CACHE.equals(id) && !CacheConfig.get().isEnabled()) continue;
            if (count >= HomeButtonSetting.MAX_BOTTOM_ITEMS - 1) break;
            int itemId = navMenuId(id);
            if (itemId == 0) continue;
            addNavCell(itemId, navIcon(id), navTitle(id));
            count++;
        }
        addNavCell(R.id.setting, R.drawable.ic_nav_setting, R.string.nav_setting);
        mNavRevision = HomeButtonSetting.revision();
        syncNavigationSelection();
        View live = mBinding.navigation.findViewById(R.id.live);
        if (live != null) live.setOnLongClickListener(this::addShortcut);
    }

    private static final int NAV_ICON_DP = 24;

    /**
     * 底部胶囊的格子（P-85，与顶部胶囊同构）：开启图层时固定 44dp 紧凑宽、胶囊按内容收拢；
     * 关闭图层时 weight 均分通栏。着色只在圆盘内（用户定版）：图标统一 colorOnSurface 不着色，
     * 选中格在图标背后垫一个圆盘（shape_nav_disc，主题既有色调 colorSecondaryContainer、随四主题自动调配），
     * 圆盘直径 = 图标边长 + 12dp——图标规格变、圆盘跟着变。按压反馈用无边框水波纹（背景层，不覆盖圆盘与图标）。
     */
    private void addNavCell(int itemId, int iconRes, int titleRes) {
        FrameLayout cell = new FrameLayout(this);
        cell.setId(itemId);
        TypedValue ripple = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)) cell.setBackgroundResource(ripple.resourceId);
        int discPx = ResUtil.dp2px(NAV_ICON_DP + 12);
        View disc = new View(this);
        disc.setBackgroundResource(R.drawable.shape_nav_disc);
        disc.setLayoutParams(new FrameLayout.LayoutParams(discPx, discPx, Gravity.CENTER));
        disc.setVisibility(View.GONE);
        cell.addView(disc);
        AppCompatImageView icon = new AppCompatImageView(this);
        icon.setImageResource(iconRes);
        icon.setContentDescription(getString(titleRes));
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(MaterialColors.getColor(icon, com.google.android.material.R.attr.colorOnSurface, 0xFF000000)));
        int iconPx = ResUtil.dp2px(NAV_ICON_DP);
        icon.setLayoutParams(new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER));
        cell.addView(icon);
        LinearLayoutCompat.LayoutParams params = PlayerSetting.isHomeChrome()
                ? new LinearLayoutCompat.LayoutParams(ResUtil.dp2px(44), ViewGroup.LayoutParams.MATCH_PARENT)
                : new LinearLayoutCompat.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        cell.setLayoutParams(params);
        cell.setOnClickListener(v -> onNavCellClick(itemId));
        mBinding.navigation.addView(cell);
    }

    private static int navMenuId(String id) {
        switch (id) {
            case HomeButtonSetting.HISTORY:
                return R.id.history;
            case HomeButtonSetting.KEEP:
                return R.id.keep;
            case HomeButtonSetting.CACHE:
                return R.id.cache;
            case HomeButtonSetting.HIKER:
                return R.id.hiker;
            case HomeButtonSetting.LAB:
                return R.id.lab;
            default:
                return 0;
        }
    }

    private static int navIcon(String id) {
        switch (id) {
            case HomeButtonSetting.HISTORY:
                return R.drawable.ic_nav_history;
            case HomeButtonSetting.KEEP:
                return R.drawable.ic_nav_keep;
            case HomeButtonSetting.CACHE:
                return R.drawable.ic_nav_cache;
            case HomeButtonSetting.HIKER:
                return R.drawable.ic_nav_hiker;
            case HomeButtonSetting.LAB:
                return R.drawable.ic_nav_lab;
            default:
                return 0;
        }
    }

    private static int navTitle(String id) {
        switch (id) {
            case HomeButtonSetting.HISTORY:
                return R.string.app_history;
            case HomeButtonSetting.KEEP:
                return R.string.app_keep;
            case HomeButtonSetting.CACHE:
                return R.string.app_cache;
            case HomeButtonSetting.HIKER:
                return R.string.nav_hiker;
            case HomeButtonSetting.LAB:
                return R.string.lab_title;
            default:
                return 0;
        }
    }

    private boolean openLive() {
        LiveActivity.start(this);
        return false;
    }

    private boolean addShortcut(View view) {
        ShortcutInfoCompat info = new ShortcutInfoCompat.Builder(this, getString(R.string.nav_live)).setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher)).setIntent(new Intent(Intent.ACTION_VIEW, null, this, LiveActivity.class)).setShortLabel(getString(R.string.nav_live)).build();
        PendingIntent pendingIntent = PendingIntent.getBroadcast(this, 0, new Intent(this, ShortcutReceiver.class).setAction(ShortcutReceiver.ACTION), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        ShortcutManagerCompat.requestPinShortcut(this, info, pendingIntent.getIntentSender());
        return true;
    }

    public void change(int position) {
        if (position != 3) returnVodFromEnhance = false;
        setNavigationVisible(true);
        if (position < 2) selectNavigation(position);
        else changeFragment(position);
    }

    public void setNavigationVisible(boolean visible) {
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) mBinding.container.getLayoutParams();
        if (visible) {
            params.addRule(RelativeLayout.ABOVE, R.id.navigation);
            mBinding.navigation.setVisibility(View.VISIBLE);
        } else {
            params.removeRule(RelativeLayout.ABOVE);
            mBinding.navigation.setVisibility(View.GONE);
        }
        mBinding.container.setLayoutParams(params);
        mBinding.getRoot().requestApplyInsets();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onConfigEvent(ConfigEvent event) {
        switch (event.type()) {
            case VOD:
                RefreshEvent.home();
                break;
            case COMMON:
                setNavigation();
                break;
            case BOOT:
                LiveActivity.start(this);
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onServerEvent(ServerEvent event) {
        if (event.type() == ServerEvent.Type.PUSH) VideoActivity.push(this, event.text());
        if (event.type() == ServerEvent.Type.SEARCH) SearchActivity.start(this, event.text());
    }

    // 格子点击路由（P-85 前身为 BottomNavigationView 的 onNavigationItemSelected，去向逐条不变）：
    // 点播/设置切片段，直播与其余可动项开独立页（圆盘不跟随，仍停在当前片段对应的固定格上）。
    private boolean onNavCellClick(int itemId) {
        returnVodFromEnhance = false;
        setNavigationVisible(true);
        boolean result;
        if (itemId == R.id.setting) result = changeFragment(1);
        else if (itemId == R.id.vod) result = changeFragment(0);
        else if (itemId == R.id.live) result = openLive();
        else if (itemId == R.id.lab) { LabActivity.start(this); result = false; }
        else if (itemId == R.id.hiker) { HkPageActivity.start(this); result = false; }
        else if (itemId == R.id.history) { HistoryActivity.start(this); result = false; }
        else if (itemId == R.id.keep) { KeepActivity.start(this); result = false; }
        else if (itemId == R.id.cache) { CacheActivity.start(this); result = false; }
        else result = false;
        syncNavigationSelection();
        return result;
    }

    private void selectNavigation(int position) {
        int itemId = position == 0 ? R.id.vod : R.id.setting;
        int selectedId = currentPosition == 0 ? R.id.vod : R.id.setting;
        if (selectedId == itemId) changeFragment(position);
        else onNavCellClick(itemId);
    }

    // 圆盘只跟随当前片段：点播片段 → 点播格，设置家族 → 设置格（与旧 BottomNavigationView 的选中同步同义）。
    private void syncNavigationSelection() {
        int selectedId = currentPosition == 0 ? R.id.vod : R.id.setting;
        for (int i = 0; i < mBinding.navigation.getChildCount(); i++) {
            View cell = mBinding.navigation.getChildAt(i);
            if (cell instanceof ViewGroup group && group.getChildCount() > 0) {
                group.getChildAt(0).setVisibility(cell.getId() == selectedId ? View.VISIBLE : View.GONE);
            }
        }
    }

    private boolean changeFragment(int position) {
        boolean changed = mManager.change(position);
        if (changed) currentPosition = position;
        refreshWebHomeChromeLayout();
        return changed;
    }

    private void refreshWebHomeChromeLayout() {
        if (mChrome != null) mChrome.refreshLayout();
    }

    private void resetVodChrome() {
        if (mChrome != null) mChrome.setLegacyToolbar(true);
    }

    public void applyWebHomeDefaultChrome(Site site) {
        if (!Setting.isWebHomeFullscreen()) {
            if (mChrome != null) mChrome.setChrome(normalWebHomeChrome());
            return;
        }
        if (mChrome != null) mChrome.applyDefault(WebHomeChromeStartup.resolve(VodConfig.get().getConfig(), site));
    }

    public void setWebHomeChrome(JsonObject payload) {
        if (!Setting.isWebHomeFullscreen()) {
            if (mChrome != null) mChrome.setChrome(normalWebHomeChrome());
            return;
        }
        if (isStartupChrome(payload)) WebHomeChromeStartup.remember(VodConfig.get().getConfig(), VodConfig.get().getHome(), payload);
        if (mChrome != null) mChrome.setChrome(payload);
    }

    private boolean isStartupChrome(JsonObject payload) {
        try {
            return payload != null && payload.has("startup") && payload.get("startup").getAsBoolean();
        } catch (Throwable e) {
            return false;
        }
    }

    public void restoreWebHomeChrome() {
        if (!Setting.isWebHomeFullscreen()) {
            if (mChrome != null) mChrome.setChrome(normalWebHomeChrome());
            return;
        }
        if (mChrome != null) mChrome.restore();
    }

    public void setWebHomeLegacyToolbar(boolean visible) {
        if (!Setting.isWebHomeFullscreen()) {
            if (mChrome != null) mChrome.setChrome(normalWebHomeChrome());
            return;
        }
        if (mChrome != null) mChrome.setLegacyToolbar(visible);
    }

    public void refreshWebHomeChromeState() {
        onWebHomeChromeChanged(getWebHomeChromeMode());
    }

    private JsonObject normalWebHomeChrome() {
        JsonObject object = new JsonObject();
        object.addProperty("mode", "normal");
        return object;
    }

    public void openVod() {
        resetVodChrome();
        setNavigationVisible(true);
        onNavCellClick(R.id.vod);
        VodFragment fragment = (VodFragment) mManager.getFragment(0);
        if (fragment != null) fragment.openVodHome();
    }

    public void openEnhanceFromVod() {
        returnVodFromEnhance = true;
        setNavigationVisible(true);
        changeFragment(3);
    }

    public String getWebHomeChromeMode() {
        return mChrome == null ? "normal" : mChrome.getMode();
    }

    public WebHomeViewport getWebHomeViewport() {
        return mChrome == null ? WebHomeViewport.EMPTY : mChrome.getViewport();
    }

    @Override
    public boolean isWebHomeChromeActive() {
        return mManager != null && mManager.isVisible(0);
    }

    @Override
    public void onWebHomeChromeChanged(String mode) {
        if (mManager == null) return;
        VodFragment fragment = (VodFragment) mManager.getFragment(0);
        if (fragment != null) fragment.applyWebHomeChrome(mode);
    }

    @Override
    public void onWebHomeViewportChanged(WebHomeViewport viewport) {
        if (mManager == null) return;
        VodFragment fragment = (VodFragment) mManager.getFragment(0);
        if (fragment != null) fragment.applyWebHomeViewport(viewport);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (mChrome != null) mChrome.onConfigurationChanged();
        App.post(this::checkWindowShape, 100);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (mChrome != null) mChrome.onWindowFocusChanged(hasFocus);
    }

    private void checkWindowShape() {
        checkWindowShape(MobileWindow.getWidth(this), MobileWindow.getHeight(this));
    }

    private void checkWindowShape(int width, int height) {
        if (width <= 0 || height <= 0) return;
        boolean wide = width > height;
        if (wideWindow != wide) {
            wideWindow = wide;
            RefreshEvent.home();
        }
    }

    @Override
    protected void onBackInvoked() {
        if (mChrome != null && mChrome.consumeBack()) {
            return;
        } else if (mBinding.navigation.getChildCount() == 0) {
            setNavigation();
        } else if (returnVodFromEnhance && mManager.isVisible(3)) {
            returnVodFromEnhance = false;
            change(0);
        } else if (mManager.isVisible(2) || mManager.isVisible(3) || mManager.isVisible(4) || mManager.isVisible(5)) {
            change(1);
        } else if (mManager.isVisible(1)) {
            change(0);
        } else if (mManager.canBack(0)) {
            // 返回键最终会关掉 app，弹确认避免误操作（与 TV 端一致）
            ExitConfirmDialog.create(this::confirmExitHome).show(this);
        }
    }

    private void confirmExitHome() {
        if (PlaybackService.isRunning()) stopService(new Intent(this, PlaybackService.class));
        super.onBackInvoked();
    }

    @Override
    protected void onDestroy() {
        if (mChrome != null) mChrome.destroy();
        LiveConfig.get().clear();
        VodConfig.get().clear();
        AppDatabase.backup();
        OkHttp.get().clear();
        Source.get().exit();
        Server.get().stop();
        super.onDestroy();
    }
}
