package com.fongmi.android.tv.ui.dialog;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.DialogInterfacePathBinding;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.localize.LocalizeSetting;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * 本地化设置弹窗（保存路径 / 刷新模式 / 直播快照 / 全站预热）：站点管理卡与批量本地化共用同一份，
 * 值都落在 LocalizeSetting 的全局键上，两边改哪边都即时互通。positive 钮文案由调用方给
 * （卡3=执行本地化、批量=保存），onSaved 在保存后回调（可为 null）。
 */
public final class LocalizeSettingDialog {

    private LocalizeSettingDialog() {
    }

    public static void show(FragmentActivity activity, int positiveTextRes, Runnable onSaved) {
        DialogInterfacePathBinding path = DialogInterfacePathBinding.inflate(LayoutInflater.from(activity));
        path.path.setText(LocalizeSetting.getPath());
        path.liveSnapshot.setChecked(LocalizeSetting.isLiveSnapshot());
        path.warmAll.setChecked(LocalizeSetting.isWarmAll());
        path.positive.setText(positiveTextRes);
        final int[] mode = {LocalizeSetting.getRefreshMode()};
        final Runnable[] renderMode = new Runnable[1];
        renderMode[0] = () -> {
            path.modeRow.removeAllViews();
            String[] labels = {activity.getString(R.string.iface_mode_overwrite), activity.getString(R.string.iface_mode_save_as)};
            for (int i = 0; i < labels.length; i++) {
                final int m = i;
                MaterialButton chip = makeChip(activity, labels[i], mode[0] == i);
                chip.setOnClickListener(v -> {
                    mode[0] = m;
                    renderMode[0].run();
                });
                path.modeRow.addView(chip);
            }
        };
        renderMode[0].run();
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, ThemeEngine.dialogOverlayRes())
                .setView(path.getRoot())
                .create();
        path.negative.setOnClickListener(v -> dialog.dismiss());
        path.positive.setOnClickListener(v -> {
            LocalizeSetting.setPath(path.path.getText() == null ? "" : path.path.getText().toString());
            LocalizeSetting.setRefreshMode(mode[0]);
            LocalizeSetting.setLiveSnapshot(path.liveSnapshot.isChecked());
            LocalizeSetting.setWarmAll(path.warmAll.isChecked());
            dialog.dismiss();
            if (onSaved != null) onSaved.run();
        });
        dialog.show();
    }

    /** 与三卡 makeChip 同规格的切换 chip（同色表、同内距），保证两处设置弹窗外观一致。 */
    private static MaterialButton makeChip(FragmentActivity activity, String text, boolean selected) {
        MaterialButton view = new MaterialButton(activity, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        view.setText(text);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER);
        view.setAllCaps(false);
        view.setMinWidth(0);
        view.setMinHeight(0);
        view.setMinimumWidth(0);
        view.setMinimumHeight(0);
        view.setInsetTop(0);
        view.setInsetBottom(0);
        view.setPadding(dp(6), dp(7), dp(6), dp(7));
        view.setCheckable(true);
        view.setTextColor(ContextCompat.getColorStateList(activity, R.color.dialog_toggle_button_text));
        view.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.dialog_toggle_button_bg));
        view.setStrokeColor(ContextCompat.getColorStateList(activity, R.color.dialog_outlined_button_stroke));
        view.setChecked(selected);
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(4));
        view.setLayoutParams(lp);
        return view;
    }

    private static int dp(int value) {
        return ResUtil.dp2px(value);
    }
}
