package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.cache.CacheConfig;
import com.fongmi.android.tv.databinding.AdapterHomeButtonConfigBinding;
import com.fongmi.android.tv.databinding.AdapterHomeButtonSectionBinding;
import com.fongmi.android.tv.databinding.DialogHomeButtonConfigBinding;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.setting.HomeButtonSetting;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * 首页按钮定制弹窗：骨架仿 PlayerButtonConfigDialog（现有弹窗元素，不新造控件）。
 * 三个区域分段列出按钮，每项可显隐（眼睛）、区域内上/下移、点区域 chip 跨区移动。
 * 硬约束由 HomeButtonSetting 数据层拦截，界面层再置灰/跳过：
 * 搜索/点播/直播/设置是固定伪行（不可操作）；顶显满员时移入被拒并提示；
 * 禁移底导的按钮 chip 循环跳过底部导航；缓存总开关关时缓存行整行置灰。
 * 每次变更发 ConfigEvent.common()，首页工具栏/底部导航即时重建。
 */
public class HomeButtonConfigDialog extends BaseAlertDialog {

    private DialogHomeButtonConfigBinding binding;
    private ButtonAdapter adapter;
    private Runnable callback;

    public static void show(Fragment fragment, Runnable callback) {
        HomeButtonConfigDialog dialog = new HomeButtonConfigDialog();
        dialog.callback = callback;
        dialog.show(fragment.getChildFragmentManager(), null);
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogHomeButtonConfigBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new MaterialAlertDialogBuilder(requireActivity(), R.style.ThemeOverlay_WebHTV_LightDialog).setView(getBinding().getRoot());
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        int screenWidth = ResUtil.getScreenWidth(requireContext());
        int screenHeight = ResUtil.getScreenHeight(requireContext());
        boolean land = ResUtil.isLand(requireContext());
        WindowManager.LayoutParams params = window.getAttributes();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
        params.width = (int) (screenWidth * (land ? 0.56f : 0.92f));
        params.height = (int) (screenHeight * (land ? 0.9f : 0.72f));
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
    }

    @Override
    protected void initView() {
        adapter = new ButtonAdapter();
        binding.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recycler.setItemAnimator(null);
        binding.recycler.setAdapter(adapter);
        adapter.reload();
        setSummary();
    }

    @Override
    protected void initEvent() {
        binding.reset.setOnClickListener(view -> {
            HomeButtonSetting.reset();
            changed();
            adapter.reload();
            setSummary();
        });
        binding.close.setOnClickListener(view -> dismiss());
    }

    private void setSummary() {
        binding.summary.setText(getString(R.string.player_button_config_summary, HomeButtonSetting.getVisibleCount(), HomeButtonSetting.getTotalCount()));
    }

    private void changed() {
        ConfigEvent.common();
        if (callback != null) callback.run();
    }

