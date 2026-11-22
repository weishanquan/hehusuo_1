package com.steamaple.greenbirdkidslock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

public class LockService extends Service {

    private Handler handler;
    private Runnable lockRunnable;
    
    // 定时器，用于循环计时
    private Handler countdownHandler = new Handler(Looper.getMainLooper());

    private static final String CHANNEL_ID = "kids_lock_channel";
    private static final int NOTIFICATION_ID = 1001;

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());

        // 循环启动后台计时器
        startFreeWindowTimer();

        return START_STICKY;
    }

    private void startFreeWindowTimer() {
        // 15秒测试用，正式请改回 10 * 60 * 1000L
        long delayMs = 15 * 1000L; 
        
        if (lockRunnable != null) handler.removeCallbacks(lockRunnable);
        
        lockRunnable = () -> {
            // 时间到，直接拉起答题界面（图片由答题界面内部自己处理）
            launchLockActivity();
        };
        handler.postDelayed(lockRunnable, delayMs);
    }

    private void launchLockActivity() {
        Intent lockIntent = new Intent(LockService.this, LockScreenActivity.class);
        lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(lockIntent);
        
        // 拉起界面后，开始下一轮循环计时
        startFreeWindowTimer();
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
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ==========================================
    // 必须保留的静态方法，防止其他文件报错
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
