package com.steamaple.greenbirdkidslock;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 前台服务统一启动器（1:1 对应题了个题 LegacyServiceStarter）
 * 处理 Android 版本兼容，内部类隔离高版本 API
 */
public class LockServiceStarter {

    public static void start(Context context) {
        Intent intent = new Intent(context, LockService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Start26.start(context, intent);
        } else {
            context.startService(intent);
        }
    }

    /**
     * Android 8.0+ 专属启动逻辑，内部类隔离避免低版本解析失败
     */
    private static class Start26 {
        static void start(Context context, Intent intent) {
            context.startForegroundService(intent);
        }
    }
}
