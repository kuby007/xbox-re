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
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.textview.MaterialTextView;

public final class AppearanceDialog extends DialogFragment {

    private String[] uiScales;
    private String[] imageSizes;
    private String[] gridGaps;
    private String[] gridModes;
    private String[] gridCorners;
    private String[] gridTexts;
    private String[] homeChromes;
    private String[] focusPalettes;
    private MaterialTextView uiScaleValue;
    private MaterialTextView appThemeValue;
    private MaterialTextView focusPaletteValue;
    private MaterialTextView imageSizeValue;
    private MaterialTextView gridGapValue;
    private MaterialTextView gridModeValue;
    private MaterialTextView gridCornerValue;
    private MaterialTextView gridTextValue;
    private MaterialTextView homeChromeValue;

    public static void show(Fragment fragment) {
        new AppearanceDialog().show(fragment.getChildFragmentManager(), AppearanceDialog.class.getSimpleName());
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        uiScales = ResUtil.getStringArray(R.array.select_ui_scale);
        imageSizes = ResUtil.getStringArray(R.array.select_size);
        gridGaps = ResUtil.getStringArray(R.array.select_grid_gap);
        gridModes = ResUtil.getStringArray(R.array.select_grid_mode);
        gridCorners = ResUtil.getStringArray(R.array.select_grid_corner);
        gridTexts = ResUtil.getStringArray(R.array.select_grid_text);
        homeChromes = ResUtil.getStringArray(R.array.select_home_chrome);
        focusPalettes = ResUtil.getStringArray(R.array.select_focus_palette);
        return LightDialog.create(requireContext(), getString(R.string.setting_appearance), createContent(), getString(R.string.dialog_close), null, null, null);
    }

    private View createContent() {
        LinearLayout content = new LinearLayout(dialogContext());
        content.setOrientation(LinearLayout.VERTICAL);
        appThemeValue = addRow(content, R.string.setting_app_theme, getAppThemeText(), this::chooseAppTheme);
        focusPaletteValue = addRow(content, R.string.setting_focus_palette, focusPalettes[Setting.getFocusPalette()], this::chooseFocusPalette);
        uiScaleValue = addRow(content, R.string.setting_ui_scale, uiScales[Setting.getUiScaleIndex()], this::chooseUiScale);
        imageSizeValue = addRow(content, R.string.setting_size, imageSizes[PlayerSetting.getSize()], this::chooseImageSize);
        gridModeValue = addRow(content, R.string.setting_grid_mode, gridModes[PlayerSetting.getGridMode() - 1], this::chooseGridMode);
        gridTextValue = addRow(content, R.string.setting_grid_text, gridTexts[PlayerSetting.getGridText()], this::chooseGridText);
        gridGapValue = addRow(content, R.string.setting_grid_gap, gridGaps[gridGapIndex()], this::chooseGridGap);
        gridCornerValue = addRow(content, R.string.setting_grid_corner, gridCorners[PlayerSetting.getGridCorner()], this::chooseGridCorner);
        homeChromeValue = addRow(content, R.string.setting_home_chrome, homeChromes[PlayerSetting.isHomeChrome() ? 0 : 1], this::chooseHomeChrome);
        addRow(content, R.string.setting_grid_reset, getString(R.string.grid_reset_hint), this::resetGrid);
        return content;
    }

    private MaterialTextView addRow(LinearLayout content, int titleRes, String value, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(dialogContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.selector_git_cloud_card);
        row.setClickable(true);
        row.setFocusable(true);
        row.setPadding(dp(16), 0, dp(16), 0);
        row.setOnClickListener(listener);

        MaterialTextView title = new MaterialTextView(dialogContext());
        title.setText(titleRes);
        title.setTextColor(dialogColor(com.google.android.material.R.attr.colorOnSurface));
        title.setTextSize(15);
        title.setSingleLine(true);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        MaterialTextView summary = new MaterialTextView(dialogContext());
        summary.setText(value);
        summary.setTextColor(dialogColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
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
        int checked = 0;
        for (int i = 0; i < items.length; i++) {
            AppTheme theme = AppTheme.ALL.get(i);
            items[i] = theme.label;
            if (theme.id == Setting.getAppTheme()) checked = i;
        }
        ChoiceDialog.showSingle(this, R.string.setting_app_theme, items, checked, which -> {
            int id = AppTheme.ALL.get(which).id;
            if (id == Setting.getAppTheme()) return;
            ThemeRuntime.select(id);
            appThemeValue.setText(getAppThemeText());
            dismissAllowingStateLoss();
            requireActivity().recreate();
        });
    }

    private String getAppThemeText() {
        return AppTheme.of(Setting.getAppTheme()).label;
    }

    /** 焦点色（P-91）：色板只换焦点组（选中/激活/主按钮），底色与蒙版不动；选后写 pref 并重建当前页，其它页回前台按 skinKey 自动重建。0=跟随主题即重置回主题自带焦点色。 */
    private void chooseFocusPalette(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_focus_palette, focusPalettes, Setting.getFocusPalette(), which -> {
            if (which == Setting.getFocusPalette()) return;
            Setting.putFocusPalette(which);
            focusPaletteValue.setText(focusPalettes[which]);
            dismissAllowingStateLoss();
            requireActivity().recreate();
        });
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

    private static final int[] GRID_GAP_VALUES = {4, 8, 16};

    private int gridGapIndex() {
        int gap = PlayerSetting.getGridGap();
        return gap == 4 ? 0 : gap == 16 ? 2 : 1;
    }

    private void chooseGridMode(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_grid_mode, gridModes, PlayerSetting.getGridMode() - 1, which -> {
            if (which == PlayerSetting.getGridMode() - 1) return;
            gridModeValue.setText(gridModes[which]);
            PlayerSetting.putGridMode(which + 1);
            RefreshEvent.size();
        });
    }

