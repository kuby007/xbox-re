package com.fongmi.android.tv.ui.dialog;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.CatSource;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.databinding.DialogHistoryBinding;
import com.fongmi.android.tv.impl.ConfigListener;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.adapter.ConfigAdapter;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.utils.LocalScriptSource;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class HistoryDialog extends BaseAlertDialog implements ConfigAdapter.OnClickListener {

    private DialogHistoryBinding binding;
    private ConfigListener listener;
    private ConfigAdapter adapter;
    private SpaceItemDecoration itemDecoration;

    private int type;
    private boolean readOnly;
    private boolean chrome;
    private int baseColumn = 2;
    private int columnCount = 2;

    public static HistoryDialog create() {
        return new HistoryDialog();
    }

    public HistoryDialog vod() {
        type = 0;
        return this;
    }

    public HistoryDialog live() {
        type = 1;
        return this;
    }

    public HistoryDialog wall() {
        type = 2;
        return this;
    }

    public HistoryDialog readOnly() {
        readOnly = true;
        return this;
    }

    public void show(FragmentActivity activity) {
        show(activity.getSupportFragmentManager(), null);
    }

    public void show(Fragment fragment) {
        show(fragment.getChildFragmentManager(), null);
    }

    private boolean isFull() {
        return getParentFragment() == null;
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        listener = isFull() ? (ConfigListener) context : (ConfigListener) getParentFragment();
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogHistoryBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new MaterialAlertDialogBuilder(requireActivity(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes()).setView(getBinding().getRoot());
    }

    @Override
    protected void initView() {
        binding.title.setText(type == 0 ? R.string.dialog_history_vod : type == 1 ? R.string.dialog_history_live : R.string.dialog_history_wall);
        adapter = new ConfigAdapter(this);
        binding.recycler.setItemAnimator(null);
        binding.recycler.setHasFixedSize(false);
        binding.recycler.setAdapter(adapter.readOnly(readOnly).addAll(type, getConfig()));
        // 列数与站点切换共用 site_column 设置（默认双列，可调单列）；编辑/删除钮默认隐藏，眼睛钮总控。
        baseColumn = Setting.getSiteColumn();
        setColumnCount(baseColumn == 1 ? 1 : 2);
        binding.chrome.setImageResource(R.drawable.ic_site_hidden);
        // 当前订阅入列（点播/直播）时滚到可见区
        int current = adapter.getCurrentPosition();
        if (current > 0) binding.recycler.post(() -> binding.recycler.scrollToPosition(current));
    }

    @Override
    protected void initEvent() {
        binding.chrome.setOnClickListener(v -> {
            chrome = !chrome;
            binding.chrome.setImageResource(chrome ? R.drawable.ic_site_visible : R.drawable.ic_site_hidden);
            adapter.chrome(chrome);
        });
        binding.column.setOnClickListener(v -> {
            baseColumn = baseColumn == 1 ? 2 : 1;
            Setting.putSiteColumn(baseColumn);
            setColumnCount(baseColumn);
        });
    }

    private void setColumnCount(int count) {
        columnCount = Math.max(1, Math.min(2, count));
        if (itemDecoration != null) binding.recycler.removeItemDecoration(itemDecoration);
        itemDecoration = new SpaceItemDecoration(columnCount, 8);
        binding.recycler.addItemDecoration(itemDecoration);
        binding.recycler.setLayoutManager(new GridLayoutManager(requireContext(), columnCount));
        binding.column.setImageResource(columnCount == 1 ? R.drawable.ic_site_double_column : R.drawable.ic_site_single_column);
        if (adapter != null) adapter.column(columnCount);
    }

    private Config getConfig() {
        return switch (type) {
            case 0 -> VodConfig.get().getConfig();
            case 1 -> LiveConfig.get().getConfig();
            case 2 -> WallConfig.get().getConfig();
            default -> Config.create(type);
        };
    }

    @Override
    public void onTextClick(Config item) {
        listener.setConfig(item);
        dismiss();
    }


    /** 关闭历史列表并打开统一管理卡：按接口种类落卡并定位——脚本文件夹→脚本卡定文件夹、猫源→接口卡定接口、影视源→站点管理卡定接口。 */
    @Override
    public void onEditClick(Config item) {
        FragmentActivity activity = requireActivity();
        String url = item.getUrl();
        dismiss();
        App.post(() -> {
            if (LocalScriptSource.isStoreUrl(url))
                UnifiedManageDialog.show(activity, UnifiedManageDialog.CARD_SCRIPT, null, LocalScriptSource.dirOfUrl(url), null);
            else if (CatSource.isBundle(url))
                UnifiedManageDialog.show(activity, UnifiedManageDialog.CARD_INTERFACE, url, null, null);
            else
                UnifiedManageDialog.show(activity, UnifiedManageDialog.CARD_LOCALIZE, url, null, null);
        }, 100);
    }

    @Override
    public void onDeleteClick(Config item) {
        // 脚本文件夹接口：删历史项 = 取消该文件夹登记，磁盘上的「脚本扫描.json」保留，
        // 之后重新添加文件夹时旧配置（含 sites_bac）还能读回来。
        if (LocalScriptSource.isStoreUrl(item.getUrl()))
            LocalScriptSource.removeDir(LocalScriptSource.dirOfUrl(item.getUrl()));
        if (adapter.remove(item) == 0) dismiss();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (adapter.getItemCount() == 0) dismiss();
        else configureWindow();
    }

    private void configureWindow() {
        if (getDialog() == null || getDialog().getWindow() == null) return;
        Window window = getDialog().getWindow();
        WindowManager.LayoutParams params = window.getAttributes();
        // 底部上弹片（用户定版）：全宽、屏高 2/3、贴底，与统一管理卡同高。
        params.width = ResUtil.getScreenWidth(requireContext());
        params.height = (int) (ResUtil.getScreenHeight(requireContext()) * 2f / 3f);
        params.gravity = Gravity.BOTTOM;
        params.windowAnimations = R.style.UmSheetAnimation;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
        if (binding != null) {
            android.view.ViewGroup.LayoutParams lp = binding.getRoot().getLayoutParams();
            if (lp == null) lp = new android.view.ViewGroup.LayoutParams(params.width, params.height);
            lp.width = params.width;
            lp.height = params.height;
            binding.getRoot().setLayoutParams(lp);
        }
    }
}
