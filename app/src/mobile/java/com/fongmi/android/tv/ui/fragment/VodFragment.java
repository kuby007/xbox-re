package com.fongmi.android.tv.ui.fragment;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SubMenu;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentStatePagerAdapter;
import androidx.core.content.ContextCompat;
import androidx.core.view.MenuItemCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.viewbinding.ViewBinding;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager.widget.PagerAdapter;
import androidx.appcompat.widget.ActionMenuView;
import androidx.viewpager.widget.ViewPager;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.google.android.material.color.MaterialColors;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Device;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.databinding.FragmentVodBinding;
import com.fongmi.android.tv.event.CastEvent;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.event.StateEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.impl.ConfigListener;
import com.fongmi.android.tv.impl.FilterListener;
import com.fongmi.android.tv.impl.SiteListener;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.lab.LabActivity;
import com.fongmi.android.tv.setting.HomeButtonSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.setting.SiteFeature;
import com.fongmi.android.tv.setting.SiteTypeOrderStore;
import com.fongmi.android.tv.ui.activity.HkPageActivity;
import com.fongmi.android.tv.ui.activity.HomeActivity;
import com.fongmi.android.tv.ui.activity.HistoryActivity;
import com.fongmi.android.tv.cache.CacheConfig;
import com.fongmi.android.tv.ui.activity.CacheActivity;
import com.fongmi.android.tv.ui.activity.KeepActivity;
import com.fongmi.android.tv.ui.activity.SearchActivity;
import com.fongmi.android.tv.ui.adapter.TypeAdapter;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.dialog.ApkPushDialog;
import com.fongmi.android.tv.ui.dialog.ApkPushMethodDialog;
import com.fongmi.android.tv.ui.dialog.ApkPushUrlDialog;
import com.fongmi.android.tv.ui.dialog.FilterDialog;
import com.fongmi.android.tv.ui.dialog.HistoryDialog;
import com.fongmi.android.tv.ui.dialog.LinkDialog;
import com.fongmi.android.tv.ui.dialog.OneKeySyncDialog;
import com.fongmi.android.tv.ui.dialog.PushPlayDialog;
import com.fongmi.android.tv.ui.dialog.PushPlayUrlDialog;
import com.fongmi.android.tv.ui.dialog.ReceiveDialog;
import com.fongmi.android.tv.ui.dialog.UnifiedManageDialog;
import com.fongmi.android.tv.ui.dialog.SiteFeatureDialog;
import com.fongmi.android.tv.ui.dialog.SiteDialog;
import com.fongmi.android.tv.ui.dialog.TypeDialog;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.NameCleaner;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.web.HomeWebController;
import com.fongmi.android.tv.web.WebHomeChrome;
import com.fongmi.android.tv.web.WebHomeChromeStartup;
import com.fongmi.android.tv.web.WebHomeViewport;
import com.google.gson.JsonObject;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class VodFragment extends BaseFragment implements ConfigListener, SiteListener, FilterListener, TypeAdapter.OnClickListener, HomeWebController.Listener {

    private final ActivityResultLauncher<String[]> apkLauncher = registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onApkSelected);

    private FragmentVodBinding mBinding;
    private SiteViewModel mViewModel;
    private HomeWebController mWeb;
    private TypeAdapter mAdapter;
    private Result mResult;
    private ItemTouchHelper typeTouchHelper;
    private boolean typeMoved;
    private String mChromeMode = WebHomeChrome.NORMAL;
    private int mHomeWebTopMargin;
    private Device pendingApkDevice;

    public static VodFragment newInstance() {
        return new VodFragment();
    }

    private FolderFragment getFragment() {
        return (FolderFragment) mBinding.pager.getAdapter().instantiateItem(mBinding.pager, mBinding.pager.getCurrentItem());
    }

    private Site getHome() {
        return VodConfig.get().getHome();
    }

    private Config getConfig() {
        return VodConfig.get().getConfig();
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentVodBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        EventBus.getDefault().register(this);
        applyHomeChrome();
        mBinding.title.setSelected(true);
        mHomeWebTopMargin = ((ViewGroup.MarginLayoutParams) mBinding.homeWeb.getLayoutParams()).topMargin;
        setRecyclerView();
        setWebView();
        setViewModel();
        showProgress();
        setTitle();
        setLogo();
        updateToolbarMenu();
        // 导入待开标记消费（自星辰 VodFragment 摘段适配，漏改2 补）：initView 时点
        // 本页尚未为当前 home 发起加载，命中标记即由 openPendingImportIfAny 补开。
        openPendingImportIfAny(false);
    }

    /**
     * 消费导入待开标记：导入方（ImportActivity）在 setHome 落实后登记了目标 key；
     * 标记指向当前 home 时清标记，首页尚未在为它加载就补开一发（本仓开首页入口
     * 为 loadHome，与星辰 refreshHome 同位）。标记不指向当前 home（用户已切去
     * 别的源）时不消费、留待它再次成为 home。
     */
    private void openPendingImportIfAny(boolean homeAlreadyLoading) {
        try {
            String key = VodConfig.get().pendingImportedHome();
            if (key == null || !key.equals(getHome().getKey())) return;
            VodConfig.get().clearImportedHome();
            if (!homeAlreadyLoading) loadHome();
        } catch (Throwable ignored) {
            // 导入待开没消费成不许静默：明示用户手动切到该源（标记若还在，
            // 下次回前台／切回首页还会再消费一次）。
            Notify.show("导入的源自动打开失败，请手动切换到该源");
        }
    }

    @Override
    protected void initEvent() {
        mBinding.top.setOnClickListener(this::onTop);
        mBinding.logo.setOnClickListener(this::onLogo);
        mBinding.link.setOnClickListener(this::onLink);
        mBinding.title.setOnClickListener(this::onSite);
        mBinding.title.setOnLongClickListener(this::reloadConfig);
        mBinding.title.setTextColor(MaterialColors.getColor(requireContext(), R.attr.webhtvOnWallpaper, Color.WHITE));
        mBinding.typeMore.setOnTouchListener(this::onTypeMoreTouch);
        mBinding.typeMore.setOnClickListener(this::onTypeMore);
        mBinding.filter.setOnClickListener(this::onFilter);
        mBinding.filter.setOnLongClickListener(this::onLink);
        mBinding.toolbar.setOnMenuItemClickListener(this::onMenuItemClick);
        mBinding.toolbar.post(this::setSearchLongClick);
        mBinding.toolbar.post(this::compactToolbar);
        mBinding.appBar.addOnOffsetChangedListener((appBarLayout, verticalOffset) -> {
            int range = appBarLayout.getTotalScrollRange();
            if (range <= 0) return;
            float factor = Math.abs(verticalOffset * 1f / range);
            int padding = (int) (ResUtil.dp2px(12) * factor);
            if (mBinding.type.getPaddingTop() == padding) return;
            mBinding.type.setPadding(mBinding.type.getPaddingStart(), padding, mBinding.type.getPaddingEnd(), mBinding.type.getPaddingBottom());
        });
        mBinding.pager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageSelected(int position) {
                mBinding.type.smoothScrollToPosition(position);
                mAdapter.setSelected(position);
                setFabVisible(position);
            }
        });
    }

    private void setRecyclerView() {
        mBinding.type.setHasFixedSize(true);
        mBinding.type.setItemAnimator(null);
        mBinding.type.setAdapter(mAdapter = new TypeAdapter(this));
        mBinding.type.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                positionTypeMark();
            }
        });
        mBinding.pager.setAdapter(new PageAdapter(getChildFragmentManager()));
        attachTypeTouchHelper();
    }

    /** 首页分类标签长按拖动调序（镜像 SiteDialog 站点拖动的 startDrag 口径）；第 0 个「首页」固定不参与。 */
    private void attachTypeTouchHelper() {
        typeTouchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0) {
            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder source, @NonNull RecyclerView.ViewHolder target) {
                if (target.getBindingAdapterPosition() == 0) return false;
                boolean moved = mAdapter.drag(source.getBindingAdapterPosition(), target.getBindingAdapterPosition());
                if (moved) typeMoved = true;
                return moved;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                if (!typeMoved) return;
                typeMoved = false;
                onTypeOrderChanged();
            }
        });
        typeTouchHelper.attachToRecyclerView(mBinding.type);
    }

    /** 拖动结束：持久化新次序，并按 homeContent() 同款路径重建 pager（页面与标签按 typeId 重新对位），恢复原选中分类。 */
    private void onTypeOrderChanged() {
        if (mResult == null || mAdapter.getItemCount() == 0) return;
        SiteTypeOrderStore.save(getHome().getKey(), mAdapter.getItems());
        int current = mBinding.pager.getCurrentItem();
        String selectedId = current >= 0 && current < mAdapter.getItemCount() ? mAdapter.get(current).getTypeId() : "";
        clearPagerTypes();
        mBinding.pager.setAdapter(new PageAdapter(getChildFragmentManager()));
        setAdapter(mResult);
        for (int i = 0; i < mAdapter.getItemCount(); i++) {
            if (!selectedId.isEmpty() && selectedId.equals(mAdapter.get(i).getTypeId())) {
                if (i != 0) {
                    mAdapter.setSelected(i);
                    mBinding.pager.setCurrentItem(i, false);
                    setFabVisible(i);
                }
                break;
            }
        }
    }

    private void setWebView() {
        mWeb = new HomeWebController(requireActivity(), mBinding.homeWeb, this);
        syncWebHomeChrome();
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.getResult().observe(getViewLifecycleOwner(), this::setAdapter);
    }

    private void setAdapter(Result result) {
        if (mWeb != null && mWeb.isVisible()) return;
        result.setTypes(SiteTypeOrderStore.sort(getHome().getKey(), result.getTypes()));
        mAdapter.addAll(mResult = result);
        notifyPagerAdapter();
        setFabVisible(0);
        mBinding.typeMore.setVisibility(View.GONE);
        mBinding.type.post(this::updateTypeMoreVisible);
        mBinding.type.post(this::positionTypeMark);
        updateToolbarMenu();
        hideProgress();
        showContent();
    }

    private void updateTypeMoreVisible() {
        if (mBinding.type.getWidth() == 0 || mBinding.typeBar.getWidth() == 0) {
            mBinding.type.post(this::updateTypeMoreVisible);
            return;
        }
        int typeWidth = mBinding.typeBar.getWidth() - mBinding.typeBar.getPaddingStart() - mBinding.typeBar.getPaddingEnd();
        boolean visible = mAdapter.getItemCount() > 0 && mBinding.type.computeHorizontalScrollRange() > typeWidth;
        mBinding.typeMore.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void setFabVisible(int position) {
        if (isNativeChromeHidden()) {
            mBinding.top.setVisibility(View.GONE);
            mBinding.link.setVisibility(View.GONE);
            mBinding.filter.setVisibility(View.GONE);
            return;
        }
        if (mAdapter.getItemCount() == 0) {
            mBinding.top.setVisibility(View.INVISIBLE);
            mBinding.link.setVisibility(View.VISIBLE);
            mBinding.filter.setVisibility(View.GONE);
        } else if (!mAdapter.get(position).getFilters().isEmpty()) {
            mBinding.top.setVisibility(View.INVISIBLE);
            mBinding.link.setVisibility(View.GONE);
            mBinding.filter.show();
        } else if (position == 0 || mAdapter.get(position).getFilters().isEmpty()) {
            mBinding.top.setVisibility(View.INVISIBLE);
            mBinding.filter.setVisibility(View.GONE);
            mBinding.link.show();
        }
    }

    private void setTitle() {
        List<String> items = Arrays.asList(getHome().getName(), getConfig().getName(), getString(R.string.app_name));
        Optional<String> optional = items.stream().filter(s -> !TextUtils.isEmpty(s)).findFirst();
        optional.ifPresent(s -> mBinding.title.setText(NameCleaner.clean(s)));
    }

    private void onTop(View view) {
        getFragment().scrollToTop();
        mBinding.top.setVisibility(View.INVISIBLE);
        if (mBinding.filter.getVisibility() == View.INVISIBLE) mBinding.filter.show();
        else if (mBinding.link.getVisibility() == View.INVISIBLE) mBinding.link.show();
    }

    private boolean onLink(View view) {
        LinkDialog.show(this);
        return true;
    }

    private void onTypeMore(View view) {
        if (mAdapter.getItemCount() > 0) TypeDialog.create().items(mAdapter.getItems()).show(this);
    }

    private boolean onTypeMoreTouch(View view, MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            view.animate().cancel();
            view.animate().scaleX(1.06f).scaleY(1.06f).setDuration(80).start();
        } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
            view.animate().cancel();
            view.animate().scaleX(1.0f).scaleY(1.0f).setDuration(120).start();
        }
        return false;
    }

    private void onLogo(View view) {
        // 两个点播订阅统一（用户定版）：首页 logo 打开的与设置页历史图标打开的是同一个完整弹窗，
        // 不再用 readOnly 阉割版——标题行眼睛/列钮、眼睛总控的管理/删除，两边完全一致。
        HistoryDialog.create().vod().show(this);
    }

    private void onSite(View view) {
        // 两个站点切换弹窗统一（用户定版，修正 P-27）：首页与设置页同为 search+change，
        // 列表里搜索开关与换源开关两个都保留，不许丢。
        SiteDialog.create().search().change().show(this);
    }

    private boolean reloadConfig(View view) {
        VodConfig.get().clear().config(getConfig()).load(new Callback() {
            @Override
            public void start() {
                showProgress();
                hideContent();
            }

            @Override
            public void success() {
                hideProgress();
                showContent();
            }

            @Override
            public void error(String msg) {
                Notify.dismiss();
                Notify.show(msg);
                hideProgress();
                showContent();
            }
        });
        return true;
    }

    private void onFilter(View view) {
        if (mAdapter.getItemCount() > 0) FilterDialog.create().filter(mAdapter.get(mBinding.pager.getCurrentItem()).getFilters()).show(this);
    }

    private boolean onMenuItemClick(MenuItem item) {
        if (item.getItemId() == R.id.refresh) {
            if (mWeb != null && mWeb.isVisible()) mWeb.reload();
            else homeContent();
        } else if (item.getItemId() == R.id.keep) KeepActivity.start(requireActivity());
        else if (item.getItemId() == R.id.cache) CacheActivity.start(requireActivity());
        else if (item.getItemId() == R.id.search) SearchActivity.start(requireActivity());
        else if (item.getItemId() == R.id.history) HistoryActivity.start(requireActivity());
        else if (item.getItemId() == R.id.sync) OneKeySyncDialog.create().show(requireActivity());
        else if (item.getItemId() == R.id.push_apk) ApkPushDialog.create().listener(this::onApkDeviceSelected).show(requireActivity());
        else if (item.getItemId() == R.id.push_play) PushPlayDialog.create().listener(this::onPushPlayDeviceSelected).show(requireActivity());
        else if (item.getItemId() == R.id.enhance && homeActivity() != null) homeActivity().openEnhanceFromVod();
        else if (item.getItemId() == R.id.menu_import_script) UnifiedManageDialog.show(requireActivity(), UnifiedManageDialog.CARD_SCRIPT, null);
        else if (item.getItemId() == R.id.menu_interface) UnifiedManageDialog.show(requireActivity(), UnifiedManageDialog.CARD_INTERFACE, this::homeContent);
        else if (item.getItemId() == R.id.menu_grid) onGridCycle();
        else if (item.getItemId() == R.id.proxy) onProxyToggle();
        else if (item.getItemId() == R.id.menu_ext) SiteFeatureDialog.ext(requireActivity(), VodConfig.get().getHome(), this::homeContent);
        else if (item.getItemId() == R.id.hiker) HkPageActivity.start(requireActivity());
        else if (item.getItemId() == R.id.lab) LabActivity.start(requireActivity());
        else if (item.getItemId() == R.id.web_home_fullscreen) onWebHomeFullscreen();
        else return false;
        return true;
    }

    private void onApkSelected(Uri uri) {
        Device device = pendingApkDevice;
        pendingApkDevice = null;
        if (uri != null && device != null) ApkPushDialog.create(device, uri).show(requireActivity());
    }

    private void onApkDeviceSelected(Device device) {
        App.post(() -> {
            if (!isAdded()) return;
            ApkPushMethodDialog.create(device).listener(new ApkPushMethodDialog.Listener() {
                @Override
                public void onLocal(Device device) {
                    selectLocalApk(device);
                }

                @Override
                public void onLink(Device device) {
                    ApkPushUrlDialog.create(device).show(requireActivity());
                }
            }).show(requireActivity());
        });
    }

    private void selectLocalApk(Device device) {
        pendingApkDevice = device;
        App.post(() -> {
            if (isAdded()) apkLauncher.launch(new String[]{"application/vnd.android.package-archive", "application/octet-stream"});
        });
    }

    private void onPushPlayDeviceSelected(Device device) {
        App.post(() -> {
            if (isAdded()) PushPlayUrlDialog.create(device).show(requireActivity());
        });
    }

    private void onWebHomeFullscreen() {
        if (!Setting.isWebHomeFullscreen()) return;
        if (mWeb == null || !mWeb.isVisible()) return;
        JsonObject payload = new JsonObject();
        payload.addProperty("mode", WebHomeChrome.EDGE);
        setChrome(payload);
    }

    /**
     * 工具栏按「首页按钮定制」配置全量重建：搜索固定首位（不可定制），其后是顶部
     * 显示区的可见按钮（恒 always，至多 5 个含搜索 —— 显示区放得下，ActionMenuView
     * 不再生成系统溢出 ⋮，首页只剩 more_actions 这一个自定义 ⋮）；web_home_fullscreen
     * 沿用宿主既有行为补回；顶部隐藏区装进 more_actions 子菜单，为空则不生成 ⋮。
     * 缓存总开关关时缓存按钮在所有区域强制隐藏（渲染层门，不改定制配置本身）。
     */
    private void updateToolbarMenu() {
        Menu menu = mBinding.toolbar.getMenu();
        menu.clear();
        ColorStateList onWallpaper = ColorStateList.valueOf(MaterialColors.getColor(requireContext(), R.attr.webhtvOnWallpaper, Color.WHITE));
        mBinding.typeMore.setImageTintList(onWallpaper);
        int order = 0;
        MenuItemCompat.setIconTintList(addTopItem(menu, R.id.search, order++, R.drawable.ic_action_search_s, R.string.menu_search), onWallpaper);
        for (String id : HomeButtonSetting.getVisibleList(HomeButtonSetting.AREA_TOP_SHOW)) {
            if (HomeButtonSetting.CACHE.equals(id) && !CacheConfig.get().isEnabled()) continue;
            MenuItemCompat.setIconTintList(addTopItem(menu, topMenuId(id), order++, topIcon(id), topTitle(id)), onWallpaper);
        }
        MenuItem fullscreen = menu.add(0, R.id.web_home_fullscreen, order++, R.string.play_fullscreen);
        fullscreen.setIcon(R.drawable.ic_control_fullscreen_s);
        fullscreen.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        fullscreen.setVisible(Setting.isWebHomeFullscreen() && mWeb != null && mWeb.isVisible());
        MenuItemCompat.setIconTintList(fullscreen, onWallpaper);
        List<String> hidden = new ArrayList<>();
        for (String id : HomeButtonSetting.getVisibleList(HomeButtonSetting.AREA_TOP_HIDE)) {
            if (HomeButtonSetting.CACHE.equals(id) && !CacheConfig.get().isEnabled()) continue;
            hidden.add(id);
        }
        if (!hidden.isEmpty()) {
            SubMenu sub = menu.addSubMenu(0, R.id.more_actions, order++, R.string.control_other);
            // ⋮ 弹窗跟随全局主题（theme_global 的 ZakaPopupMenu/Text 口径）：子菜单图标 tint
            // 取当前主题的弹窗文字色。ic_proxy 无自带 tint、ic_cache_control 自带白 tint
            // （详情页控制栏要用），不显式设 tint 则图标与弹窗底色对比不足。
            ColorStateList popupTint = ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(requireContext(), com.fongmi.android.tv.ui.theme.ThemeEngine.popupTextColorRes()));
            int subOrder = 0;
            for (String id : hidden) MenuItemCompat.setIconTintList(sub.add(0, topMenuId(id), subOrder++, topTitle(id)).setIcon(subIcon(id)), popupTint);
            MenuItem more = sub.getItem();
            more.setIcon(R.drawable.ic_action_more_vert_s);
            more.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            MenuItemCompat.setIconTintList(more, onWallpaper);
        }
        MenuItem proxy = menu.findItem(R.id.proxy);
        if (proxy != null) {
            Drawable icon = proxy.getIcon();
            if (icon != null) {
                icon = icon.mutate();
                icon.setAlpha(SiteFeature.isOn(VodConfig.get().getHome()) ? 255 : 110);
                proxy.setIcon(icon);
            }
        }
        compactToolbar();
        mBinding.toolbar.post(this::compactToolbar);
        mBinding.toolbar.post(this::setSearchLongClick);
    }

    private MenuItem addTopItem(Menu menu, int id, int order, int icon, int title) {
        MenuItem item = menu.add(0, id, order, title);
        item.setIcon(icon);
        item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return item;
    }

    private static int topMenuId(String id) {
        switch (id) {
            case HomeButtonSetting.HISTORY:
                return R.id.history;
            case HomeButtonSetting.KEEP:
                return R.id.keep;
            case HomeButtonSetting.REFRESH:
                return R.id.refresh;
            case HomeButtonSetting.PROXY:
                return R.id.proxy;
            case HomeButtonSetting.EXT:
                return R.id.menu_ext;
            case HomeButtonSetting.CACHE:
                return R.id.cache;
            case HomeButtonSetting.SYNC:
                return R.id.sync;
            case HomeButtonSetting.PUSH_APK:
                return R.id.push_apk;
            case HomeButtonSetting.PUSH_PLAY:
                return R.id.push_play;
            case HomeButtonSetting.ENHANCE:
                return R.id.enhance;
            case HomeButtonSetting.SCRIPT:
                return R.id.menu_import_script;
            case HomeButtonSetting.IFACE:
                return R.id.menu_interface;
            case HomeButtonSetting.GRID:
                return R.id.menu_grid;
            case HomeButtonSetting.HIKER:
                return R.id.hiker;
            case HomeButtonSetting.LAB:
                return R.id.lab;
            default:
                return 0;
        }
    }

    /** 顶部显示区用 20dp 的 *_s 图标（与 §27 口径一致，只改尺寸不改图形）。 */
    private static int topIcon(String id) {
        switch (id) {
            case HomeButtonSetting.HISTORY:
                return R.drawable.ic_popup_history_s;
            case HomeButtonSetting.KEEP:
                return R.drawable.ic_popup_keep_s;
            case HomeButtonSetting.REFRESH:
                return R.drawable.ic_popup_refresh_s;
            case HomeButtonSetting.PROXY:
                return R.drawable.ic_proxy_s;
            case HomeButtonSetting.EXT:
                return R.drawable.ic_ext_code_s;
            case HomeButtonSetting.CACHE:
                return R.drawable.ic_cache_toolbar_s;
            case HomeButtonSetting.SYNC:
                return R.drawable.ic_popup_sync_s;
            case HomeButtonSetting.PUSH_APK:
                return R.drawable.ic_popup_apk_s;
            case HomeButtonSetting.PUSH_PLAY:
                return R.drawable.ic_popup_push_s;
            case HomeButtonSetting.ENHANCE:
                return R.drawable.ic_popup_enhance_s;
            case HomeButtonSetting.SCRIPT:
                return R.drawable.ic_popup_script_s;
            case HomeButtonSetting.IFACE:
                return R.drawable.ic_popup_iface_s;
            case HomeButtonSetting.GRID:
                return R.drawable.ic_popup_grid_s;
            case HomeButtonSetting.HIKER:
                return R.drawable.ic_popup_hiker_s;
            case HomeButtonSetting.LAB:
                return R.drawable.ic_popup_lab_s;
            default:
                return 0;
        }
    }

    /** ⋮ 子菜单用 24dp 图标。 */
    private static int subIcon(String id) {
        switch (id) {
            case HomeButtonSetting.HISTORY:
                return R.drawable.ic_popup_history;
            case HomeButtonSetting.KEEP:
                return R.drawable.ic_popup_keep;
            case HomeButtonSetting.REFRESH:
                return R.drawable.ic_popup_refresh;
            case HomeButtonSetting.PROXY:
                return R.drawable.ic_proxy;
            case HomeButtonSetting.EXT:
                return R.drawable.ic_ext_code;
            case HomeButtonSetting.CACHE:
                return R.drawable.ic_cache_control;
            case HomeButtonSetting.SYNC:
                return R.drawable.ic_popup_sync;
            case HomeButtonSetting.PUSH_APK:
                return R.drawable.ic_popup_apk;
            case HomeButtonSetting.PUSH_PLAY:
                return R.drawable.ic_popup_push;
            case HomeButtonSetting.ENHANCE:
                return R.drawable.ic_popup_enhance;
            case HomeButtonSetting.SCRIPT:
                return R.drawable.ic_popup_script;
            case HomeButtonSetting.IFACE:
                return R.drawable.ic_popup_iface;
            case HomeButtonSetting.GRID:
                return R.drawable.ic_popup_grid;
            case HomeButtonSetting.HIKER:
                return R.drawable.ic_popup_hiker;
            case HomeButtonSetting.LAB:
                return R.drawable.ic_popup_lab;
            default:
                return 0;
        }
    }

    private static int topTitle(String id) {
        switch (id) {
            case HomeButtonSetting.HISTORY:
                return R.string.app_history;
            case HomeButtonSetting.KEEP:
                return R.string.app_keep;
            case HomeButtonSetting.REFRESH:
                return R.string.live_refresh;
            case HomeButtonSetting.PROXY:
                return R.string.menu_proxy;
            case HomeButtonSetting.EXT:
                return R.string.menu_ext;
            case HomeButtonSetting.CACHE:
                return R.string.app_cache;
            case HomeButtonSetting.SYNC:
                return R.string.setting_one_key_sync;
            case HomeButtonSetting.PUSH_APK:
                return R.string.menu_push_apk;
            case HomeButtonSetting.PUSH_PLAY:
                return R.string.menu_push_play;
            case HomeButtonSetting.ENHANCE:
                return R.string.setting_enhance;
            case HomeButtonSetting.SCRIPT:
                return R.string.script_import;
            case HomeButtonSetting.IFACE:
                return R.string.iface_manage;
            case HomeButtonSetting.GRID:
                return R.string.grid_switch;
            case HomeButtonSetting.HIKER:
                return R.string.nav_hiker;
            case HomeButtonSetting.LAB:
                return R.string.lab_title;
            default:
                return 0;
        }
    }

    /**
     * 首页顶部一行按钮：真正收紧搜索往右的按钮间距。
     * AndroidX ActionMenuItemView.onMeasure 在 AT_MOST 下会按自身 style 的
     * android:minWidth（48dp）强制撑宽；原先调 View.setMinimumWidth(28dp) 改的是
     * View 基类字段，对该类私有 mMinWidth 无效，所以按钮仍 48dp 一格、整行分散。
     * 这里给每个按钮的 LayoutParams.width 写死 30dp，让 measureSpec 变成 EXACTLY，
     * 绕过 minWidth 强制撑宽；同时把 ActionMenuView 自身宽度保持 WRAP_CONTENT，
     * 避免进入 EXACTLY 格式的 56dp cell 均分（那会把按钮再次铺满整行）。
     * 按钮 48dp → 30dp，图标间空隙约 30dp → 8dp；整组按 Android 标准靠右聚拢。
     * 不动 toolbar 高度，homeWeb 的 marginTop 仍对齐 ?attr/actionBarSize。
     */
    private void compactToolbar() {
        int button = ResUtil.dp2px(30);
        int padding = ResUtil.dp2px(2);
        for (int i = 0; i < mBinding.toolbar.getChildCount(); i++) {
            View child = mBinding.toolbar.getChildAt(i);
            if (!(child instanceof ActionMenuView)) continue;
            ViewGroup menu = (ViewGroup) child;
            ViewGroup.LayoutParams menuParams = menu.getLayoutParams();
            if (menuParams != null && menuParams.width != ViewGroup.LayoutParams.WRAP_CONTENT) {
                menuParams.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                menu.setLayoutParams(menuParams);
            }
            // 顶部右胶囊（P-70R6 定型、P-72 半透明、P-75 受图层开关门禁）：与左胶囊成对——主题色半透明全圆角、1dp 主题描边、48dp 高、6dp 阴影；
            // 按钮组自身即胶囊，右缘距屏边 12dp（contentInsetEnd），中间断开。
            if (PlayerSetting.isHomeChrome() && menu.getBackground() == null) {
                menu.setBackground(androidx.core.content.ContextCompat.getDrawable(menu.getContext(), R.drawable.shape_home_capsule));
                int capPad = ResUtil.dp2px(6);
                menu.setPadding(capPad, 0, capPad, 0);
                menu.setElevation(ResUtil.dp2px(6));
                if (menuParams instanceof androidx.appcompat.widget.Toolbar.LayoutParams toolbarParams) {
                    toolbarParams.height = ResUtil.dp2px(48);
                    toolbarParams.gravity = android.view.Gravity.CENTER_VERTICAL;
                    menu.setLayoutParams(toolbarParams);
                }
            }
            for (int j = 0; j < menu.getChildCount(); j++) {
                View action = menu.getChildAt(j);
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) action.getLayoutParams();
                if (lp == null) continue;
                if (lp.width != button || lp.leftMargin != 0 || lp.rightMargin != 0) {
                    lp.width = button;
                    lp.leftMargin = 0;
                    lp.rightMargin = 0;
                    action.setLayoutParams(lp);
                }
                action.setMinimumWidth(0);
                action.setPadding(padding, 0, padding, 0);
            }
        }
    }

    /** 首页代理按钮：循环开关，明暗按当前站点配置翻转并写回，立即生效。 */
    /** 宫格切换按钮：点按循环切换宫格模式（1→2→3→4→5→1），即时刷新首页宫格并提示当前模式（P-49）。 */
    private void onGridCycle() {
        int next = com.fongmi.android.tv.setting.PlayerSetting.getGridMode() % 5 + 1;
        com.fongmi.android.tv.setting.PlayerSetting.putGridMode(next);
        com.fongmi.android.tv.event.RefreshEvent.size();
        String[] modes = com.fongmi.android.tv.utils.ResUtil.getStringArray(R.array.select_grid_mode);
        Notify.show(getString(R.string.setting_grid_mode) + "：" + modes[next - 1]);
    }

    private void onProxyToggle() {
        SiteFeature.toggle(VodConfig.get().getHome());
        updateToolbarMenu();
    }

    private void setSearchLongClick() {
        View search = mBinding.toolbar.findViewById(R.id.search);
        if (search == null) return;
        search.setOnLongClickListener(view -> {
            SearchActivity.start(requireActivity(), "", getHome().getKey());
            return true;
        });
    }

    private void showProgress() {
        mBinding.progress.getRoot().setVisibility(View.VISIBLE);
    }

    private void hideProgress() {
        mBinding.progress.getRoot().setVisibility(View.GONE);
    }

    private void hideContent() {
        mBinding.type.setVisibility(View.INVISIBLE);
        mBinding.typeMore.setVisibility(View.INVISIBLE);
        mBinding.pager.setVisibility(View.INVISIBLE);
    }

    private void showContent() {
        mBinding.type.setVisibility(View.VISIBLE);
        updateTypeMoreVisible();
        mBinding.pager.setVisibility(View.VISIBLE);
    }

    private void homeContent() {
        requestNormalChrome();
        if (mWeb != null) mWeb.closePage();
        showProgress();
        mBinding.homeWeb.setVisibility(View.GONE);
        updateToolbarMenu();
        clearPagerTypes();
        mBinding.pager.setAdapter(new PageAdapter(getChildFragmentManager()));
        setFabVisible(0);
        mViewModel.homeContent();
    }

    private void loadHome() {
        Site home = getHome();
        WebHomeChromeStartup.remember(getConfig(), home);
        setTitle();
        if (mWeb != null && mWeb.load(home)) {
            clearPagerTypes();
            hideProgress();
            hideNativeContent();
        } else {
            showNativeContent();
            homeContent();
        }
    }

    private void clearPagerTypes() {
        mAdapter.clear();
        mBinding.typeMore.setVisibility(View.GONE);
        notifyPagerAdapter();
    }

    private void notifyPagerAdapter() {
        PagerAdapter adapter = mBinding.pager.getAdapter();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    public Result getResult() {
        return mResult == null ? new Result() : mResult;
    }

    private void setLogo() {
        ImgUtil.logo(mBinding.logo);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onConfigEvent(ConfigEvent event) {
        if (event.type() == ConfigEvent.Type.VOD) setLogo();
        if (event.type() == ConfigEvent.Type.COMMON) updateToolbarMenu();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        switch (event.getType()) {
            case HOME:
                if (mWeb != null && mWeb.isVisible()) {
                    Site home = getHome();
                    WebHomeChromeStartup.remember(getConfig(), home);
                    requestNormalChrome();
                    setTitle();
                    if (!mWeb.load(home, true)) {
                        showNativeContent();
                        homeContent();
                    }
                } else {
                    loadHome();
                }
                break;
            case SIZE:
                if (mWeb != null && mWeb.isVisible()) return;
                homeContent();
                break;
            case CATEGORY:
                if (mWeb != null && mWeb.isVisible()) return;
                getFragment().onRefresh();
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onStateEvent(StateEvent event) {
        switch (event.type()) {
            case EMPTY:
                hideProgress();
                break;
            case PROGRESS:
                showProgress();
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onCastEvent(CastEvent event) {
        ReceiveDialog.create().event(event).show(this);
    }

    @Override
    public void setConfig(Config config) {
        VodConfig.load(config, new Callback() {
            @Override
            public void start() {
                showProgress();
                hideContent();
                setTitle();
                setLogo();
            }

            @Override
            public void error(String msg) {
                Notify.dismiss();
                Notify.show(msg);
                showContent();
            }
        });
    }

    @Override
    public void setSite(Site item) {
        VodConfig.get().setHome(item);
    }

    @Override
    public void onItemClick(int position, Class item) {
        mBinding.pager.setCurrentItem(position);
        mAdapter.setSelected(position);
        mBinding.type.post(this::positionTypeMark);
    }

    // 胶囊线条图层关闭时（P-75）：撤左胶囊的底/描边/阴影/内距并隐藏两条发丝线，工具栏回到原版形态；右胶囊由 compactToolbar 的开关门禁负责不套装。短杠（P-74）是分类行的固定件，不属图层、照常显示。
    private void applyHomeChrome() {
        if (PlayerSetting.isHomeChrome()) return;
        mBinding.lineTop.setVisibility(View.GONE);
        mBinding.lineBottom.setVisibility(View.GONE);
        mBinding.logoCapsule.setBackground(null);
        mBinding.logoCapsule.setElevation(0);
        mBinding.logoCapsule.setPadding(0, 0, 0, 0);
        if (mBinding.logoCapsule.getLayoutParams() instanceof ViewGroup.MarginLayoutParams capsuleParams) {
            capsuleParams.setMarginStart(0);
            mBinding.logoCapsule.setLayoutParams(capsuleParams);
        }
    }

    // 选中短杠为分类行下方的单根固定条（P-74）：位置随选中按钮对齐，按钮本体与行高不受影响；条本身不接收点击。
    private void positionTypeMark() {
        if (mAdapter == null || mBinding == null) return;
        int position = mAdapter.getSelectedPosition();
        RecyclerView.LayoutManager manager = mBinding.type.getLayoutManager();
        View child = position < 0 || manager == null ? null : manager.findViewByPosition(position);
        if (child == null) {
            mBinding.typeMark.setVisibility(View.INVISIBLE);
            return;
        }
        int barWidth = mBinding.typeMark.getLayoutParams().width;
        mBinding.typeMark.setTranslationX(child.getLeft() + (child.getWidth() - barWidth) / 2f);
        mBinding.typeMark.setVisibility(View.VISIBLE);
    }

    @Override
    public boolean onItemLongClick(TypeAdapter.ViewHolder holder) {
        int position = holder.getBindingAdapterPosition();
        if (typeTouchHelper == null || position == RecyclerView.NO_POSITION || position == 0) return false;
        typeTouchHelper.startDrag(holder);
        return true;
    }

    @Override
    public void setFilter(String key, Value value) {
        getFragment().setFilter(key, value);
    }

    @Override
    public boolean canBack() {
        if (mWeb != null && mWeb.handleBack()) return false;
        if (isNativeChromeHidden()) {
            requestNormalChrome();
            return false;
        }
        if (mBinding.pager.getAdapter() == null || mBinding.pager.getAdapter().getCount() == 0) return true;
        if (!getFragment().canBack()) return true;
        getFragment().goBack();
        return false;
    }

    @Override
    public void onDestroyView() {
        requestNormalChrome();
        if (mWeb != null) mWeb.destroy();
        EventBus.getDefault().unregister(this);
        super.onDestroyView();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mWeb != null) mWeb.onResume();
        // 导入待开标记在回前台时先消费（凭据是确定性的，先于其余刷新兜底）。
        openPendingImportIfAny(false);
        SiteFeature.apply();
        updateToolbarMenu();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // hide/show 切回可见时既不重走 initView、onResume 也不重发——待开标记
        // 在这里也要消费，不然停在别的签上导入、切回首页仍不开。
        if (!hidden) openPendingImportIfAny(false);
    }

    @Override
    public void onPause() {
        if (mWeb != null) mWeb.onPause();
        super.onPause();
    }

    @Override
    public void onWebLoading() {
        showProgress();
    }

    @Override
    public void onWebReady() {
        hideProgress();
    }

    @Override
    public void onWebError() {
        requestNormalChrome();
        showNativeContent();
        homeContent();
    }

    @Override
    public void setToolbar(boolean visible) {
        if (!Setting.isWebHomeFullscreen()) {
            applyWebHomeChrome(WebHomeChrome.NORMAL);
            return;
        }
        HomeActivity activity = homeActivity();
        if (activity != null) activity.setWebHomeLegacyToolbar(visible);
        else applyWebHomeChrome(visible ? WebHomeChrome.NORMAL : WebHomeChrome.IMMERSIVE);
    }

    @Override
    public void applyDefaultChrome(Site site) {
        if (!Setting.isWebHomeFullscreen()) {
            applyWebHomeChrome(WebHomeChrome.NORMAL);
            return;
        }
        HomeActivity activity = homeActivity();
        if (activity != null) activity.applyWebHomeDefaultChrome(site);
    }

    @Override
    public void setChrome(JsonObject payload) {
        if (!Setting.isWebHomeFullscreen()) {
            applyWebHomeChrome(WebHomeChrome.NORMAL);
            return;
        }
        HomeActivity activity = homeActivity();
        if (activity != null) activity.setWebHomeChrome(payload);
    }

    @Override
    public void restoreChrome() {
        if (!Setting.isWebHomeFullscreen()) {
            applyWebHomeChrome(WebHomeChrome.NORMAL);
            return;
        }
        HomeActivity activity = homeActivity();
        if (activity != null) activity.restoreWebHomeChrome();
    }

    @Override
    public WebHomeViewport getViewport() {
        HomeActivity activity = homeActivity();
        return activity == null ? WebHomeViewport.EMPTY : activity.getWebHomeViewport();
    }

    @Override
    public void openVod() {
        HomeActivity activity = homeActivity();
        if (activity != null) activity.openVod();
    }

    @Override
    public void openSetting() {
        if (getActivity() instanceof HomeActivity) ((HomeActivity) getActivity()).change(1);
    }

    private void hideNativeContent() {
        mBinding.appBar.setExpanded(true, false);
        boolean hidden = isNativeChromeHidden();
        mBinding.appBar.setVisibility(hidden ? View.GONE : View.VISIBLE);
        setHomeWebTopMargin(hidden ? 0 : mHomeWebTopMargin);
        mBinding.type.setVisibility(View.GONE);
        mBinding.typeMore.setVisibility(View.GONE);
        mBinding.pager.setVisibility(View.GONE);
        mBinding.filter.setVisibility(View.GONE);
        mBinding.link.setVisibility(View.GONE);
        mBinding.top.setVisibility(View.GONE);
        updateToolbarMenu();
    }

    private void showNativeContent() {
        requestNormalChrome();
        mBinding.type.setVisibility(View.VISIBLE);
        updateTypeMoreVisible();
        mBinding.pager.setVisibility(View.VISIBLE);
        mBinding.homeWeb.setVisibility(View.GONE);
        updateToolbarMenu();
    }

    public void applyWebHomeChrome(String mode) {
        mChromeMode = WebHomeChrome.normalize(mode, WebHomeChrome.NORMAL);
        boolean hidden = isNativeChromeHidden();
        mBinding.appBar.setExpanded(true, false);
        mBinding.appBar.setVisibility(hidden ? View.GONE : View.VISIBLE);
        setHomeWebTopMargin(hidden ? 0 : mHomeWebTopMargin);
        updateToolbarMenu();
        if (hidden) {
            mBinding.type.setVisibility(View.GONE);
            mBinding.typeMore.setVisibility(View.GONE);
            mBinding.pager.setVisibility(View.GONE);
            mBinding.filter.setVisibility(View.GONE);
            mBinding.link.setVisibility(View.GONE);
            mBinding.top.setVisibility(View.GONE);
        }
    }

    public void applyWebHomeViewport(WebHomeViewport viewport) {
        if (mWeb != null) mWeb.setViewport(viewport);
    }

    public void openVodHome() {
        homeContent();
    }

    private void setHomeWebTopMargin(int margin) {
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) mBinding.homeWeb.getLayoutParams();
        if (params.topMargin == margin) return;
        params.topMargin = margin;
        mBinding.homeWeb.setLayoutParams(params);
    }

    private void requestNormalChrome() {
        HomeActivity activity = homeActivity();
        if (activity != null) activity.setWebHomeLegacyToolbar(true);
        else applyWebHomeChrome(WebHomeChrome.NORMAL);
    }

    private boolean isNativeChromeHidden() {
        return WebHomeChrome.hidesNativeChrome(mChromeMode);
    }

    private void syncWebHomeChrome() {
        HomeActivity activity = homeActivity();
        if (activity == null) return;
        applyWebHomeChrome(activity.getWebHomeChromeMode());
        applyWebHomeViewport(activity.getWebHomeViewport());
    }

    private HomeActivity homeActivity() {
        return getActivity() instanceof HomeActivity ? (HomeActivity) getActivity() : null;
    }


    class PageAdapter extends FragmentStatePagerAdapter {

        public PageAdapter(@NonNull FragmentManager fm) {
            super(fm);
        }

        @NonNull
        @Override
        public Fragment getItem(int position) {
            Class type = mAdapter.get(position);
            return FolderFragment.newInstance(getHome().getKey(), type, 4);
        }

        @Override
        public int getCount() {
            return mAdapter.getItemCount();
        }

        @Override
        public void destroyItem(@NonNull ViewGroup container, int position, @NonNull Object object) {
        }
    }
}
