package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentTransaction;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.databinding.DialogUnifiedManageBinding;
import com.fongmi.android.tv.ui.theme.ThemeEngine;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.HashMap;
import java.util.Map;

/**
 * 统一管理卡宿主：一个卡片装三张分卡，底部切换行取代原各弹窗的确定/取消行；
 * 切换行从左到右为 接口管理 / 脚本管理 / 站点管理（胶囊按钮，规格同原版脚本
 * 管理底部按钮行），关闭走各卡标题行的关闭钮。所有操作即时生效，关闭时统一
 * 收尾（各卡 commitOnClose + 入口回调）。窗口规格与原脚本管理弹窗一致
 * （96% 宽、高随横竖屏）。宿主持有一份「焦点接口 url」：切卡时带过去，
 * 卡1 换焦点、卡3 换管理对象都经它同步。
 */
public final class UnifiedManageDialog extends BaseAlertDialog {

    public static final int CARD_INTERFACE = 0;
    public static final int CARD_LOCALIZE = 1;
    public static final int CARD_SCRIPT = 2;

    /** 切换行从左到右：接口管理 / 脚本管理 / 站点管理。 */
    private static final int[] TAB_CARDS = {CARD_INTERFACE, CARD_SCRIPT, CARD_LOCALIZE};

    private DialogUnifiedManageBinding binding;
    private Runnable closeCallback;
    /** 打开时的当前接口 url 与「当前接口内容被改动」标记：关闭回调（首页重载）只在两者之一成立时才跑，
     *  无改动关闭不刷新首页（用户反馈：从首页按钮开卡、没动任何东西、关掉却整页刷新）。 */
    private String openedUrl;
    private boolean homeChanged;
    private int initialCard = CARD_LOCALIZE;
    private int currentCard = -1;
    /** 实例重建（旋转/回收恢复）时从 savedState 读回的当前分卡，-1 = 无。 */
    private int restoredCard = -1;
    private final Map<Integer, Fragment> fragments = new HashMap<>();
    private final Map<Integer, MaterialButton> tabButtons = new HashMap<>();
    /** 本地化候选队列（接口 url，去重保序；仅会话内，站点管理卡消费）。 */
    private final java.util.List<String> localizeQueue = new java.util.ArrayList<>();
    /** 焦点接口 url：切卡时带过去（卡1 焦点 / 卡3 管理对象经它同步）。 */
    private String focusUrl;
    /** 脚本文件夹定位：外部入口（切换列表编辑键 / 点播导入脚本 / 切站编辑）指定卡2 打开时聚焦的文件夹。 */
    private String scriptFocusDir;

    /** 接口管理卡「加入本地」：把接口 url 攒进本地化候选队列（不自动跳卡）。 */
    public void enqueueLocalize(java.util.List<String> urls) {
        for (String url : urls) if (url != null && !localizeQueue.contains(url)) localizeQueue.add(url);
    }

    /** 站点管理卡读取候选队列。 */
    public java.util.List<String> localizeQueue() {
        return new java.util.ArrayList<>(localizeQueue);
    }

    /** 记录焦点接口（卡1 换焦点、卡3 换管理对象时调用）。 */
    public void setFocusUrl(String url) {
        focusUrl = url;
    }

    /** 当前焦点接口 url（可能为 null：尚未选过）。 */
    public String focusUrl() {
        return focusUrl;
    }

    /** 记录脚本文件夹定位（卡2 消费）。 */
    public void setScriptFocusDir(String dir) {
        scriptFocusDir = dir;
    }

    /** 当前脚本文件夹定位（可能为 null：未指定）。 */
    public String scriptFocusDir() {
        return scriptFocusDir;
    }

    public static void show(FragmentActivity activity, int card, Runnable callback) {
        show(activity, card, null, null, callback);
    }

    /**
     * 带定位的打开：focusUrl 把卡1/卡3 精确落到该接口，scriptDir 把卡2 精确落到
     * 该脚本文件夹（切换列表的行内管理键、点播导入脚本、切站编辑都走这里）。
     * 定位必须在 show 之前写入字段——子卡在 show 期间就完成首帧初始化。
     */
    public static void show(FragmentActivity activity, int card, String focusUrl, String scriptDir, Runnable callback) {
        UnifiedManageDialog existing = find(activity);
        if (existing != null) {
            if (focusUrl != null) existing.setFocusUrl(focusUrl);
            if (scriptDir != null) existing.setScriptFocusDir(scriptDir);
            existing.openedUrl = VodConfig.getUrl();
            existing.homeChanged = false;
            existing.switchTo(card);
            return;
        }
        UnifiedManageDialog dialog = new UnifiedManageDialog();
        dialog.initialCard = card;
        dialog.closeCallback = callback;
        dialog.focusUrl = focusUrl;
        dialog.scriptFocusDir = scriptDir;
        dialog.openedUrl = VodConfig.getUrl();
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
        if (savedInstanceState != null) restoredCard = savedInstanceState.getInt("um_current_card", -1);
        configureWindow(dialog);
        return dialog;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("um_current_card", currentCard);
    }

