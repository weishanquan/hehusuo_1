package com.steamaple.greenbirdkidslock;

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
 * 开机自启动接收器。
 * - 如果当前处于锁屏状态 → 直接弹锁屏界面
 * - 如果计时器正在运行 → 恢复计时（检查是否已超时）
 * - 如果启用了开机自启 → 启动计时服务
 * - 新增：应用覆盖更新后自动恢复看门狗与无障碍服务
 * - 新增：划掉任务后自救重启，恢复服务与无障碍
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";
    // 自定义：服务重启自救广播 Action
    private static final String ACTION_RESTART_SERVICE = "com.steamaple.hehusuo.RESTART_SERVICE";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        Log.i(TAG, "Boot received: " + action);
        if (action == null) return;

        // 开机类事件
        boolean isBoot = action.equals(Intent.ACTION_BOOT_COMPLETED)
                || action.equals("android.intent.action.QUICKBOOT_POWERON")
                || action.equals("com.android.intent.action.BOOT_COMPLETED");
        // 应用自身覆盖更新事件
        boolean isPackageReplace = Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);
        // 新增：任务划掉后服务自救重启事件
        boolean isServiceRestart = ACTION_RESTART_SERVICE.equals(action);

        // 非目标事件直接返回
        if (!isBoot && !isPackageReplace && !isServiceRestart) return;

        // ========== 公共逻辑：开机/更新/重启 都重新注册看门狗任务 ==========
        // 即使 setPersisted(true)，部分国产ROM重启/更新后仍可能丢失任务，主动重注册更保险
        try {
            JobScheduler js = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) {
                // 先取消已存在的同ID任务，避免重复调度
                js.cancel(WatchdogJobService.JOB_ID);
                ComponentName service = new ComponentName(context, WatchdogJobService.class);
                JobInfo job = new JobInfo.Builder(WatchdogJobService.JOB_ID, service)
                        .setPeriodic(5 * 60 * 1000L)   // 每5分钟检查一次守护服务
                        .setPersisted(true)             // 设备管理器激活后，重启保留任务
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

        // ========== 公共逻辑：延迟5秒检测无障碍状态，触发服务重连 ==========
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (isAccessibilityEnabled(context)) {
                Log.d(TAG, "无障碍开关已开启，触发服务重连");
                triggerAccessibilityRebind(context);
            } else {
                Log.d(TAG, "无障碍开关未开启，跳过重连");
            }
        }, 5000); // 避开开机/安装/重启高峰期，提升成功率

        // ========== 仅开机事件执行锁屏逻辑（更新/自救重启时不突兀弹出锁屏） ==========
        if (isBoot) {
            PrefManager pref = new PrefManager(context);
            // 家长模式：不弹题，直接返回
            if (!pref.isChildMode()) {
                Log.i(TAG, "Parent mode, no lock on boot");
                return;
            }
            // 已经处于锁定状态 → 直接弹锁屏
            if (pref.isLocked()) {
                Log.i(TAG, "Device was locked, showing lock screen");
                pref.setHomeAliasEnabled(context, true);
                startLockService(context);
                startLockUi(context);
                return;
            }
            // 开机自启（孩子模式）→ 立即锁屏，先答题后观看
            if (pref.isAutoStart()) {
                Log.i(TAG, "Child mode auto start, locking now");
                pref.setLocked(true);
                pref.setHomeAliasEnabled(context, true);
                pref.stopTimer();
                startLockService(context);
                startLockUi(context);
            }
        }
    }

    /**
     * 检测本应用无障碍服务开关是否已开启
     */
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

    /**
     * 触发系统重新绑定无障碍服务（温和触发，不违反系统规则）
     */
    private void triggerAccessibilityRebind(Context context) {
        try {
            Intent intent = new Intent(Intent.ACTION_PACKAGE_CHANGED);
            intent.setData(Uri.parse("package:" + context.getPackageName()));
            context.sendBroadcast(intent);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** 开机时直接弹答题界面；Android 10+ 可能被系统拦截，服务会通过悬浮窗/重试兜底。 */
    private void startLockUi(Context context) {
        Intent lockIntent = new Intent(context, LockScreenActivity.class);
        lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK
                | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        try {
            context.startActivity(lockIntent);
        } catch (Exception e) {
            Log.e(TAG, "start lock activity on boot failed", e);
        }
    }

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
            Log.e(TAG, "start LockService on boot failed", e);
        }
    }
}
