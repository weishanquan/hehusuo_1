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
import android.widget.TextView;

import androidx.core.app.NotificationCompat;

public class LockService extends Service {

    private Handler handler;
    private Runnable lockRunnable;
    private WindowManager windowManager;
    private View overlayView;
    
    // 倒计时相关
    private Handler countdownHandler = new Handler(Looper.getMainLooper());
    private int countdownSeconds = 10;

    private static final String CHANNEL_ID = "kids_lock_channel";
    private static final int NOTIFICATION_ID = 1001;

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());

        if (intent != null && "ACTION_FREE_WINDOW".equals(intent.getAction())) {
            removeOverlay();
            startFreeWindowTimer();
            return START_STICKY;
        }

        boolean isTimerStart = intent != null && intent.getBooleanExtra("start_by_timer", false);
        
        if (isTimerStart) {
            startFreeWindowTimer();
        } else {
            showLockScreenWithGate();
        }

        return START_STICKY;
    }

    private void startFreeWindowTimer() {
        // 15秒测试用，正式请改回 10 * 60 * 1000L
        long delayMs = 15 * 1000L; 
        
        if (lockRunnable != null) handler.removeCallbacks(lockRunnable);
        
        lockRunnable = () -> {
            showLockScreenWithGate();
        };
        handler.postDelayed(lockRunnable, delayMs);
    }

    private void showLockScreenWithGate() {
        if (overlayView != null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
            launchLockActivity();
            return;
        }

        try {
            overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_lock, null);
            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ?
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;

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
            overlayView.setBackgroundColor(android.graphics.Color.TRANSPARENT);

            windowManager.addView(overlayView, params);

            countdownSeconds = 10;
            TextView tvCountDown = overlayView.findViewById(R.id.tvCountDown);
            
            countdownHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (countdownSeconds > 0) {
                        tvCountDown.setText(countdownSeconds + " 秒后开始答题...");
                        countdownSeconds--;
                        countdownHandler.postDelayed(this, 1000);
                    } else {
                        removeOverlay(); 
                        launchLockActivity();
                    }
                }
            });

        } catch (Exception e) {
            e.printStackTrace();
            launchLockActivity();
        }
    }

    private void launchLockActivity() {
        Intent lockIntent = new Intent(LockService.this, LockScreenActivity.class);
        lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(lockIntent);
        
        // 循环计时
        startFreeWindowTimer();
    }

    public void removeOverlay() {
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Exception ignored) {}
            overlayView = null;
        }
        countdownHandler.removeCallbacksAndMessages(null);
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
                .setSmallIcon(android.R.drawable.ic_lock_lock)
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

    // ==========================================
    // 补齐原版缺失的方法，防止其他文件报错
    // ==========================================
    public static void requestFreeWindow(Context context) {
        Intent intent = new Intent(context, LockService.class);
        intent.setAction("ACTION_FREE_WINDOW");
        context.startService(intent);
    }

    public static void requestUnlock(Context context) {
        Intent intent = new Intent(context, LockService.class);
        context.stopService(intent);
    }

    public static void setLockScreenVisible(boolean visible) {
        // 留空即可
    }
}
