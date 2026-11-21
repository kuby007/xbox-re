package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentTransaction;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.DialogUnifiedManageBinding;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textview.MaterialTextView;

import java.util.HashMap;
import java.util.Map;

/**
 * 统一管理卡宿主：一个卡片装三张分卡（接口管理 / 本地化管理 / 脚本管理），底部
 * 切换行取代原各弹窗的确定/取消行；所有操作即时生效，关闭时统一收尾（各卡
 * commitOnClose + 入口回调）。窗口规格与原脚本管理弹窗一致（96% 宽、高随横竖屏）。
 * 三卡均已接入（UM-2）；宿主另持有本地化候选队列（接口管理卡「加入本地」写入，
 * 本地化管理卡在 UM-3 消费），队列仅会话内有效，不落盘。
 */
public final class UnifiedManageDialog extends BaseAlertDialog {

    public static final int CARD_INTERFACE = 0;
    public static final int CARD_LOCALIZE = 1;
    public static final int CARD_SCRIPT = 2;

    /** 当前已接入的卡（按切换行从左到右的顺序）。 */
    private static final int[] TAB_CARDS = {CARD_INTERFACE, CARD_LOCALIZE, CARD_SCRIPT};

    private DialogUnifiedManageBinding binding;
    private Runnable closeCallback;
    private int initialCard = CARD_LOCALIZE;
    private int currentCard = -1;
    private final Map<Integer, Fragment> fragments = new HashMap<>();
    private final Map<Integer, AppCompatImageView> tabIcons = new HashMap<>();
    private final Map<Integer, MaterialTextView> tabTexts = new HashMap<>();
    /** 本地化候选队列（接口 url，去重保序；仅会话内，UM-3 由本地化卡消费）。 */
    private final java.util.List<String> localizeQueue = new java.util.ArrayList<>();

    /** 接口管理卡「加入本地」：把接口 url 攒进本地化候选队列（不自动跳卡）。 */
    public void enqueueLocalize(java.util.List<String> urls) {
        for (String url : urls) if (url != null && !localizeQueue.contains(url)) localizeQueue.add(url);
    }

    /** 本地化卡读取候选队列（UM-3）。 */
    public java.util.List<String> localizeQueue() {
        return new java.util.ArrayList<>(localizeQueue);
    }

    public static void show(FragmentActivity activity, int card, Runnable callback) {
        UnifiedManageDialog existing = find(activity);
        if (existing != null) {
            existing.switchTo(card);
            return;
        }
        UnifiedManageDialog dialog = new UnifiedManageDialog();
        dialog.initialCard = card;
        dialog.closeCallback = callback;
        dialog.show(activity.getSupportFragmentManager(), "UnifiedManageDialog");
    }

    public static UnifiedManageDialog find(FragmentActivity activity) {
        if (activity == null) return null;
        for (Fragment f : activity.getSupportFragmentManager().getFragments())
            if (f instanceof UnifiedManageDialog && f.isAdded() && !f.isRemoving()) return (UnifiedManageDialog) f;
        return null;
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogUnifiedManageBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new MaterialAlertDialogBuilder(requireActivity(), ThemeEngine.dialogOverlayRes())
                .setView(getBinding().getRoot());
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        configureWindow(dialog);
        return dialog;
    }

