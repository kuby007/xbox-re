package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.theme.AppTheme;
import com.fongmi.android.tv.ui.theme.ThemeRuntime;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.textview.MaterialTextView;

public final class AppearanceDialog extends DialogFragment implements ThemeDialog.Listener {

    private String[] uiScales;
    private String[] imageSizes;
    private MaterialTextView uiScaleValue;
    private MaterialTextView themeValue;
    private MaterialTextView appThemeValue;
    private MaterialTextView imageSizeValue;

    public static void show(Fragment fragment) {
        new AppearanceDialog().show(fragment.getChildFragmentManager(), AppearanceDialog.class.getSimpleName());
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        uiScales = ResUtil.getStringArray(R.array.select_ui_scale);
        imageSizes = ResUtil.getStringArray(R.array.select_size);
        return LightDialog.create(requireContext(), getString(R.string.setting_appearance), createContent(), getString(R.string.dialog_close), null, null, null);
    }

    private View createContent() {
        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        appThemeValue = addRow(content, R.string.setting_app_theme, getAppThemeText(), this::chooseAppTheme);
        uiScaleValue = addRow(content, R.string.setting_ui_scale, uiScales[Setting.getUiScaleIndex()], this::chooseUiScale);
        themeValue = addRow(content, R.string.setting_theme_color, getThemeText(), view -> {
            // 全局主题生效时主题色（DynamicColors）被暂停：明示原因，不再静默失效
            if (Setting.getAppTheme() != AppTheme.DEFAULT) Notify.show(R.string.setting_theme_color_paused);
            else ThemeDialog.show(this);
        });
        imageSizeValue = addRow(content, R.string.setting_size, imageSizes[PlayerSetting.getSize()], this::chooseImageSize);
        return content;
    }

    private MaterialTextView addRow(LinearLayout content, int titleRes, String value, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.selector_git_cloud_card);
        row.setClickable(true);
        row.setFocusable(true);
        row.setPadding(dp(16), 0, dp(16), 0);
        row.setOnClickListener(listener);

        MaterialTextView title = new MaterialTextView(requireContext());
        title.setText(titleRes);
        title.setTextColor(lightDialogColor(com.google.android.material.R.attr.colorOnSurface));
        title.setTextSize(15);
        title.setSingleLine(true);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        MaterialTextView summary = new MaterialTextView(requireContext());
        summary.setText(value);
        summary.setTextColor(lightDialogColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
        summary.setTextSize(14);
        summary.setGravity(Gravity.END);
        summary.setSingleLine(true);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        summaryParams.leftMargin = dp(12);
        row.addView(summary, summaryParams);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
        rowParams.bottomMargin = dp(8);
        content.addView(row, rowParams);
        return summary;
    }

    /** 全局主题入口：默认 / 霜白浮雕 / 玻璃紧凑。选择后写 pref、当前页重建，其它页回前台自动重建。 */
    private void chooseAppTheme(View view) {
        String[] items = new String[AppTheme.count()];
        for (int i = 0; i < items.length; i++) {
            AppTheme theme = AppTheme.ALL.get(i);
            items[i] = theme.label + "  ·  " + theme.hint;
        }
        ChoiceDialog.showSingle(this, R.string.setting_app_theme, items, Setting.getAppTheme(), which -> {
            if (which == Setting.getAppTheme()) return;
            ThemeRuntime.select(which);
            appThemeValue.setText(getAppThemeText());
            dismissAllowingStateLoss();
            requireActivity().recreate();
        });
    }

    private String getAppThemeText() {
        return AppTheme.of(Setting.getAppTheme()).label;
    }

    private void chooseUiScale(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_ui_scale, uiScales, Setting.getUiScaleIndex(), which -> {
            if (which == Setting.getUiScaleIndex()) return;
            uiScaleValue.setText(uiScales[which]);
            Setting.putUiScaleIndex(which);
            dismissAllowingStateLoss();
            requireActivity().recreate();
        });
    }

    private void chooseImageSize(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_size, imageSizes, PlayerSetting.getSize(), which -> {
            imageSizeValue.setText(imageSizes[which]);
            PlayerSetting.putSize(which);
            RefreshEvent.size();
        });
    }

    @Override
    public void setTheme(int color) {
        themeValue.setText(themeText(color));
        Setting.putThemeColor(color);
        dismissAllowingStateLoss();
        RefreshEvent.theme();
    }

    private String getThemeText() {
        if (Setting.getAppTheme() != AppTheme.DEFAULT) return getString(R.string.setting_theme_color_paused);
        return themeText(Setting.getThemeColor());
    }

    private String themeText(int color) {
        if (color == -1) return getString(R.string.setting_off);
        return getString(color == 0 ? R.string.setting_auto : R.string.setting_custom);
    }

    /** 本弹窗是 LightDialog（浅色面）：文字色从 LightDialog 主题解析，不写死 hex，也不受全局主题污染。 */
    private int lightDialogColor(int attr) {
        android.content.Context themed = new android.view.ContextThemeWrapper(requireContext(), R.style.Theme_WebHTV_LightDialog);
        android.util.TypedValue value = new android.util.TypedValue();
        if (themed.getTheme().resolveAttribute(attr, value, true)) return value.data;
        return Color.BLACK;
    }

    private int dp(int value) {
        return ResUtil.dp2px(value);
    }
}
