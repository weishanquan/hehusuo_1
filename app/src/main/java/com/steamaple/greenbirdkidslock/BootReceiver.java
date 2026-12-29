package com.steamaple.greenbirdkidslock;

import android.app.ActivityManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

/**
 * 开机自启动与系统心跳接收器。
 * - 开机/应用更新：注册看门狗、恢复锁屏、尝试重连无障碍
 * - 屏幕亮屏/分钟心跳：低版本兜底拉活，检查守护服务与无障碍状态
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        Log.i(TAG, "收到广播: " + action);
        if (action == null) return;

        // ========== 1. 心跳类事件：只做巡检拉活，不执行锁屏 ==========
        boolean isHeartbeat = Intent.ACTION_SCREEN_ON.equals(action)
                || Intent.ACTION_TIME_TICK.equals(action);
        if (isHeartbeat) {
            // 检查守护服务是否存活，死亡则重启
            if (!isServiceRunning(context, LockService.class.getName())) {
                startLockService(context);
                Log.i(TAG, "心跳巡检：守护服务已重启");
            }
            // 尝试重连无障碍服务
            if (isAccessibilityEnabled(context)) {
                triggerAccessibilityRebind(context);
            }
            return;
        }

        // ========== 2. 开机/应用更新事件：执行完整恢复逻辑 ==========
        boolean isBoot = action.equals(Intent.ACTION_BOOT_COMPLETED)
                || action.equals("android.intent.action.QUICKBOOT_POWERON")
                || action.equals("com.android.intent.action.BOOT_COMPLETED");
        boolean isPackageReplace = Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);

        if (!isBoot && !isPackageReplace) return;

        // 开机/更新第一时间启动前台常驻服务，保证通知栏存活
        startLockService(context);

        // 重新注册看门狗任务
        try {
            JobScheduler js = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) {
                js.cancel(WatchdogJobService.JOB_ID);
                ComponentName service = new ComponentName(context, WatchdogJobService.class);
                JobInfo job = new JobInfo.Builder(WatchdogJobService.JOB_ID, service)
                        .setPeriodic(5 * 60 * 1000L)
                        .setPersisted(true)
                        .setRequiresDeviceIdle(false)
                        .setRequiresCharging(false)
                        .build();
                int result = js.schedule(job);
                if (result == JobScheduler.RESULT_SUCCESS) {
                    Log.i(TAG, "看门狗任务重新注册成功");
                } else {
                    Log.e(TAG, "看门狗任务注册失败");
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "调度看门狗异常", e);
        }

        // 延迟5秒检测无障碍状态，触发重连
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (isAccessibilityEnabled(context)) {
                Log.d(TAG, "无障碍开关已开启，触发服务重连");
                triggerAccessibilityRebind(context);
            }
        }, 5000);

        // 仅开机事件执行锁屏逻辑
        if (isBoot) {
            // ========== 新增：开机先启动常驻前台服务 ==========
    try {
        Intent serviceIntent = new Intent(context, LockService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent);
        } else {
            context.startService(serviceIntent);
        }
    } catch (Exception e) {
        Log.e(TAG, "开机启动前台服务失败", e);
    }
            PrefManager pref = new PrefManager(context);
            if (!pref.isChildMode()) {
                Log.i(TAG, "家长模式，开机不弹锁屏");
                return;
            }
            if (pref.isLocked()) {
                Log.i(TAG, "设备已锁定，开机恢复锁屏");
                pref.setHomeAliasEnabled(context, true);
                startLockService(context);
                startLockUi(context);
                return;
            }
            if (pref.isAutoStart()) {
                Log.i(TAG, "孩子模式开机自启，立即锁屏");
                pref.setLocked(true);
                pref.setHomeAliasEnabled(context, true);
                pref.stopTimer();
                startLockService(context);
                startLockUi(context);
            }
        }
    }

    // ========== 工具方法：检测服务是否正在运行 ==========
    private boolean isServiceRunning(Context context, String serviceName) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return false;
        for (ActivityManager.RunningServiceInfo service : am.getRunningServices(Integer.MAX_VALUE)) {
            if (serviceName.equals(service.service.getClassName())) {
                return true;
            }
        }
        return false;
    }

    // ========== 工具方法：检测无障碍开关是否已开启 ==========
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

    // ========== 工具方法：触发系统重新绑定无障碍服务 ==========
    private void triggerAccessibilityRebind(Context context) {
        try {
            Intent intent = new Intent(Intent.ACTION_PACKAGE_CHANGED);
            intent.setData(Uri.parse("package:" + context.getPackageName()));
            context.sendBroadcast(intent);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ========== 原有方法：启动锁屏界面 ==========
    private void startLockUi(Context context) {
        Intent lockIntent = new Intent(context, LockScreenActivity.class);
        lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK
                | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        try {
            context.startActivity(lockIntent);
        } catch (Exception e) {
            Log.e(TAG, "开机启动锁屏界面失败", e);
        }
    }

    // ========== 原有方法：启动锁屏守护服务 ==========
    private void startLockService(Context context) {
        Intent serviceIntent = new Intent(context, LockService.class);
        serviceIntent.putExtra("action", "start_timer");
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent);
            } else {
                context.startService(serviceIntent);
            }
        } catch (Exception e) {
            Log.e(TAG, "启动锁屏服务失败", e);
        }
    }
}
