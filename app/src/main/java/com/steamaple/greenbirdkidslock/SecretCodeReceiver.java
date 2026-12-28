package com.steamaple.greenbirdkidslock;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import androidx.core.app.NotificationCompat;

public class SecretCodeReceiver extends BroadcastReceiver {
    private static final String TAG = "SecretCodeReceiver";
    private static final String CHANNEL_ID = "parent_entry_channel";
    private static final int NOTIFY_ID = 10086;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        Uri uri = intent.getData();
        if (uri == null || !"8899912".equals(uri.getHost())) {
            return;
        }
        Log.d(TAG, "收到暗码广播");

        // 1. 先尝试直接唤起App（有前台服务+权限时会成功）
        boolean launchSuccess = false;
        try {
            Intent jumpAct = new Intent(context, SecretTransparentActivity.class);
            jumpAct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(jumpAct);
            launchSuccess = true;
            Log.d(TAG, "直接唤起Activity成功");
        } catch (Exception e) {
            e.printStackTrace();
            Log.d(TAG, "直接唤起失败，走通知兜底");
        }

        // 2. 无论是否唤起成功，都发一条通知（保证用户一定能看到入口）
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
                .setContentText(launchSuccess ? "已打开家长设置" : "点击打开家长设置")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH);

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.notify(NOTIFY_ID, builder.build());
    }

    private void createNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        "家长入口通知",
                        NotificationManager.IMPORTANCE_HIGH
                );
                nm.createNotificationChannel(channel);
            }
        }
    }
}