    private void configureWindow(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        Window window = dialog.getWindow();
        WindowManager.LayoutParams params = window.getAttributes();
        boolean land = ResUtil.isLand(requireContext());
        params.width = (int) (ResUtil.getScreenWidth(requireContext()) * 0.96f);
        params.height = (int) (ResUtil.getScreenHeight(requireContext()) * (land ? 0.96f : 0.90f));
        params.gravity = Gravity.CENTER;
        window.setBackgroundDrawable(new ColorDrawable(ContextCompat.getColor(requireContext(), R.color.transparent)));
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
        if (binding != null) {
            ViewGroup.LayoutParams lp = binding.getRoot().getLayoutParams();
            if (lp == null) lp = new ViewGroup.LayoutParams(params.width, params.height);
            lp.width = params.width;
            lp.height = params.height;
            binding.getRoot().setLayoutParams(lp);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        configureWindow(getDialog());
        switchTo(initialCard);
    }

    @Override
    protected void initView() {
        for (int card : TAB_CARDS) binding.tabs.addView(makeTab(card));
        styleTabs();
    }

    @Override
    protected void initEvent() {
        binding.closeBtn.setOnClickListener(v -> dismiss());
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        Fragment script = fragments.get(CARD_SCRIPT);
        if (script instanceof ScriptManageCardFragment) ((ScriptManageCardFragment) script).commitOnClose();
        Fragment localize = fragments.get(CARD_LOCALIZE);
        if (localize instanceof InterfaceLocalizeCardFragment) ((InterfaceLocalizeCardFragment) localize).commitOnClose();
        if (closeCallback != null) closeCallback.run();
    }

    /** 切换分卡：已建的卡 show/hide 保状态，未建的按需创建。 */
    public void switchTo(int card) {
        if (binding == null || card == currentCard) return;
        Fragment target = fragments.get(card);
        FragmentTransaction tx = getChildFragmentManager().beginTransaction();
        if (target == null) {
            target = createCard(card);
            fragments.put(card, target);
            tx.add(R.id.cardContainer, target, "card" + card);
        }
        for (Map.Entry<Integer, Fragment> e : fragments.entrySet())
            tx = e.getKey() == card ? tx.show(e.getValue()) : tx.hide(e.getValue());
        tx.commitNow();
        currentCard = card;
        styleTabs();
    }

    private Fragment createCard(int card) {
        if (card == CARD_SCRIPT) return new ScriptManageCardFragment();
        if (card == CARD_INTERFACE) return new InterfaceManageCardFragment();
        return new InterfaceLocalizeCardFragment();
    }

    private View makeTab(int card) {
        LinearLayoutCompat tab = new LinearLayoutCompat(requireContext());
        tab.setOrientation(LinearLayoutCompat.VERTICAL);
        tab.setGravity(Gravity.CENTER);
        tab.setFocusable(true);
        TypedValue tv = new TypedValue();
        if (requireContext().getTheme().resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, tv, true))
            tab.setBackgroundResource(tv.resourceId);
        AppCompatImageView icon = new AppCompatImageView(requireContext());
        icon.setImageResource(iconFor(card));
        tab.addView(icon, new LinearLayoutCompat.LayoutParams(ResUtil.dp2px(22), ResUtil.dp2px(22)));
        MaterialTextView text = new MaterialTextView(requireContext());
        text.setText(textFor(card));
        text.setTextSize(11);
        text.setSingleLine(true);
        LinearLayoutCompat.LayoutParams textLp = new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        textLp.topMargin = ResUtil.dp2px(2);
        tab.addView(text, textLp);
        tab.setOnClickListener(v -> switchTo(card));
        tab.setLayoutParams(new LinearLayoutCompat.LayoutParams(0, ResUtil.dp2px(52), 1f));
        tabIcons.put(card, icon);
        tabTexts.put(card, text);
        return tab;
    }

    private void styleTabs() {
        for (int card : TAB_CARDS) {
            boolean selected = card == currentCard;
            int color = ContextCompat.getColor(requireContext(), selected ? R.color.dialog_text_button : R.color.sync_device_subtext);
            AppCompatImageView icon = tabIcons.get(card);
            if (icon != null) icon.setColorFilter(color);
            MaterialTextView text = tabTexts.get(card);
            if (text != null) {
                text.setTextColor(color);
                text.setTypeface(null, selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            }
        }
    }

    private static int iconFor(int card) {
        switch (card) {
            case CARD_SCRIPT:
                return R.drawable.ic_popup_script;
            case CARD_INTERFACE:
                return R.drawable.ic_popup_iface;
            default:
                return R.drawable.ic_git_cloud_download;
        }
    }

    private static int textFor(int card) {
        switch (card) {
            case CARD_SCRIPT:
                return R.string.script_manage;
            case CARD_INTERFACE:
                return R.string.iface_manage;
            default:
                return R.string.um_tab_localize;
        }
    }
}
