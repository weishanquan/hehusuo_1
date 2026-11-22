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
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.app.NotificationCompat;

public class LockService extends Service {

    private PrefManager prefManager;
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
        prefManager = new PrefManager(this);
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
            if (prefManager.isChildMode()) {
                showLockScreenWithGate();
            }
        }

        return START_STICKY;
    }

    private void startFreeWindowTimer() {
        int interval = prefManager.getIntervalMinutes();
        long delayMs = (interval == 0) ? 10 * 1000L : interval * 60 * 1000L;
        if (lockRunnable != null) handler.removeCallbacks(lockRunnable);
        lockRunnable = () -> {
            if (prefManager.isChildMode()) {
                showLockScreenWithGate();
            }
        };
        handler.postDelayed(lockRunnable, delayMs);
    }

    /**
     * 核心方法：弹出全屏透明图片 + 10秒倒计时 + 拉起答题页
     */
    private void showLockScreenWithGate() {
        if (overlayView != null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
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
            
            // 强制背景透明
            overlayView.setBackgroundColor(android.graphics.Color.TRANSPARENT);

            // 加载图片
            ImageView ivGate = overlayView.findViewById(R.id.ivGate);
            // 如果你用了 Glide 想加载动图，把下面这行注释解开，并把上面 xml 里的 src 删掉
            // Glide.with(this).asGif().load(R.drawable.door_bg).into(ivGate); 

            windowManager.addView(overlayView, params);

            // 开始 10 秒倒计时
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
                        // 时间到，隐藏文字，拉起答题界面
                        tvCountDown.setVisibility(View.GONE);
                        
                        Intent lockIntent = new Intent(LockService.this, LockScreenActivity.class);
                        lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                        startActivity(lockIntent);
                        
                        // 答题页拉起后，图片层可以选择消失（如果你希望答题时也看到图片，就把下面这行注释掉）
                        removeOverlay(); 
                    }
                }
            });

        } catch (Exception e) {
            e.printStackTrace();
        }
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
    }
}
