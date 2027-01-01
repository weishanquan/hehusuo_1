package com.steamaple.greenbirdkidslock;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

public class KidsLockAccessibilityService extends AccessibilityService {
    private static final String TAG = "KidsLockA11y";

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
        sConnected = true;
        Log.i(TAG, "无障碍服务已连接");

        // 无障碍连接后，主动拉起真正的前台保活服务
        startKeepAliveServices();
    }

    /**
     * 拉起 LockService 和 ParentEntryService 两个前台服务。
     * 无障碍服务自身不启动前台通知，避免与 LockService 通知ID冲突、避免删除家长入口渠道。
     */
    private void startKeepAliveServices() {
        try {
            Intent lockIntent = new Intent(getApplicationContext(), LockService.class);
            lockIntent.putExtra("action", "start_from_accessibility");
            startForegroundServiceSafely(lockIntent);
        } catch (Exception e) {
            Log.w(TAG, "拉起 LockService 失败", e);
        }

        try {
            Intent parentIntent = new Intent(getApplicationContext(), ParentEntryService.class);
            startForegroundServiceSafely(parentIntent);
        } catch (Exception e) {
            Log.w(TAG, "拉起 ParentEntryService 失败", e);
        }
    }

    private void startForegroundServiceSafely(Intent intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                getApplicationContext().startForegroundService(intent);
            } else {
                getApplicationContext().startService(intent);
            }
        } catch (Exception e) {
            Log.w(TAG, "启动前台服务失败", e);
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
