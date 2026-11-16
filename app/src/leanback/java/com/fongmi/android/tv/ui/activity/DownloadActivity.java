package com.fongmi.android.tv.ui.activity;

import android.content.Context;
import android.net.Uri;

/**
 * leanback 同构桩（功能补全批）：TV 端不做海阔下载页（liam 定 TV 除外），
 * 本类仅为 main 源集 utils/download/DownloadManager 的跨变体编译同构——
 * 它只调用 getDownloadDirUri 取用户已设的下载目录（纯 SharedPreferences 读，
 * 与 mobile 真页同 PREFS/键名/语义）；TV 无任何写入口，恒返回 null，
 * DownloadManager 随之回落默认目录逻辑。不注册 Manifest、无 UI。
 */
public class DownloadActivity {

    private static final String PREFS = "xingchen";
    private static final String KEY_DIR_URI = "xingchen.download_dir_uri";

    public static Uri getDownloadDirUri(Context context) {
        String s = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_DIR_URI, "");
        return (s == null || s.isEmpty()) ? null : Uri.parse(s);
    }
}
