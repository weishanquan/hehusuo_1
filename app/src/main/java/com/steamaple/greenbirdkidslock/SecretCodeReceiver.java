package com.steamaple.greenbirdkidslock;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import androidx.core.app.NotificationCompat;

public class SecretCodeReceiver extends BroadcastReceiver {
    private static final String TAG = "SecretCodeReceiver";
    private static final String CHANNEL_ID = "parent_entry_channel";
    private static final int NOTIFY_ID = 10086;

    @Override
    public void onReceive(Context context, Intent intent) {
        // 最外层全局兜底：任何异常都不抛出，避免系统记为异常退出
        try {
            if (intent == null) return;
            Uri uri = intent.getData();
            if (uri == null || !"8899912".equals(uri.getHost())) {
                return;
            }
            Log.d(TAG, "收到暗码广播");

            // 第一步：先发通知（稳定兜底，100%可用）
            sendParentEntryNotification(context);

            // 第二步：仅当有悬浮窗权限时，才尝试直接唤起Activity
            if (hasOverlayPermission(context)) {
                try {
                    Intent jumpAct = new Intent(context, SecretTransparentActivity.class);
                    jumpAct.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    );
                    context.startActivity(jumpAct);
                    Log.d(TAG, "直接唤起Activity成功");
                } catch (Exception e) {
                    // 唤起失败静默处理，不抛出，不触发系统异常计数
                    Log.d(TAG, "直接唤起Activity失败，走通知兜底", e);
                }
            } else {
                Log.d(TAG, "无悬浮窗权限，仅发通知兜底");
            }

        } catch (Exception e) {
            // 终极兜底：整个Receiver任何异常都在这里吃掉
            Log.e(TAG, "暗码广播处理异常", e);
        }
    }

    /**
     * 发送家长入口通知（稳定兜底路径）
     */
    private void sendParentEntryNotification(Context context) {
        try {
            createNotificationChannel(context);

            Intent clickIntent = new Intent(context, SecretTransparentActivity.class);
            clickIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(
                    context, 0, clickIntent,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                            ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                            : PendingIntent.FLAG_UPDATE_CURRENT
            );

            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_menu_info_details)
                    .setContentTitle("呵护锁家长入口")
                    .setContentText("点击打开家长设置")
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH);

            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(NOTIFY_ID, builder.build());
        } catch (Exception e) {
            Log.e(TAG, "发送通知失败", e);
        }
    }

    /**
     * 判断是否有悬浮窗权限（后台弹页豁免条件）
     */
    private boolean hasOverlayPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                return Settings.canDrawOverlays(context);
            } catch (Exception e) {
                return false;
            }
        }
        return true;
    }

    /**
     * 创建通知渠道（Android 8+ 必须）
     */
    private void createNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                    NotificationChannel channel = new NotificationChannel(
                            CHANNEL_ID,
                            "家长入口通知",
                            NotificationManager.IMPORTANCE_HIGH
                    );
                    nm.createNotificationChannel(channel);
                }
            } catch (Exception e) {
                Log.e(TAG, "创建通知渠道失败", e);
            }
        }
    }
}