    private static int titleOf(String id) {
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
                return R.string.cache_title;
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
            case HomeButtonSetting.HIKER:
                return R.string.nav_hiker;
            case HomeButtonSetting.LAB:
                return R.string.lab_title;
            default:
                return 0;
        }
    }

    private static int areaName(int area) {
        switch (area) {
            case HomeButtonSetting.AREA_TOP_SHOW:
                return R.string.home_button_area_top_show;
            case HomeButtonSetting.AREA_BOTTOM:
                return R.string.home_button_area_bottom;
            default:
                return R.string.home_button_area_top_hide;
        }
    }

    private static class Row {
        static final int SECTION = 0;
        static final int ITEM = 1;
        static final int FIXED = 2;

        final int type;
        final int area;
        final String id;
        final int titleRes;

        private Row(int type, int area, String id, int titleRes) {
            this.type = type;
            this.area = area;
            this.id = id;
            this.titleRes = titleRes;
        }

        static Row section(int area) {
            return new Row(SECTION, area, null, areaName(area));
        }

        static Row item(int area, String id) {
            return new Row(ITEM, area, id, titleOf(id));
        }

        static Row fixed(int area, int titleRes) {
            return new Row(FIXED, area, null, titleRes);
        }
    }

    private class ButtonAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private final List<Row> rows = new ArrayList<>();

        void reload() {
            rows.clear();
            rows.add(Row.section(HomeButtonSetting.AREA_TOP_SHOW));
            rows.add(Row.fixed(HomeButtonSetting.AREA_TOP_SHOW, R.string.menu_search));
            for (String id : HomeButtonSetting.getList(HomeButtonSetting.AREA_TOP_SHOW)) rows.add(Row.item(HomeButtonSetting.AREA_TOP_SHOW, id));
            rows.add(Row.section(HomeButtonSetting.AREA_TOP_HIDE));
            for (String id : HomeButtonSetting.getList(HomeButtonSetting.AREA_TOP_HIDE)) rows.add(Row.item(HomeButtonSetting.AREA_TOP_HIDE, id));
            rows.add(Row.section(HomeButtonSetting.AREA_BOTTOM));
            rows.add(Row.fixed(HomeButtonSetting.AREA_BOTTOM, R.string.nav_vod));
            rows.add(Row.fixed(HomeButtonSetting.AREA_BOTTOM, R.string.nav_live));
            for (String id : HomeButtonSetting.getList(HomeButtonSetting.AREA_BOTTOM)) rows.add(Row.item(HomeButtonSetting.AREA_BOTTOM, id));
            rows.add(Row.fixed(HomeButtonSetting.AREA_BOTTOM, R.string.nav_setting));
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position).type;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            if (viewType == Row.SECTION) return new SectionHolder(AdapterHomeButtonSectionBinding.inflate(inflater, parent, false));
            return new ItemHolder(AdapterHomeButtonConfigBinding.inflate(inflater, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Row row = rows.get(position);
            if (holder instanceof SectionHolder section) {
                section.binding.name.setText(row.titleRes);
                return;
            }
            ItemHolder item = (ItemHolder) holder;
            AdapterHomeButtonConfigBinding b = item.binding;
            b.name.setText(row.titleRes);
            if (row.type == Row.FIXED) {
                b.visible.setImageResource(R.drawable.ic_player_button_visible);
                b.visible.setEnabled(false);
                b.area.setText(R.string.home_button_fixed);
                b.area.setEnabled(false);
                b.up.setEnabled(false);
                b.down.setEnabled(false);
                b.root.setAlpha(0.55f);
                b.name.setAlpha(1f);
                b.root.setOnClickListener(null);
                return;
            }
            boolean visible = HomeButtonSetting.isVisible(row.id);
            boolean cacheBlocked = HomeButtonSetting.CACHE.equals(row.id) && !CacheConfig.get().isEnabled();
            List<String> areaList = HomeButtonSetting.getList(row.area);
            int index = areaList.indexOf(row.id);
            b.visible.setImageResource(visible ? R.drawable.ic_player_button_visible : R.drawable.ic_player_button_hidden);
            b.visible.setContentDescription(getString(visible ? R.string.setting_show : R.string.setting_hide));
            b.visible.setEnabled(!cacheBlocked);
            b.area.setText(areaName(row.area));
            b.area.setEnabled(!cacheBlocked);
            b.up.setEnabled(!cacheBlocked && index > 0);
            b.down.setEnabled(!cacheBlocked && index >= 0 && index < areaList.size() - 1);
            b.root.setAlpha(cacheBlocked ? 0.45f : 1f);
            b.name.setAlpha(visible ? 1f : 0.55f);
            b.visible.setOnClickListener(view -> {
                HomeButtonSetting.setVisible(row.id, !HomeButtonSetting.isVisible(row.id));
                changed();
                reload();
                setSummary();
            });
            b.up.setOnClickListener(view -> {
                if (HomeButtonSetting.moveWithin(row.id, -1)) {
                    changed();
                    reload();
                }
            });
            b.down.setOnClickListener(view -> {
                if (HomeButtonSetting.moveWithin(row.id, 1)) {
                    changed();
                    reload();
                }
            });
            b.area.setOnClickListener(view -> cycleArea(row));
            b.root.setOnClickListener(view -> b.visible.performClick());
        }

        /** 区域 chip 循环：显示区→隐藏区→底部导航→显示区；禁移底导者跳过底导，顶显满员提示并停留。 */
        private void cycleArea(Row row) {
            int[] order = {HomeButtonSetting.AREA_TOP_SHOW, HomeButtonSetting.AREA_TOP_HIDE, HomeButtonSetting.AREA_BOTTOM};
            int index = 0;
            for (int i = 0; i < order.length; i++) if (order[i] == row.area) index = i;
            for (int step = 1; step < order.length; step++) {
                int candidate = order[(index + step) % order.length];
                if (candidate == HomeButtonSetting.AREA_BOTTOM && !HomeButtonSetting.canMoveToArea(row.id, candidate)) continue;
                if (HomeButtonSetting.moveToArea(row.id, candidate)) {
                    changed();
                    reload();
                    return;
                }
                if (candidate == HomeButtonSetting.AREA_TOP_SHOW) {
                    Notify.show(R.string.home_button_top_full);
                    return;
                }
            }
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        private class SectionHolder extends RecyclerView.ViewHolder {
            private final AdapterHomeButtonSectionBinding binding;

            SectionHolder(AdapterHomeButtonSectionBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }

        private class ItemHolder extends RecyclerView.ViewHolder {
            private final AdapterHomeButtonConfigBinding binding;

            ItemHolder(AdapterHomeButtonConfigBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
