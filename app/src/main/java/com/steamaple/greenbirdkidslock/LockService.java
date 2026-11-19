package com.steamaple.greenbirdkidslock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;

import androidx.core.app.NotificationCompat;

public class LockService extends Service {

    private PrefManager prefManager;
    private Handler handler;
    private Runnable lockRunnable;
    private WindowManager windowManager;
    private View overlayView;

    private static final String CHANNEL_ID = "kids_lock_channel";
    private static final int NOTIFICATION_ID = 1001;

    @Override
    public void onCreate() {
        super.onCreate();
        prefManager = new PrefManager(this);
        handler = new Handler(Looper.getMainLooper());
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 1. 启动前台服务，防止被系统杀掉
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());

        // 2. 判断是不是家长点击“开启孩子模式”传进来的延迟启动
        boolean isTimerStart = intent != null && intent.getBooleanExtra("start_by_timer", false);

        if (isTimerStart) {
            // 获取家长设置的时间（分钟）
            int interval = prefManager.getIntervalMinutes();
            long delayMs = (interval == 0) ? 10 * 1000L : interval * 60 * 1000L;

            // 取消之前的计时器（如果多次点击）
            if (lockRunnable != null) {
                handler.removeCallbacks(lockRunnable);
            }

            // 创建新的倒计时任务
            lockRunnable = () -> {
                // 时间到！弹出答题界面并显示遮罩
                if (prefManager.isChildMode()) {
                    showLockScreen();
                    showOverlay(); // 盖住桌面和微信
                }
            };

            // 开始倒计时
            handler.postDelayed(lockRunnable, delayMs);
        } else {
            // 如果不是家长点击的（比如开机自启），且当前是孩子模式，直接锁屏
            if (prefManager.isChildMode()) {
                showLockScreen();
                showOverlay();
            }
        }

        return START_STICKY;
    }

    /**
     * 拉起答题界面
     */
    private void showLockScreen() {
        Intent lockIntent = new Intent(this, LockScreenActivity.class);
        lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(lockIntent);
    }

    /**
     * 显示全屏悬浮窗（防止孩子按 Home 键退回桌面）
     */
    private void showOverlay() {
        if (overlayView != null) return; // 已经显示了就不重复显示

        // 检查悬浮窗权限
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
            return; // 没权限直接返回，等待用户去授权
        }

        try {
            overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_lock, null);

            int type;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
            } else {
                type = WindowManager.LayoutParams.TYPE_PHONE;
            }

            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            params.gravity = Gravity.CENTER;

            windowManager.addView(overlayView, params);

            Button btnUnlock = overlayView.findViewById(R.id.btnOverlayUnlock);
            if (btnUnlock != null) {
                btnUnlock.setOnClickListener(v -> {
                    removeOverlay();
                    showLockScreen();
                });
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * 隐藏悬浮窗（答题正确后或进入后台时调用）
     */
    public void removeOverlay() {
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Exception ignored) {}
            overlayView = null;
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel serviceChannel = new NotificationChannel(
                    CHANNEL_ID,
                    "儿童锁屏运行中",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(serviceChannel);
            }
        }
    }

    private Notification buildNotification() {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("呵护锁正在运行")
                .setContentText("请勿关闭，以保障孩子健康使用手机")
                .setSmallIcon(android.R.drawable.ic_lock_lock) // 如果你有自己图标可以换
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (handler != null && lockRunnable != null) {
            handler.removeCallbacks(lockRunnable);
        }
        removeOverlay();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
        // ==================== 下面是补充的静态方法 ====================

    public static void requestFreeWindow(Context context) {
        // 隐藏悬浮窗，让服务进入倒计时自由模式
        Intent intent = new Intent(context, LockService.class);
        intent.setAction("ACTION_FREE_WINDOW");
        context.startService(intent);
    }

    public static void requestUnlock(Context context) {
        // 停止前台服务，彻底解锁
        Intent intent = new Intent(context, LockService.class);
        context.stopService(intent);
    }

    public static void setLockScreenVisible(boolean visible) {
        // 原版用来记录锁屏界面是否在前台。为了兼容，这里留空即可。
        // 如果原版逻辑强依赖这个，可以在 PrefManager 里存个 boolean。
    }
}