    private void chooseGridText(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_grid_text, gridTexts, PlayerSetting.getGridText(), which -> {
            if (which == PlayerSetting.getGridText()) return;
            gridTextValue.setText(gridTexts[which]);
            PlayerSetting.putGridText(which);
            RefreshEvent.size();
        });
    }

    /** 胶囊线条图层开关（P-75）：胶囊与发丝线只是盖在首页上的一层，关掉即回到原版首页；切换后重建当前页生效（与主题切换同机制）。 */
    private void chooseHomeChrome(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_home_chrome, homeChromes, PlayerSetting.isHomeChrome() ? 0 : 1, which -> {
            boolean on = which == 0;
            if (on == PlayerSetting.isHomeChrome()) return;
            homeChromeValue.setText(homeChromes[which]);
            PlayerSetting.putHomeChrome(on);
            dismissAllowingStateLoss();
            requireActivity().recreate();
        });
    }

    private void chooseGridCorner(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_grid_corner, gridCorners, PlayerSetting.getGridCorner(), which -> {
            if (which == PlayerSetting.getGridCorner()) return;
            gridCornerValue.setText(gridCorners[which]);
            PlayerSetting.putGridCorner(which);
            RefreshEvent.size();
        });
    }

    private void chooseGridGap(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_grid_gap, gridGaps, gridGapIndex(), which -> {
            if (which == gridGapIndex()) return;
            gridGapValue.setText(gridGaps[which]);
            PlayerSetting.putGridGap(GRID_GAP_VALUES[which]);
            RefreshEvent.size();
        });
    }

    /** 宫格显示重置：间距与图片尺寸（列数）一并回默认，确认后立即按新几何刷新首页宫格。 */
    private void resetGrid(View view) {
        androidx.appcompat.app.AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext(), com.fongmi.android.tv.ui.theme.ThemeEngine.dialogOverlayRes())
                .setTitle(R.string.setting_grid_reset)
                .setMessage(R.string.grid_reset_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    PlayerSetting.resetGridDisplay();
                    gridModeValue.setText(gridModes[PlayerSetting.getGridMode() - 1]);
                    gridTextValue.setText(gridTexts[PlayerSetting.getGridText()]);
                    gridCornerValue.setText(gridCorners[PlayerSetting.getGridCorner()]);
                    gridGapValue.setText(gridGaps[gridGapIndex()]);
                    imageSizeValue.setText(imageSizes[PlayerSetting.getSize()]);
                    RefreshEvent.size();
                    com.fongmi.android.tv.utils.Notify.show(R.string.grid_reset_done);
                })
                .create();
        dialog.show();
        LightDialog.apply(dialog);
    }

    private android.content.Context dialogCtx;

    /** 内容行与面板同源：以当前全局主题对应的弹窗主题构建/取色（F-4，不再恒按浅色弹窗）。 */
    private android.content.Context dialogContext() {
        if (dialogCtx == null) dialogCtx = new android.view.ContextThemeWrapper(requireContext(),
                com.fongmi.android.tv.ui.theme.ThemeEngine.dialogThemeRes());
        return dialogCtx;
    }

    private int dialogColor(int attr) {
        android.util.TypedValue value = new android.util.TypedValue();
        if (dialogContext().getTheme().resolveAttribute(attr, value, true)) return value.data;
        return Color.BLACK;
    }

    private int dp(int value) {
        return ResUtil.dp2px(value);
    }
}
