package com.fongmi.android.tv.ui.fragment;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.FragmentSettingPersonalBinding;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.setting.AppBranding;
import com.fongmi.android.tv.setting.AutoBackupPolicy;
import com.fongmi.android.tv.setting.GroupRuleConfig;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.activity.AppBrandingActivity;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.dialog.GroupRuleDialog;
import com.fongmi.android.tv.ui.dialog.SpeedSettingDialog;
import com.fongmi.android.tv.ui.dialog.SliderNumberDialog;
import com.fongmi.android.tv.ui.skin.SkinRuntime;
import com.fongmi.android.tv.ui.theme.AppTheme;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.ui.theme.ThemeRuntime;
import com.fongmi.android.tv.ui.skin.UiSkin;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.Util;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Locale;

public class SettingPersonalFragment extends BaseFragment {

    private FragmentSettingPersonalBinding mBinding;
    private String[] searchColumn;
    private String[] siteColumn;
    private String[] globalHistoryMode;
    private String[] interfaceFailoverMode;
    private String[] searchResultSort;

    public static SettingPersonalFragment newInstance() {
        return new SettingPersonalFragment();
    }

    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentSettingPersonalBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        setText();
    }

    @Override
    protected void initEvent() {
        mBinding.searchThread.setOnClickListener(this::setSearchThread);
        mBinding.appTheme.setOnClickListener(this::pickAppTheme);
        mBinding.uiSkin.setOnClickListener(this::pickUiSkin);
        mBinding.siteSkin.setOnClickListener(this::pickSiteSkin);
        mBinding.autoBackup.setOnClickListener(this::setAutoBackup);
        mBinding.playbackOverlay.setOnClickListener(this::setPlaybackOverlay);
        mBinding.episodeHistory.setOnClickListener(this::setEpisodeHistory);
        mBinding.globalHistory.setOnClickListener(this::setGlobalHistory);
        mBinding.interfaceFailover.setOnClickListener(this::setInterfaceFailover);
        mBinding.playSpeed.setOnClickListener(this::setPlaySpeed);
        mBinding.groupRule.setOnClickListener(this::setGroupRule);
        mBinding.searchColumn.setOnClickListener(this::setSearchColumn);
        mBinding.siteColumn.setOnClickListener(this::setSiteColumn);
        mBinding.searchResultSort.setOnClickListener(this::setSearchResultSort);
        mBinding.resetApp.setOnClickListener(this::showResetAppDialog);
        mBinding.appBranding.setOnClickListener(this::startAppBranding);
        mBinding.touchOptimization.setOnClickListener(this::setTouchOptimization);
    }

    private void setText() {
        mBinding.searchThreadText.setText(String.valueOf(Setting.getSearchThread()));
        mBinding.autoBackupText.setText(getSwitch(isAutoBackupEnabled()));
        mBinding.playbackOverlayText.setText(getSwitch(Setting.isPlaybackOverlayEnabled()));
        mBinding.episodeHistoryText.setText(getSwitch(Setting.isEpisodeHistory()));
        mBinding.globalHistoryText.setText((globalHistoryMode = getResources().getStringArray(R.array.select_global_history_mode))[Setting.getGlobalHistoryMode()]);
        mBinding.interfaceFailoverText.setText((interfaceFailoverMode = getResources().getStringArray(R.array.select_interface_failover_mode))[Setting.getInterfaceFailoverMode()]);
        mBinding.playSpeedText.setText(getSpeedText(PlayerSetting.getDefaultSpeed()));
        mBinding.groupRuleText.setText(getString(R.string.setting_group_rule_summary, GroupRuleConfig.enabledCount(), GroupRuleConfig.totalCount()));
        mBinding.searchColumnText.setText(getSearchColumnText());
        mBinding.siteColumnText.setText((siteColumn = getResources().getStringArray(R.array.select_site_column))[Setting.getSiteColumn() - 1]);
        mBinding.searchResultSortText.setText((searchResultSort = getResources().getStringArray(R.array.select_search_result_sort))[Setting.getSearchResultSort()]);
        mBinding.appBrandingText.setText(AppBranding.getSummary(requireContext()));
        mBinding.touchOptimizationText.setText(getSwitch(Setting.isTouchOptimized()));
        mBinding.appThemeText.setText(AppTheme.of(Setting.getAppTheme()).label);
        mBinding.uiSkinText.setText(UiSkin.of(Setting.getUiSkin()).label);
        mBinding.siteSkinText.setText(SkinRuntime.siteFollowsDetail() ? getString(R.string.skin_follow_detail) : UiSkin.of(Setting.getSiteSkin()).label);
    }

    private String getSearchColumnText() {
        searchColumn = getResources().getStringArray(R.array.select_search_column);
        int column = Setting.getSearchColumn();
        if (column >= 0 && column < searchColumn.length) {
            return searchColumn[column];
        }
        return searchColumn[0];
    }

    private String getSpeedText(float speed) {
        return String.format(Locale.US, "%.2f", speed);
    }

    private void setSearchThread(View view) {
        SliderNumberDialog.show(requireActivity(), R.string.setting_search_thread, Setting.getSearchThread(), 1, 100, value -> {
            Setting.putSearchThread(value);
            setText();
        });
    }


    private void setAutoBackup(View view) {
        if (isAutoBackupEnabled()) {
            Setting.putAutoBackup(false);
            setText();
            return;
        }
        PermissionUtil.requestFile(this, allGranted -> {
            if (!allGranted) {
                Notify.show(R.string.backup_permission_denied);
                return;
            }
            Setting.putAutoBackup(true);
            setText();
        });
    }

    private boolean isAutoBackupEnabled() {
        return AutoBackupPolicy.isEffective(Setting.isAutoBackup(), Setting.hasFileAccess());
    }

    private void setPlaybackOverlay(View view) {
        Setting.putPlaybackOverlayEnabled(!Setting.isPlaybackOverlayEnabled());
        setText();
    }

    private void setEpisodeHistory(View view) {
        Setting.putEpisodeHistory(!Setting.isEpisodeHistory());
        setText();
    }

    private void setGlobalHistory(View view) {
        Setting.putGlobalHistoryMode((Setting.getGlobalHistoryMode() + 1) % globalHistoryMode.length);
        RefreshEvent.history();
        setText();
    }

    private void setInterfaceFailover(View view) {
        Setting.putInterfaceFailoverMode((Setting.getInterfaceFailoverMode() + 1) % interfaceFailoverMode.length);
        setText();
    }

    private void setPlaySpeed(View view) {
        SpeedSettingDialog.show(requireActivity(), R.string.setting_play_speed, PlayerSetting.getDefaultSpeed(), 0.5f, 5f, 0.25f, value -> {
            PlayerSetting.putDefaultSpeed(value);
            setText();
        });
    }

    private void setGroupRule(View view) {
        GroupRuleDialog.create(requireActivity()).onChanged(this::setText).show();
    }

    private void setSearchColumn(View view) {
        int current = Setting.getSearchColumn();
        int next = (current + 1) % searchColumn.length;
        Setting.putSearchColumn(next);
        setText();
    }

    /** 详情页风格：十种，选中立刻生效。 */
    /** 全局主题：原版 + 四套新主题，选中立即整机生效。 */
    private void pickAppTheme(View view) {
        AppTheme[] all = AppTheme.ALL.toArray(new AppTheme[0]);
        String[] items = new String[all.length];
        for (int i = 0; i < all.length; i++) items[i] = all[i].label + "  ·  " + all[i].hint;
        new MaterialAlertDialogBuilder(requireActivity())
                .setTitle(R.string.setting_app_theme)
                .setSingleChoiceItems(items, Setting.getAppTheme(), (dialog, which) -> {
                    ThemeRuntime.select(which);
                    dialog.dismiss();
                    setText();
                    if (requireActivity() instanceof Activity) ThemeEngine.applyNow(requireActivity());
                })
                .setNegativeButton(R.string.dialog_negative, null)
                .show();
    }

    private void pickUiSkin(View view) {
        String[] labels = UiSkin.labels();
        new MaterialAlertDialogBuilder(requireActivity())
                .setTitle(R.string.setting_ui_skin)
                .setSingleChoiceItems(labels, Setting.getUiSkin(), (dialog, which) -> {
                    SkinRuntime.select(which);
                    setText();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.dialog_negative, null)
                .show();
    }

    /** 站点切换风格：十种 + 跟随详情页。 */
    private void pickSiteSkin(View view) {
        String[] labels = UiSkin.labels();
        String[] items = new String[labels.length + 1];
        items[0] = getString(R.string.skin_follow_detail);
        System.arraycopy(labels, 0, items, 1, labels.length);
        int checked = Setting.getSiteSkin() + 1;
        new MaterialAlertDialogBuilder(requireActivity())
                .setTitle(R.string.setting_site_skin)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    SkinRuntime.selectSite(which - 1);
                    setText();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.dialog_negative, null)
                .show();
    }

    private void setSiteColumn(View view) {
        Setting.putSiteColumn(Setting.getSiteColumn() == 1 ? 2 : 1);
        setText();
    }

    private void setSearchResultSort(View view) {
        Setting.putSearchResultSort((Setting.getSearchResultSort() + 1) % searchResultSort.length);
        setText();
    }

    private void showResetAppDialog(View view) {
        new MaterialAlertDialogBuilder(requireActivity())
                .setTitle(R.string.dialog_reset_app)
                .setMessage(R.string.dialog_reset_app_data)
                .setNegativeButton(R.string.dialog_negative, null)
                .setPositiveButton(R.string.dialog_positive, (dialog, which) -> resetApp())
                .show();
    }

    private void startAppBranding(View view) {
        AppBrandingActivity.start(requireActivity());
    }

    private void setTouchOptimization(View view) {
        boolean enabled = !Setting.isTouchOptimized();
        Setting.putTouchOptimized(enabled);
        mBinding.touchOptimizationText.setText(getSwitch(enabled));
    }

    private void resetApp() {
        if (!Util.resetApp()) Notify.show(R.string.reset_app_failed);
    }

    @Override
    public void onResume() {
        super.onResume();
        setText();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        if (!hidden) setText();
    }
}
