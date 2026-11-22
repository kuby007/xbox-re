package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Util;
import com.fongmi.android.tv.ui.helper.TouchOptimizationHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textview.MaterialTextView;

public final class LightDialog {

    private LightDialog() {
    }

    /** 代码查看/编辑窗共用：把代码框撑到屏高约 55%——整份接口 JSON 这类长文本在固定小框里没法看。 */
    public static void fitCodeArea(View codeView) {
        ViewGroup.LayoutParams lp = codeView.getLayoutParams();
        if (lp == null) return;
        lp.height = (int) (ResUtil.getScreenHeight(codeView.getContext()) * 0.55f);
        codeView.setLayoutParams(lp);
        // 打开必须从第一行开始：setText 后光标默认落在文末，弹窗聚焦又会把文本往下滚，
        // 首行被顶出可视区（四个查看代码调用点同病）。等首轮布局（聚焦滚动已发生）后再归零。
        codeView.post(() -> {
            if (codeView instanceof android.widget.EditText) ((android.widget.EditText) codeView).setSelection(0);
            codeView.scrollTo(0, 0);
        });
    }

    public static void apply(AlertDialog dialog) {
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        TouchOptimizationHelper.sync(dialog);
        Drawable background = ContextCompat.getDrawable(dialog.getContext(), R.drawable.shape_shell_proxy_dialog);
        if (background == null) return;
        int verticalInset = (int) (dialog.getContext().getResources().getDisplayMetrics().density * 24);
        window.setBackgroundDrawable(new InsetDrawable(background, 0, verticalInset, 0, verticalInset));
        if (Util.isLeanback()) applyAlertWindow(dialog, window);
    }

    static int resolveAlertWidth(int screenWidth, int screenHeight) {
        boolean landscape = screenWidth >= screenHeight;
        float widthFactor = landscape ? 0.52f : 0.9f;
        int designWidth = landscape ? 960 : 540;
        int designHeight = landscape ? 540 : 960;
        float scale = Math.min(screenWidth / (float) designWidth, screenHeight / (float) designHeight);
        return Math.min(Math.round(screenWidth * widthFactor), Math.round(560 * scale));
    }

    static int resolveAlertListMaxHeight(int screenHeight) {
        return Math.round(screenHeight * 0.58f);
    }

    static int resolveAlertWindowMaxHeight(int screenHeight) {
        return Math.round(screenHeight * 0.82f);
    }

    static int resolveAlertWindowHeight(int currentHeight, int currentListHeight, int desiredListHeight, int maxHeight) {
        return Math.min(maxHeight, currentHeight - currentListHeight + desiredListHeight);
    }

    private static void applyAlertWindow(AlertDialog dialog, Window window) {
        Context context = dialog.getContext();
        int screenWidth = ResUtil.getScreenWidth(context);
        int screenHeight = ResUtil.getScreenHeight(context);
        int width = resolveAlertWidth(screenWidth, screenHeight);
        window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        ListView list = dialog.getListView();
        if (list == null) return;
        int listMaxHeight = resolveAlertListMaxHeight(screenHeight);
        int windowMaxHeight = resolveAlertWindowMaxHeight(screenHeight);
        list.post(() -> resizeAlertList(dialog, window, list, width, listMaxHeight, windowMaxHeight));
    }

