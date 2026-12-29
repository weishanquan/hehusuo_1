package com.steamaple.greenbirdkidslock;

import android.content.Intent;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

public class KidsLockAccessibilityService extends AccessibilityService {

    private static final String TAG = "KidsLockA11y";

    private String lastPackageName;
    private long lastEventTime;

   @Override
public void onServiceConnected() {
    super.onServiceConnected();
    Log.i(TAG, "无障碍服务已连接");

    // 绑定前台服务，提升进程优先级，避免被系统查杀
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        String channelId = "parent_entry_channel";
        String channelName = "家长入口通知";

        // 创建通知渠道（Android 8+ 必须）
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(channelId) == null) {
            NotificationChannel channel = new NotificationChannel(
                    channelId,
                    channelName,
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }

        // 构建通知，和应用整体风格保持一致
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("呵护锁前台守护")
                .setContentText("无障碍服务运行中")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true);

        // 启动前台服务，ID 和常驻家长入口区分开，避免互相覆盖
        startForeground(1002, builder.build());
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
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        Log.i(TAG, "无障碍服务已解绑");
        return super.onUnbind(intent);
    }

        /**
     *  补充粘性返回可以提升进程被杀后的重连概率
     */
   @Override
   public int onStartCommand(Intent intent, int flags, int startId) {
    super.onStartCommand(intent, flags, startId);
    // 粘性模式，提升服务被杀后自动重连概率
    return START_STICKY;
}

    /**
     * 判断本应用无障碍服务是否已启用。
     */
    public static boolean isEnabled(Context context) {
        if (context == null) return false;

        String expectedComponent = new android.content.ComponentName(
                context, KidsLockAccessibilityService.class).flattenToString();

        String enabledServices = Settings.Secure.getString(
                context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);

        if (TextUtils.isEmpty(enabledServices)) return false;

        String[] services = enabledServices.split(":");
        for (String service : services) {
            String value = service.trim();
            if (value.equals(expectedComponent)) return true;

            // 部分 ROM 只保存包名或简写组件名。
            if (value.contains(context.getPackageName())
                    && value.contains("KidsLockAccessibilityService")) {
                return true;
            }
        }
        return false;
    }
}

