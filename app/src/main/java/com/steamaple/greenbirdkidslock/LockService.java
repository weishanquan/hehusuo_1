package com.steamaple.greenbirdkidslock;

import android.app.AlarmManager;
import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;

import androidx.core.app.NotificationCompat;

/**
 * 常驻前台核心服务（对齐题了个题 LegacyService 架构）
 * 1. 服务启动立即进入前台，常驻通知栏显示，点击可唤起App
 * 2. 内部注册闹钟看门狗，进程异常被杀后定时自动恢复
 * 3. 承载三大业务：计时模式、锁屏守护、悬浮窗覆盖层
 * 4. 无障碍事件回调处理，辅助锁屏状态下的应用切回
 */
public class LockService extends Service {
    private static final String TAG = "LockService";

    // 通知渠道与ID
    private static final String CHANNEL_ID = "kids_lock_timer";
    private static final int NOTIFICATION_ID = 1001;

    // 保活看门狗请求码（对齐题了个题命名）
    private static final int WATCHDOG_REQUEST_CODE = 2001;
    // 划任务重启独立请求码，避免覆盖看门狗闹钟
    private static final int TASK_RESTART_REQUEST_CODE = 2002;
    // 看门狗巡检间隔：5分钟一次，兼顾保活效果与功耗
    private static final long WATCHDOG_INTERVAL_MS = 5 * 60 * 1000L;

    /** 单例实例，供锁屏Activity回调状态 */
    private static LockService sInstance;
    private boolean lockScreenVisible = false;

    private PrefManager pref;
    private Handler handler;
    private Runnable tickRunnable;
    private Runnable watchdogRunnable;

    private WindowManager windowManager;
    private View overlayView;

    /** 拉起答题界面节流，避免重复闪烁 */
    private long lastPullMs = 0;
    /** 无障碍事件节流 */
    private long lastAccessibilityReturnMs = 0;

    // ==================== 服务生命周期 ====================

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        pref = new PrefManager(this);
        handler = new Handler(Looper.getMainLooper());
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);

        // 对齐题了个题：服务创建即准备通知渠道
        createNotificationChannel();
        // 对齐题了个题：服务创建立即启动前台，拉满进程优先级
        startInForeground();
        // 对齐题了个题：注册看门狗闹钟，兜底异常被杀场景
        scheduleWatchdog();

        Log.i(TAG, "前台服务创建完成");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 对齐题了个题：每次启动都重新绑定前台，保证状态不丢失
        startInForeground();

        // 记录心跳时间，用于保活状态检测
        SharedPreferences sp = getSharedPreferences(MainActivity.SP_NAME, MODE_PRIVATE);
        sp.edit().putLong(MainActivity.KEY_LAST_HEARTBEAT, System.currentTimeMillis()).apply();

        // 进程重启后自动重连无障碍（低版本系统兜底）
        if (isAccessibilityEnabled()) {
            triggerAccessibilityRebind();
        }

        // ==================== 业务Action处理 ====================
        String action = intent != null ? intent.getAction() : null;

        // 解锁：退出锁屏模式，服务保持前台常驻
        if ("com.steamaple.greenbirdkidslock.ACTION_UNLOCK".equals(action)) {
            exitLockMode();
            return START_STICKY;
        }

        // 无障碍前台应用变化回调
        if ("com.steamaple.greenbirdkidslock.ACTION_ACCESSIBILITY_RETURN".equals(action)) {
            String packageName = intent != null ? intent.getStringExtra("package_name") : null;
            handleForegroundPackageChanged(packageName);
            return START_STICKY;
        }

        // 自由窗口：隐藏悬浮窗，继续计时
        if ("com.steamaple.greenbirdkidslock.ACTION_FREE_WINDOW".equals(action)) {
            hideOverlay();
            if (!pref.isLocked() && pref.isTimerActive()) {
                startTicking();
            }
            updateNotification();
            return START_STICKY;
        }

        // ==================== 无Action时：状态自动恢复 ====================
        // 已锁屏 → 进入锁屏守护模式
        if (pref.isLocked()) {
            Log.i(TAG, "设备已锁定，恢复锁屏守护模式");
            startWatchdog();
            if (!lockScreenVisible && !LockScreenActivity.isShowing()) {
                showOverlayIfPermitted();
            }
            return START_STICKY;
        }

        // 计时中 → 恢复计时循环
        if (pref.isTimerActive()) {
            if (pref.isTimerExpired()) {
                triggerLock();
            } else {
                startTicking();
            }
            return START_STICKY;
        }

        // 待命状态：保持前台服务与通知，不执行业务循环
        updateNotification();
        return START_STICKY;
    }

    /**
     * 对齐题了个题：划掉任务时自救重启
     * 用系统闹钟延时重启服务，链路最短、成功率最高
     */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        Log.i(TAG, "用户划掉任务，调度服务重启自救");

        Intent restartIntent = new Intent(this, LockService.class);
        restartIntent.putExtra("action", "restart_from_task_remove");
        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;

        PendingIntent pi = PendingIntent.getService(
                this, TASK_RESTART_REQUEST_CODE, restartIntent, piFlags);

        AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (am != null) {
            am.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 2000, pi);
        }
    }

    /**
 * 注册精确重启闹钟，兼容全版本
 */
