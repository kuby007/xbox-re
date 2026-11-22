package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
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
 * 首页按钮定制弹窗（二轮改版）：骨架仿 PlayerButtonConfigDialog（现有弹窗元素）。
 * 三区合并为一条连续列表，区域只作分段标题；排序只靠上移/下移，移动贯穿三区
 * （移出区域边界即变更区域归属，位置即显隐：在 ⋮ 区 = 隐藏态）。
 * 去掉区域切换 chip、每行眼睛显隐开关与固定项的「固定」文字；固定项
 * （搜索/点播/直播/设置）是无操作钮的伪行。约束由 HomeButtonSetting.move()
 * 在边界拦截：顶显满员上移被挡提示、禁入底导下移被挡提示、底导拼装满 6 下移被挡提示；
 * 缓存总开关关时缓存行整行置灰不可操作。实验室的显隐即其区域位置，
 * 拖进/拖出 ⋮ 区与实验室弹窗「显示入口」开关自动同步（同一主存）。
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
        return new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes()).setView(getBinding().getRoot());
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
        final String id;
        final int titleRes;

        private Row(int type, String id, int titleRes) {
            this.type = type;
            this.id = id;
            this.titleRes = titleRes;
        }

        static Row section(int area) {
            return new Row(SECTION, null, areaName(area));
        }

        static Row item(String id) {
            return new Row(ITEM, id, titleOf(id));
        }

        static Row fixed(int titleRes) {
            return new Row(FIXED, null, titleRes);
        }
    }

    private class ButtonAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private final List<Row> rows = new ArrayList<>();

        void reload() {
            rows.clear();
            rows.add(Row.section(HomeButtonSetting.AREA_TOP_SHOW));
            rows.add(Row.fixed(R.string.menu_search));
            for (String id : HomeButtonSetting.getList(HomeButtonSetting.AREA_TOP_SHOW)) rows.add(Row.item(id));
            rows.add(Row.section(HomeButtonSetting.AREA_TOP_HIDE));
            for (String id : HomeButtonSetting.getList(HomeButtonSetting.AREA_TOP_HIDE)) rows.add(Row.item(id));
            rows.add(Row.section(HomeButtonSetting.AREA_BOTTOM));
            rows.add(Row.fixed(R.string.nav_vod));
            rows.add(Row.fixed(R.string.nav_live));
            for (String id : HomeButtonSetting.getList(HomeButtonSetting.AREA_BOTTOM)) rows.add(Row.item(id));
            rows.add(Row.fixed(R.string.nav_setting));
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
                // 固定项：无操作钮、不显示任何标签文字，仅名称（淡化表示不可定制）
                b.up.setVisibility(View.GONE);
                b.down.setVisibility(View.GONE);
                b.root.setAlpha(0.55f);
                b.root.setOnClickListener(null);
                return;
            }
            boolean cacheBlocked = HomeButtonSetting.CACHE.equals(row.id) && !CacheConfig.get().isEnabled();
            List<String> flat = HomeButtonSetting.flatList();
            int flatIndex = flat.indexOf(row.id);
            int area = HomeButtonSetting.getArea(row.id);
            b.up.setVisibility(View.VISIBLE);
            b.down.setVisibility(View.VISIBLE);
            // 整表首/末项若不在首/末区（对侧区为空）仍可跨区移动，不能按扁平下标置灰，
            // 否则目标区为空时按钮永远移不回去；可否移动由 move() 结果（提示）裁定。
            b.up.setEnabled(!cacheBlocked && (flatIndex > 0 || area != HomeButtonSetting.AREA_TOP_SHOW));
            b.down.setEnabled(!cacheBlocked && flatIndex >= 0 && (flatIndex < flat.size() - 1 || area != HomeButtonSetting.AREA_BOTTOM));
            b.root.setAlpha(cacheBlocked ? 0.45f : 1f);
            b.up.setOnClickListener(view -> onMove(row.id, -1));
            b.down.setOnClickListener(view -> onMove(row.id, 1));
            b.root.setOnClickListener(null);
        }

        private void onMove(String id, int offset) {
            HomeButtonSetting.MoveResult result = HomeButtonSetting.move(id, offset);
            switch (result) {
                case OK:
                    changed();
                    reload();
                    setSummary();
                    break;
                case TOP_FULL:
                    Notify.show(R.string.home_button_top_full);
                    break;
                case BOTTOM_FORBIDDEN:
                    Notify.show(R.string.home_button_bottom_forbidden);
                    break;
                case BOTTOM_FULL:
                    Notify.show(R.string.home_button_bottom_full);
                    break;
                default:
                    break;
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
