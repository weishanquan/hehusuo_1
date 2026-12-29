package com.steamaple.greenbirdkidslock;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

public class WatchdogJobService extends JobService {
    private static final String TAG = "WatchdogJobService";
    public static final int JOB_ID = 1001;

    @Override
    public boolean onStartJob(JobParameters params) {
        Log.i(TAG, "看门狗巡检开始");

        // ========== 原有逻辑：检查并重启守护服务 ==========
        if (!isServiceRunning(this, LockService.class.getName())) {
            restartLockService(this);
            Log.i(TAG, "守护服务已死亡，已触发重启");
        }

        // ========== 新增：无障碍服务状态检测与重连 ==========
        if (isAccessibilityEnabled(this)) {
            Log.i(TAG, "无障碍开关已开启，尝试触发服务重连");
            triggerAccessibilityRebind(this);
        }

        jobFinished(params, false);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true; // 任务中断后自动重试
    }

    // ========== 原有工具方法：判断服务是否运行 ==========
    private boolean isServiceRunning(Context context, String serviceName) {
        android.app.ActivityManager am = (android.app.ActivityManager) 
                context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return false;
        for (android.app.ActivityManager.RunningServiceInfo service : 
                am.getRunningServices(Integer.MAX_VALUE)) {
            if (serviceName.equals(service.service.getClassName())) {
                return true;
            }
        }
        return false;
    }

    // ========== 原有工具方法：重启锁屏守护服务 ==========
    private void restartLockService(Context context) {
        Intent serviceIntent = new Intent(context, LockService.class);
        serviceIntent.putExtra("action", "start_timer");
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent);
            } else {
                context.startService(serviceIntent);
            }
        } catch (Exception e) {
            Log.e(TAG, "重启守护服务失败", e);
        }
    }

    // ========== 新增：检测本应用无障碍开关是否已开启 ==========
    private boolean isAccessibilityEnabled(Context context) {
        int enabled = 0;
        try {
            enabled = Settings.Secure.getInt(
                    context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED);
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (enabled != 1) return false;

        String services = Settings.Secure.getString(
                context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (services == null) return false;

        String myService = context.getPackageName() + "/.KidsLockAccessibilityService";
        return services.toLowerCase().contains(myService.toLowerCase());
    }

    // ========== 新增：触发系统重新绑定无障碍服务 ==========
    private void triggerAccessibilityRebind(Context context) {
        try {
            // 发送包变更广播，让系统重新扫描本应用组件，触发无障碍重绑定
            Intent intent = new Intent(Intent.ACTION_PACKAGE_CHANGED);
            intent.setData(Uri.parse("package:" + context.getPackageName()));
            context.sendBroadcast(intent);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