    private void configureWindow(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        Window window = dialog.getWindow();
        WindowManager.LayoutParams params = window.getAttributes();
        // 底部上弹片：全宽、屏高 2/3、贴底（用户定版形态，取代原居中大卡）。
        params.width = ResUtil.getScreenWidth(requireContext());
        params.height = (int) (ResUtil.getScreenHeight(requireContext()) * 2f / 3f);
        params.gravity = Gravity.BOTTOM;
        params.windowAnimations = R.style.UmSheetAnimation;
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
        // 只在首次启动（或重建恢复）时落卡：onStart 在每次回到前台都会重跑，
        // 无条件切回初始卡会把用户已切走的分卡弹回去，看着像误触了底部按钮
        // （复现：卡里切到别的界面/应用再返回，分卡自己跳了）。
        if (currentCard == -1) switchTo(restoredCard >= 0 ? restoredCard : initialCard);
    }

    @Override
    protected void initView() {
        for (int i = 0; i < TAB_CARDS.length; i++) binding.tabs.addView(makeTab(TAB_CARDS[i], i == 0));
        styleTabs();
    }

    /** 分卡在关闭收尾里真重载了当前接口时调用：首页需要跟着刷新。 */
    public void markHomeChanged() {
        homeChanged = true;
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        Fragment script = fragments.get(CARD_SCRIPT);
        if (script instanceof ScriptManageCardFragment) ((ScriptManageCardFragment) script).commitOnClose();
        Fragment localize = fragments.get(CARD_LOCALIZE);
        if (localize instanceof InterfaceLocalizeCardFragment) ((InterfaceLocalizeCardFragment) localize).commitOnClose();
        // 关闭回调只在「当前接口被切换」或「当前接口内容被改动并重载」时执行，无改动关闭不刷新首页。
        String now = VodConfig.getUrl();
        boolean urlChanged = openedUrl == null ? now != null : !openedUrl.equals(now);
        if (closeCallback != null && (homeChanged || urlChanged)) closeCallback.run();
    }

    /** 实例重建后子 Fragment 由 FragmentManager 自行恢复，先按 tag 认领回登记表。 */
    private void adoptRestoredCards() {
        for (int c : TAB_CARDS) {
            if (fragments.containsKey(c)) continue;
            Fragment f = getChildFragmentManager().findFragmentByTag("card" + c);
            if (f != null) fragments.put(c, f);
        }
    }

    /** 切换分卡：已建的卡 show/hide 保状态，未建的按需创建。 */
    public void switchTo(int card) {
        if (binding == null || card == currentCard) return;
        adoptRestoredCards();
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

    /**
     * 切换按钮 = 原版脚本管理底部按钮行的胶囊规格：等宽（weight 1）、高 40dp、
     * 颗间 12dp；选中填充主题色（dialog_primary_button_*），未选描边
     * （dialog_outlined_button_*）。颜色在 styleTabs 里按选中态套。
     */
    private MaterialButton makeTab(int card, boolean first) {
        MaterialButton tab = new MaterialButton(requireContext());
        tab.setText(textFor(card));
        tab.setTextSize(14);
        tab.setAllCaps(false);
        tab.setSingleLine(true);
        tab.setFocusable(true);
        tab.setMinWidth(0);
        tab.setMinHeight(0);
        tab.setInsetTop(0);
        tab.setInsetBottom(0);
        // 默认填充按钮自带 24dp 横向内距，三等分胶囊里会把第四个字挤掉——收到 10dp
        tab.setPadding(ResUtil.dp2px(10), 0, ResUtil.dp2px(10), 0);
        tab.setCornerRadius(ResUtil.dp2px(20));
        tab.setOnClickListener(v -> switchTo(card));
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(0, ResUtil.dp2px(40), 1f);
        if (!first) lp.setMarginStart(ResUtil.dp2px(12));
        tab.setLayoutParams(lp);
        tabButtons.put(card, tab);
        return tab;
    }

    private void styleTabs() {
        for (int card : TAB_CARDS) {
            MaterialButton tab = tabButtons.get(card);
            if (tab == null) continue;
            boolean selected = card == currentCard;
            if (selected) {
                tab.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.dialog_primary_button_bg)));
                tab.setTextColor(ContextCompat.getColor(requireContext(), R.color.dialog_primary_button_text));
                tab.setStrokeWidth(0);
            } else {
                tab.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.dialog_outlined_button_bg)));
                tab.setTextColor(ContextCompat.getColor(requireContext(), R.color.dialog_outlined_button_text));
                tab.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.dialog_outlined_button_stroke)));
                tab.setStrokeWidth(ResUtil.dp2px(1));
            }
        }
    }

    private static int textFor(int card) {
        switch (card) {
            case CARD_SCRIPT:
                return R.string.script_manage;
            case CARD_INTERFACE:
                return R.string.iface_manage;
            default:
                return R.string.um_tab_sites;
        }
    }
}