private void scheduleRestartAlarm(long delayMs, int requestCode) {
    try {
        Intent restartIntent = new Intent(this, LockService.class);
        restartIntent.putExtra("action", "restart_from_task_remove");
        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getService(this, requestCode, restartIntent, flags);

        AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (am == null) return;

        long triggerAt = System.currentTimeMillis() + delayMs;
        // 使用精确闹钟，提升华为 ROM 下的触发率
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
        } else {
            am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
        }
        Log.i(TAG, "已注册重启闹钟，延迟 " + delayMs + "ms，请求码 " + requestCode);
    } catch (Exception e) {
        Log.e(TAG, "注册重启闹钟失败", e);
    }
}


    @Override
    public void onDestroy() {
        if (sInstance == this) sInstance = null;
        if (tickRunnable != null) handler.removeCallbacks(tickRunnable);
        if (watchdogRunnable != null) handler.removeCallbacks(watchdogRunnable);

        hideOverlay();
        cancelWatchdog();

        Log.i(TAG, "前台服务销毁");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ==================== 前台通知核心（对齐题了个题） ====================

    /**
     * 启动前台服务并显示通知（1:1 对应题了个题 startInForeground）
     * 全链路异常捕获，避免极端场景导致服务崩溃
     */
    private void startInForeground() {
        Notification notification = buildNotification();
        try {
            startForeground(NOTIFICATION_ID, notification);
        } catch (RuntimeException e) {
            Log.e(TAG, "启动前台服务失败", e);
        }
    }

    /**
     * 创建通知渠道（Android 8.0+ 必须）
     */
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "呵护锁儿童锁屏计时",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("常驻守护通知，点击进入家长设置");
            channel.setShowBadge(false);
            channel.enableVibration(false);
            channel.enableLights(false);

            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }
    }

    /**
     * 构建常驻通知，点击直接唤起 MainActivity
     */
    private Notification buildNotification() {
        String contentText;
        if (pref.isLocked()) {
            contentText = "手机已锁定，答对题目即可解锁";
        } else if (pref.isTimerActive()) {
            long remaining = pref.getRemainingMillis();
            contentText = "自由观看中，剩余：" + formatTime(remaining) + " 后答题";
        } else {
            contentText = "呵护锁运行中，点击进入家长设置";
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK 
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("呵护锁儿童锁屏")
                .setContentText(contentText)
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setOngoing(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setShowWhen(false)
                .build();
    }

    /**
     * 更新通知内容（计时/锁屏状态变化时调用）
     */
    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    private String formatTime(long millis) {
        long totalSeconds = millis / 1000;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    // ==================== 看门狗保活（对齐题了个题） ====================

    /**
     * 注册系统闹钟看门狗（对应题了个题 scheduleWatchdog）
     * 定时巡检服务状态，异常被杀后自动拉起恢复
     */
    private void scheduleWatchdog() {
        cancelWatchdog();
        Intent heartbeatIntent = new Intent(this, LockService.class);
        heartbeatIntent.putExtra("action", "watchdog_check");

        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;

        PendingIntent pi = PendingIntent.getService(
                this, WATCHDOG_REQUEST_CODE, heartbeatIntent, piFlags);

        AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (am != null) {
            am.setRepeating(
                    AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + WATCHDOG_INTERVAL_MS,
                    WATCHDOG_INTERVAL_MS,
                    pi
            );
        }
    }

    /**
     * 取消看门狗闹钟
     */
    private void cancelWatchdog() {
        try {
            Intent heartbeatIntent = new Intent(this, LockService.class);
            int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                    : PendingIntent.FLAG_UPDATE_CURRENT;

            PendingIntent pi = PendingIntent.getService(
                    this, WATCHDOG_REQUEST_CODE, heartbeatIntent, piFlags);

            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am != null) {
                am.cancel(pi);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ==================== 无障碍辅助工具 ====================

    /**
     * 检测本应用无障碍服务是否已开启
     */
    private boolean isAccessibilityEnabled() {
        int enabled = 0;
        try {
            enabled = Settings.Secure.getInt(
                    getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED);
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (enabled != 1) return false;

        String services = Settings.Secure.getString(
                getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (services == null) return false;

        String myService = getPackageName() + "/.KidsLockAccessibilityService";
        return services.toLowerCase().contains(myService.toLowerCase());
    }

    /**
     * 触发系统重新绑定无障碍服务
     */
    private void triggerAccessibilityRebind() {
        try {
            Intent intent = new Intent(Intent.ACTION_PACKAGE_CHANGED);
            intent.setData(Uri.parse("package:" + getPackageName()));
            sendBroadcast(intent);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ==================== 计时模式 ====================

    private void startTicking() {
        recordKeepAliveHeartbeat();

        // 先清理锁屏守护循环
        if (watchdogRunnable != null) {
            handler.removeCallbacks(watchdogRunnable);
            watchdogRunnable = null;
        }
        if (tickRunnable != null) {
            handler.removeCallbacks(tickRunnable);
        }

        tickRunnable = new Runnable() {
            @Override
            public void run() {
                // 切到家长模式：退出计时，服务保持前台
                if (!pref.isChildMode()) {
                    Log.i(TAG, "切换为家长模式，停止计时");
                    exitLockMode();
                    return;
                }

                if (pref.isLocked()) {
                    startWatchdog();
                    showOverlayIfPermitted();
                    return;
                }

                if (pref.isTimerExpired()) {
                    triggerLock();
                    return;
                }

                updateNotification();
                handler.postDelayed(this, 1000);
            }
        };
        handler.post(tickRunnable);
    }

    // ==================== 锁屏守护模式 ====================

    private void triggerLock() {
        if (!pref.isChildMode()) {
            exitLockMode();
            return;
        }

        Log.i(TAG, "触发锁屏");
        lockScreenVisible = false;
        lastPullMs = System.currentTimeMillis();

        pref.setLocked(true);
        pref.setHomeAliasEnabled(this, true);
        pref.stopTimer();

        startLockScreenActivity();
        showOverlayIfPermitted();
        startWatchdog();
        updateNotification();
    }

    private void startWatchdog() {
        recordKeepAliveHeartbeat();

        if (tickRunnable != null) {
            handler.removeCallbacks(tickRunnable);
            tickRunnable = null;
        }
        if (watchdogRunnable != null) {
            handler.removeCallbacks(watchdogRunnable);
            watchdogRunnable = null;
        }

        watchdogRunnable = new Runnable() {
            @Override
            public void run() {
                recordKeepAliveHeartbeat();

                if (!pref.isLocked()) {
                    // 解锁后有计时：切回计时模式
                    if (pref.isTimerActive()) {
                        startTicking();
                        return;
                    }
                    // 解锁且无计时：退出守护，保持前台服务
                    hideOverlay();
                    updateNotification();
                    return;
                }

                if (lockScreenVisible || LockScreenActivity.isShowing()) {
                    hideOverlay();
                } else {
                    long now = System.currentTimeMillis();
                    if (now - lastPullMs > 2000) {
                        lastPullMs = now;
                        startLockScreenActivity();
                    }
                    showOverlayIfPermitted();
                }

                handler.postDelayed(this, 800);
            }
        };
        handler.post(watchdogRunnable);
    }

    private void recordKeepAliveHeartbeat() {
        try {
            getSharedPreferences("kids_lock_ui", MODE_PRIVATE)
                    .edit()
                    .putLong("keep_alive_last_heartbeat", System.currentTimeMillis())
                    .apply();
        } catch (Exception ignored) {
        }
    }

    /**
     * 退出锁屏/计时模式，服务保持前台常驻
     * 替代原有的 unlockAndStop，不再销毁服务与通知
     */
    private void exitLockMode() {
        pref.setLocked(false);
        pref.setHomeAliasEnabled(this, false);
        pref.stopTimer();
        pref.resetPinFailures();

        if (tickRunnable != null) {
            handler.removeCallbacks(tickRunnable);
            tickRunnable = null;
        }
        if (watchdogRunnable != null) {
            handler.removeCallbacks(watchdogRunnable);
            watchdogRunnable = null;
        }

        hideOverlay();
        updateNotification();
    }

    // ==================== 悬浮窗覆盖层 ====================

    private boolean canDrawOverlays() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this);
    }

    private void showOverlayIfPermitted() {
        if (LockScreenActivity.isShowing()) return;
        if (!canDrawOverlays()) {
            Log.d(TAG, "无悬浮窗权限，跳过覆盖层");
            return;
        }
        if (overlayView != null) return;

        try {
            overlayView = new LockOverlayView(this);
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_DIM_BEHIND
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT
            );
            params.gravity = Gravity.TOP | Gravity.START;
            params.dimAmount = 0.7f;
            windowManager.addView(overlayView, params);
            Log.i(TAG, "悬浮窗已显示");
        } catch (Exception e) {
            Log.e(TAG, "显示悬浮窗失败", e);
        }
    }

    public void hideOverlay() {
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Exception e) {
                Log.e(TAG, "移除悬浮窗失败", e);
            }
            overlayView = null;
        }
    }

    private void startLockScreenActivity() {
        Intent lockIntent = new Intent(this, LockScreenActivity.class);
        lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            startActivity(lockIntent);
        } catch (Exception e) {
            Log.e(TAG, "启动锁屏界面失败", e);
        }
    }

    // ==================== 对外静态接口 ====================

    /**
     * 锁屏界面前台状态回调
     */
    public static void setLockScreenVisible(boolean visible) {
        LockService s = sInstance;
        if (s == null) return;
        s.lockScreenVisible = visible;
        if (visible) {
            s.hideOverlay();
        } else if (s.pref != null && s.pref.isLocked()) {
            s.showOverlayIfPermitted();
        }
    }

    /**
     * 无障碍服务上报前台应用变化
     */
    public static void onForegroundPackageChanged(Context context, String packageName) {
        if (context == null || packageName == null) return;
        Context appContext = context.getApplicationContext();
        Intent intent = new Intent(appContext, LockService.class);
        intent.setAction("com.steamaple.greenbirdkidslock.ACTION_ACCESSIBILITY_RETURN");
        intent.putExtra("package_name", packageName);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent);
            } else {
                appContext.startService(intent);
            }
        } catch (Exception e) {
            Log.w(TAG, "启动无障碍返回处理失败", e);
        }
    }

    /**
     * 请求解锁
     */
    public static void requestUnlock(Context context) {
        Intent intent = new Intent(context, LockService.class);
        intent.setAction("com.steamaple.greenbirdkidslock.ACTION_UNLOCK");
        context.startService(intent);
    }

    /**
     * 请求进入自由观看窗口
     */
    public static void requestFreeWindow(Context context) {
        Intent intent = new Intent(context, LockService.class);
        intent.setAction("com.steamaple.greenbirdkidslock.ACTION_FREE_WINDOW");
        context.startService(intent);
    }

    /**
     * 检测服务是否正在运行
     */
    public static boolean isServiceRunning(Context context) {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) return false;
        for (ActivityManager.RunningServiceInfo service : manager.getRunningServices(Integer.MAX_VALUE)) {
            if (LockService.class.getName().equals(service.service.getClassName())) {
                return true;
            }
        }
        return false;
    }

    // ==================== 悬浮窗内部视图 ====================

    public class LockOverlayView extends FrameLayout {
        public LockOverlayView(Context context) {
            super(context);
            LayoutInflater.from(context).inflate(R.layout.overlay_lock, this, true);
            setFocusable(true);
            setFocusableInTouchMode(true);
            requestFocus();

            Button btnUnlock = findViewById(R.id.btnOverlayUnlock);
            if (btnUnlock != null) {
                btnUnlock.setFocusable(true);
                btnUnlock.setFocusableInTouchMode(true);
                btnUnlock.requestFocus();
                btnUnlock.setOnClickListener(v -> startLockScreenActivity());
            }

            setOnClickListener(v -> startLockScreenActivity());
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                int keyCode = event.getKeyCode();
                if (keyCode == KeyEvent.KEYCODE_ENTER
                        || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                        || keyCode == KeyEvent.KEYCODE_SPACE) {
                    startLockScreenActivity();
                    return true;
                }
            }
            return super.dispatchKeyEvent(event);
        }
    }

    // ==================== 内部业务方法 ====================

    private void handleForegroundPackageChanged(String packageName) {
        if (pref == null) return;
        if (!pref.isChildMode() || !pref.isLocked()) return;
        if (lockScreenVisible || LockScreenActivity.isShowing()) return;
        if (packageName == null || getPackageName().equals(packageName)) return;

        long now = System.currentTimeMillis();
        if (now - lastAccessibilityReturnMs < 1200) return;
        lastAccessibilityReturnMs = now;

        Log.i(TAG, "检测到切换应用：" + packageName + "，返回答题页");
        startLockScreenActivity();
        showOverlayIfPermitted();
    }
}
