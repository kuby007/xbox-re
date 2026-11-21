package com.fongmi.android.tv.ui.dialog;

import androidx.fragment.app.FragmentActivity;

/**
 * 接口管理入口（兼容旧调用点）：内容已并入统一管理卡（UnifiedManageDialog 的
 * 本地化管理卡 InterfaceLocalizeCardFragment），本类只做落点转发，UM-4 入口统一后下线。
 */
public final class InterfaceManageDialog {

    private InterfaceManageDialog() {
    }

    public static void show(FragmentActivity activity, Runnable callback) {
        UnifiedManageDialog.show(activity, UnifiedManageDialog.CARD_LOCALIZE, callback);
    }
}
