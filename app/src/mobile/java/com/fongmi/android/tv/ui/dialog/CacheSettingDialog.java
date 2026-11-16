package com.fongmi.android.tv.ui.dialog;

import android.view.View;

import androidx.fragment.app.Fragment;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.cache.CacheConfig;
import com.fongmi.android.tv.cache.CacheEngine;
import com.fongmi.android.tv.databinding.DialogCacheSettingBinding;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.lab.LabFileBrowserDialog;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Task;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * 缓存设置弹窗（增强功能页入口）：总开关 + 八个下级项，行元素与逻辑全部从
 * 播放设置页原缓存段整段迁入（SettingPlayerFragment 已撤段），控件均为 app
 * 现有元素（shape_item 设置行 / ChoiceDialog / LabFileBrowserDialog / 确认弹窗）。
 * 联动保持原口径：关总开关 → pauseAll + 发 ConfigEvent.common()，首页/详情页/
 * 缓存页入口当场重算显隐；总开关同时是按钮定制的渲染门（关时缓存按钮强制隐藏）。
 */
public class CacheSettingDialog extends BaseAlertDialog {

    private DialogCacheSettingBinding binding;
    private Runnable callback;
    private String[] cacheMax;
    private String[] cacheMin;
    private String[] cacheSpace;

    public static void show(Fragment fragment, Runnable callback) {
        CacheSettingDialog dialog = new CacheSettingDialog();
        dialog.callback = callback;
        dialog.show(fragment.getChildFragmentManager(), null);
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogCacheSettingBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new MaterialAlertDialogBuilder(requireActivity())
                .setTitle(R.string.cache_title)
                .setView(getBinding().getRoot())
                .setPositiveButton(R.string.dialog_positive, null);
    }

    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    @Override
    protected void initView() {
        setCacheText();
    }

    @Override
    protected void initEvent() {
        binding.cacheEnable.setOnClickListener(this::setCacheEnable);
        binding.cacheRoot.setOnClickListener(this::onCacheRoot);
        binding.cacheMaxQuality.setOnClickListener(this::onCacheMaxQuality);
        binding.cacheMinQuality.setOnClickListener(this::onCacheMinQuality);
        binding.cacheTasks.setOnClickListener(this::onCacheTasks);
        binding.cacheWifiOnly.setOnClickListener(this::setCacheWifiOnly);
        binding.cacheSpaceLimit.setOnClickListener(this::onCacheSpaceLimit);
        binding.cacheClear.setOnClickListener(this::onCacheClear);
    }

    private void setCacheText() {
        boolean enabled = CacheConfig.get().isEnabled();
        binding.cacheEnableText.setText(getSwitch(enabled));
        binding.cacheRoot.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.cacheMaxQuality.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.cacheMinQuality.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.cacheTasks.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.cacheWifiOnly.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.cacheSpaceLimit.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.cacheUsage.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.cacheClear.setVisibility(enabled ? View.VISIBLE : View.GONE);
        binding.cacheRootText.setText(CacheConfig.get().getRootPath());
        binding.cacheMaxQualityText.setText((cacheMax = ResUtil.getStringArray(R.array.select_cache_quality_max))[CacheConfig.get().getMaxQualityIndex()]);
        binding.cacheMinQualityText.setText((cacheMin = ResUtil.getStringArray(R.array.select_cache_quality_min))[CacheConfig.get().getMinQualityIndex()]);
        binding.cacheTasksText.setText(String.valueOf(CacheConfig.get().getMaxTasks()));
        binding.cacheWifiOnlyText.setText(getSwitch(CacheConfig.get().isWifiOnly()));
        binding.cacheSpaceLimitText.setText((cacheSpace = ResUtil.getStringArray(R.array.select_cache_space_limit))[CacheConfig.get().getSpaceLimitIndex()]);
        refreshCacheUsage();
    }

    private void refreshCacheUsage() {
        Task.submit(() -> {
            long usage = CacheEngine.get().currentUsageBytes();
            int count = CacheEngine.get().cachedEpisodeCount();
            App.post(() -> {
                if (binding != null && isAdded()) binding.cacheUsageText.setText(getString(R.string.cache_usage_value, FileUtil.byteCountToDisplaySize(usage), count));
            });
        });
    }

    private void onCacheTasks(View view) {
        String[] items = {"1", "2", "3"};
        ChoiceDialog.showSingle(this, R.string.cache_max_tasks, items, CacheConfig.get().getMaxTasks() - 1, which -> {
            CacheConfig.get().setMaxTasks(which + 1);
            setCacheText();
        });
    }

    private void setCacheWifiOnly(View view) {
        CacheConfig.get().setWifiOnly(!CacheConfig.get().isWifiOnly());
        setCacheText();
    }

    private void onCacheSpaceLimit(View view) {
        ChoiceDialog.showSingle(this, R.string.cache_space_limit, cacheSpace, CacheConfig.get().getSpaceLimitIndex(), which -> {
            CacheConfig.get().setSpaceLimitIndex(which);
            setCacheText();
        });
    }

    private void onCacheClear(View view) {
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.cache_clear_all).setMessage(R.string.cache_clear_msg).setNegativeButton(R.string.dialog_negative, null).setPositiveButton(R.string.dialog_positive, (dialog, which) -> {
            // 下载中任务先取消再删（clearAll 内先 stopAndClean 全部任务），删完刷新占用
            Task.submit(() -> {
                CacheEngine.get().clearAll();
                App.post(this::refreshCacheUsage);
            });
        }).show();
    }

    private void setCacheEnable(View view) {
        boolean enabled = !CacheConfig.get().isEnabled();
        CacheConfig.get().setEnabled(enabled);
        if (!enabled) CacheEngine.get().pauseAll();
        // 与实验室/海阔开关同口径：补发 COMMON 事件，首页/详情页当场重算缓存元素显隐（S6 教训）
        ConfigEvent.common();
        setCacheText();
        if (callback != null) callback.run();
    }

    private void onCacheRoot(View view) {
        if (!CacheConfig.get().isEnabled()) return;
        new LabFileBrowserDialog(requireActivity(), true, path -> {
            if (path != null && !path.isEmpty()) {
                CacheConfig.get().setRoot(path);
                setCacheText();
            }
        }).show();
    }

    private void onCacheMaxQuality(View view) {
        ChoiceDialog.showSingle(this, R.string.cache_max_quality, cacheMax, CacheConfig.get().getMaxQualityIndex(), which -> {
            CacheConfig.get().setMaxQualityIndex(which);
            setCacheText();
        });
    }

    private void onCacheMinQuality(View view) {
        ChoiceDialog.showSingle(this, R.string.cache_min_quality, cacheMin, CacheConfig.get().getMinQualityIndex(), which -> {
            CacheConfig.get().setMinQualityIndex(which);
            setCacheText();
        });
    }
}
