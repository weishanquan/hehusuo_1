package com.steamaple.greenbirdkidslock;

import android.content.ComponentName;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

/**
 * 开机自启动接收器。
 * - 如果当前处于锁屏状态 → 直接弹锁屏界面
 * - 如果计时器正在运行 → 恢复计时（检查是否已超时）
 * - 如果启用了开机自启 → 启动计时服务
 */
public class BootReceiver extends BroadcastReceiver {

    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        Log.i(TAG, "Boot received: " + action);
        if (action == null) return;

        boolean isBoot = action.equals(Intent.ACTION_BOOT_COMPLETED)
                || action.equals("android.intent.action.QUICKBOOT_POWERON")
                || action.equals("com.android.intent.action.BOOT_COMPLETED");

        if (!isBoot) return;

        // ========== 新增：开机后重新注册看门狗任务 ==========
        // 即使 setPersisted(true)，部分国产ROM重启后仍可能丢失任务，主动重注册更保险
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
                    Log.i(TAG, "开机看门狗任务重新注册成功");
                } else {
                    Log.e(TAG, "开机看门狗任务注册失败");
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "开机调度看门狗异常", e);
        }
        // ======================================================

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
