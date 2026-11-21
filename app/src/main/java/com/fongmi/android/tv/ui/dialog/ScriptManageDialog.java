package com.fongmi.android.tv.ui.dialog;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

/**
 * 脚本管理入口（兼容旧调用点）：内容已并入统一管理卡（UnifiedManageDialog 的
 * 脚本管理卡 ScriptManageCardFragment），本类只做落点转发，UM-4 入口统一后下线。
 */
public final class ScriptManageDialog {

    private ScriptManageDialog() {
    }

    public static void show(Fragment fragment) {
        show(fragment.requireActivity(), null);
    }

    public static void show(FragmentActivity activity, Runnable callback) {
        UnifiedManageDialog.show(activity, UnifiedManageDialog.CARD_SCRIPT, callback);
    }
}