    private static void resizeAlertList(AlertDialog dialog, Window window, ListView list, int windowWidth, int listMaxHeight, int windowMaxHeight) {
        if (!dialog.isShowing()) return;
        ListAdapter adapter = list.getAdapter();
        if (adapter == null || adapter.getCount() == 0) return;
        int widthSpec = View.MeasureSpec.makeMeasureSpec(windowWidth, View.MeasureSpec.AT_MOST);
        int contentHeight = list.getListPaddingTop() + list.getListPaddingBottom();
        int measuredItems = 0;
        while (measuredItems < adapter.getCount() && contentHeight < listMaxHeight) {
            View item = adapter.getView(measuredItems, null, list);
            item.measure(widthSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            contentHeight += item.getMeasuredHeight();
            measuredItems++;
        }
        contentHeight += Math.max(0, measuredItems - 1) * list.getDividerHeight();
        if (measuredItems < adapter.getCount()) contentHeight = listMaxHeight;
        int listHeight = Math.min(contentHeight, listMaxHeight);
        int windowHeight = resolveAlertWindowHeight(window.getDecorView().getHeight(), list.getHeight(), listHeight, windowMaxHeight);
        ViewGroup.LayoutParams params = list.getLayoutParams();
        params.height = listHeight;
        list.setLayoutParams(params);
        window.setLayout(windowWidth, windowHeight);
    }

    public static Dialog create(Context context, CharSequence title, View content) {
        return create(context, title, content, null, null, null, null);
    }

    public static Dialog create(Context context, CharSequence title, View content, float landFactor, float portFactor, int maxDp) {
        return createInternal(context, title, content, null, null, null, null, null, null, landFactor, portFactor, maxDp);
    }

    public static Dialog create(Context context, CharSequence title, View content, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative) {
        return create(context, title, content, positive, onPositive, negative, onNegative, null, null);
    }

    public static Dialog create(Context context, CharSequence title, View content, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative, String neutral, View.OnClickListener onNeutral) {
        return createInternal(context, title, content, positive, onPositive, negative, onNegative, neutral, onNeutral, 0.52f, 0.9f, 560);
    }

    private static Dialog createInternal(Context context, CharSequence title, View content, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative, String neutral, View.OnClickListener onNeutral, float landFactor, float portFactor, int maxDp) {
        Context themed = themedContext(context);
        Dialog dialog = new Dialog(themed);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(root(themed, title, content, positive, listener(dialog, onPositive), negative, listener(dialog, onNegative), neutral, listener(dialog, onNeutral)));
        dialog.setCanceledOnTouchOutside(true);
        // 窗口参数必须在 show 之前定好：窗口是居中的，若等 onShow 再改尺寸，
        // 首帧会以默认尺寸居中、随后整体位移，表现为「弹窗跳一下」。
        applyWindow(dialog, themed, landFactor, portFactor, maxDp);
        // 幂等兜底（旋转 / 窗口重建后同值重算，不会产生可见跳变）。
        dialog.setOnShowListener(d -> applyWindow(dialog, themed, landFactor, portFactor, maxDp));
        return dialog;
    }

    /** 供调用方在 inflate 弹窗内容时使用：与 create() 相同的主题包装（阶段 D-1）。 */
    public static Context context(Context context) {
        return themedContext(context);
    }

    /**
     * 弹窗上下文按当前全局主题包装（阶段 D-1：弹窗跟随主题）：
     * 默认主题 → 既有浅色弹窗主题（观感不变）；静态主题 → 该主题的弹窗主题。
     * 豁免界面（播放器/投屏/海阔/Lab/Crash）保持浅色原设计，与 ThemeEngine 豁免名单一致。
     */
    private static Context themedContext(Context context) {
        Activity activity = activityOf(context);
        if (activity != null && ThemeEngine.isPlayerScreen(activity)) return new ContextThemeWrapper(context, R.style.Theme_WebHTV_LightDialog);
        return new ContextThemeWrapper(context, ThemeEngine.dialogThemeRes());
    }

    private static Activity activityOf(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    private static View.OnClickListener listener(Dialog dialog, View.OnClickListener listener) {
        return view -> {
            if (listener != null) listener.onClick(view);
            else dialog.dismiss();
        };
    }

    private static View root(Context context, CharSequence title, View content, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative, String neutral, View.OnClickListener onNeutral) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.shape_shell_proxy_dialog);
        int actionCount = (positive == null ? 0 : 1) + (negative == null ? 0 : 1) + (neutral == null ? 0 : 1);
        int vertical = ResUtil.dp2px(24);
        int horizontal = ResUtil.dp2px(actionCount >= 3 ? 18 : 24);
        root.setPadding(horizontal, vertical, horizontal, vertical);

        if (title != null) {
            MaterialTextView titleView = new MaterialTextView(context);
            titleView.setText(title);
            titleView.setTextColor(MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, Color.parseColor("#202124")));
            titleView.setTextSize(18);
            titleView.setGravity(Gravity.CENTER_VERTICAL);
            root.addView(titleView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if (content != null) {
            LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            contentParams.topMargin = title == null ? 0 : ResUtil.dp2px(16);
            root.addView(content, contentParams);
        }

        if (positive != null || negative != null || neutral != null) root.addView(actions(context, positive, onPositive, negative, onNegative, neutral, onNeutral), actionParams());
        return root;
    }

    private static LinearLayout actions(Context context, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative, String neutral, View.OnClickListener onNeutral) {
        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        int count = (positive == null ? 0 : 1) + (negative == null ? 0 : 1) + (neutral == null ? 0 : 1);
        boolean compact = count >= 3;
        int index = 0;
        if (neutral != null) actions.addView(button(context, neutral, false, onNeutral, compact, index++ == 0));
        if (negative != null) actions.addView(button(context, negative, false, onNegative, compact, index++ == 0));
        if (positive != null) actions.addView(button(context, positive, true, onPositive, compact, index == 0));
        return actions;
    }

    private static LinearLayout.LayoutParams actionParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = ResUtil.dp2px(18);
        return params;
    }

