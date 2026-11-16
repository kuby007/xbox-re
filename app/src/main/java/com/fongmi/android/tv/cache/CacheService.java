package com.fongmi.android.tv.cache;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * 缓存下载前台服务（仅 mobile 清单声明）：只承载进程优先级与常驻通知，
 * 下载执行仍在 CacheEngine 的线程池里——服务在，退出详情/播放/首页都不停；
 * 无进行中任务时引擎调 stop() 撤服务。通知内容（总体进度）由引擎统一构建。
 * 启停模式照 ManageService：ContextCompat.startForegroundService + stopWithTask=false。
 */
public class CacheService extends Service {

    private static volatile CacheService instance;

    public static void start(Context context) {
        try {
            ContextCompat.startForegroundService(context, new Intent(context, CacheService.class));
        } catch (Exception ignored) {
            // 后台启动受限等场景降级：任务仍在引擎线程池执行，只是没有前台优先级
        }
    }

    public static void stop(Context context) {
        try {
            context.stopService(new Intent(context, CacheService.class));
        } catch (Exception ignored) {
        }
    }

    /** 刷新常驻通知的总体进度（服务未运行时无操作）。 */
    public static void refresh() {
        CacheService service = instance;
        if (service != null) service.postNotification();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification notification = CacheEngine.get().buildNotification(this);
        if (notification == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startForegroundCompat(notification);
        // 进程被系统杀后若服务被重建，引擎任务表靠 App 启动流程的 resumeRestored 恢复；
        // 这里返回 STICKY 让系统尽量把服务拉回来，onStartCommand 无任务时自停。
        return START_STICKY;
    }

    private void postNotification() {
        Notification notification = CacheEngine.get().buildNotification(this);
        if (notification == null) {
            stopSelf();
            return;
        }
        startForegroundCompat(notification);
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(CacheEngine.NOTIFY_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(CacheEngine.NOTIFY_ID, notification);
        }
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
