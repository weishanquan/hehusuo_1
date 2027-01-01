package com.steamaple.greenbirdkidslock;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

import androidx.core.app.NotificationCompat;

public class KidsLockAccessibilityService extends AccessibilityService {
    private static final String TAG = "KidsLockA11y";

    // 完全复用 LockService 的通知ID和渠道，确保通知栏只显示一条
    private static final String CHANNEL_ID = "kids_lock_timer";
    private static final int NOTIFY_ID = 1001;

    private String lastPackageName;
    private long lastEventTime;

    // 真实连接状态：系统开关开启 ≠ 服务已连接
    private static volatile boolean sConnected = false;

    public static boolean isConnected() {
        return sConnected;
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        Log.i(TAG, "无障碍服务已连接");

        // 1. 启动自身前台，复用主服务通知，解决华为「未生效」显示问题
        startInForeground();
        // 2. 同步拉起主常驻服务，双前台叠加提升后台存活率
        startLockService();
        // 3. 标记服务已真实连接
        sConnected = true;
    }

    /**
     * 启动前台状态，复用 LockService 同ID通知，不新增额外通知
     */
    private void startInForeground() {
        createNotificationChannel();
        Notification notification = buildNotification();
        try {
            startForeground(NOTIFY_ID, notification);
        } catch (RuntimeException e) {
            Log.e(TAG, "无障碍服务启动前台失败", e);
        }
    }

    /**
     * 创建通知渠道，同时清理旧版废弃渠道
     */
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "呵护锁儿童锁屏计时",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setShowBadge(false);
            channel.enableVibration(false);
            channel.enableLights(false);

            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                // 清理旧版「家长入口」废弃渠道，避免系统缓存残留
                nm.deleteNotificationChannel("parent_entry_channel");
                nm.createNotificationChannel(channel);
            }
        }
    }

    /**
     * 构建和主服务完全一致的通知，确保复用同一条
     */
    private Notification buildNotification() {
        Intent clickIntent = new Intent(this, MainActivity.class);
        clickIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent contentPi = PendingIntent.getActivity(this, 0, clickIntent, piFlags);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle("呵护锁儿童锁屏")
                .setContentText("呵护锁运行中，点击进入家长设置")
                .setContentIntent(contentPi)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setShowWhen(false)
                .build();
    }

    /**
     * 同步拉起主常驻 LockService，双前台服务叠加保活
     */
    private void startLockService() {
        try {
            Intent serviceIntent = new Intent(this, LockService.class);
            serviceIntent.putExtra("action", "start_from_accessibility");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
        } catch (Exception e) {
            Log.w(TAG, "拉起主常驻服务失败", e);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int eventType = event.getEventType();
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return;
        }
        CharSequence packageNameChar = event.getPackageName();
        if (packageNameChar == null) return;
        String packageName = packageNameChar.toString();
        if (TextUtils.isEmpty(packageName)) return;
        if (getPackageName().equals(packageName)) return;

        long now = System.currentTimeMillis();
        if (packageName.equals(lastPackageName) && now - lastEventTime < 1000) {
            return;
        }
        lastPackageName = packageName;
        lastEventTime = now;

        try {
            LockService.onForegroundPackageChanged(
                    getApplicationContext(), packageName);
        } catch (Exception e) {
            Log.w(TAG, "通知锁屏服务失败", e);
        }
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "无障碍服务被中断");
        sConnected = false;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        sConnected = false;
        Log.i(TAG, "无障碍服务已解绑");
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        sConnected = false;
        super.onDestroy();
    }

    /**
     * 粘性模式，服务被杀后自动重建恢复
     */
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        super.onStartCommand(intent, flags, startId);
        // 粘性重建后自动恢复前台状态
        startInForeground();
        return START_STICKY;
    }

    /**
     * 判断本应用无障碍服务是否已启用（系统开关）
     */
    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        String expectedComponent = new ComponentName(
                context, KidsLockAccessibilityService.class).flattenToString();
        String enabledServices = Settings.Secure.getString(
                context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (TextUtils.isEmpty(enabledServices)) return false;
        String[] services = enabledServices.split(":");
        for (String service : services) {
            String value = service.trim();
            if (value.equals(expectedComponent)) return true;
            if (value.contains(context.getPackageName())
                    && value.contains("KidsLockAccessibilityService")) {
                return true;
            }
        }
        return false;
    }
}
