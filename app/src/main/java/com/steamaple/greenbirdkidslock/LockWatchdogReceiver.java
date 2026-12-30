package com.steamaple.greenbirdkidslock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * 看门狗广播接收器（1:1 对应题了个题 LegacyWatchdogReceiver）
 * 接收定时闹钟广播，检查服务存活状态，异常死亡则自动拉起
 */
public class LockWatchdogReceiver extends BroadcastReceiver {
    public static final String ACTION_WATCHDOG = "com.steamaple.hehusuo.ACTION_WATCHDOG";
    private static final String TAG = "LockWatchdogReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_WATCHDOG.equals(intent.getAction())) {
            return;
        }
        Log.i(TAG, "收到看门狗广播，检查服务状态");

        // 服务未运行则自动拉起
        if (!isServiceRunning(context, LockService.class.getName())) {
            Log.i(TAG, "服务已死亡，自动拉起");
            LockServiceStarter.start(context);
        } else {
            Log.i(TAG, "服务运行正常");
        }
    }

    /**
     * 检测指定服务是否正在运行
     */
    private boolean isServiceRunning(Context context, String serviceName) {
        android.app.ActivityManager am = (android.app.ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return false;
        for (android.app.ActivityManager.RunningServiceInfo service : am.getRunningServices(Integer.MAX_VALUE)) {
            if (serviceName.equals(service.service.getClassName())) {
                return true;
            }
        }
        return false;
    }
}