    private static MaterialButton button(Context context, String text, boolean primary, View.OnClickListener listener, boolean compact, boolean first) {
        MaterialButton button = new MaterialButton(context);
        button.setAllCaps(false);
        button.setText(text);
        button.setSingleLine(true);
        button.setMaxLines(1);
        button.setEllipsize(null);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(compact ? 14 : 15);
        button.setIncludeFontPadding(false);
        button.setPadding(ResUtil.dp2px(compact ? 12 : 16), 0, ResUtil.dp2px(compact ? 12 : 16), 0);
        if (compact) TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(button, 10, 14, 1, TypedValue.COMPLEX_UNIT_SP);
        button.setMinWidth(ResUtil.dp2px(compact ? 64 : 88));
        button.setMinimumWidth(0);
        button.setMinHeight(ResUtil.dp2px(compact ? 36 : 40));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(ResUtil.dp2px(6));
        button.setFocusable(true);
        button.setFocusableInTouchMode(Util.isLeanback());
        button.setTextColor(ContextCompat.getColorStateList(context, primary ? R.color.dialog_primary_button_text : R.color.dialog_outlined_button_text));
        button.setBackgroundTintList(ContextCompat.getColorStateList(context, primary ? R.color.dialog_primary_button_bg : R.color.dialog_outlined_button_bg));
        button.setStrokeColor(ContextCompat.getColorStateList(context, R.color.dialog_outlined_button_stroke));
        button.setStrokeWidth(primary ? 0 : ResUtil.dp2px(1));
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ResUtil.dp2px(compact ? 36 : 40));
        params.leftMargin = first ? 0 : ResUtil.dp2px(compact ? 6 : 12);
        button.setLayoutParams(params);
        return button;
    }

    private static void applyWindow(Dialog dialog, Context context, float landFactor, float portFactor, int maxDp) {
        Window window = dialog.getWindow();
        if (window == null) return;
        WindowManager.LayoutParams params = window.getAttributes();
        boolean land = ResUtil.isLand(context);
        params.width = Math.min(Math.round(ResUtil.getScreenWidth(context) * (land ? landFactor : portFactor)), ResUtil.dp2px(maxDp));
        params.height = WindowManager.LayoutParams.WRAP_CONTENT;
        params.dimAmount = 0.58f;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
    }
}
