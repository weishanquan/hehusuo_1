package com.steamaple.greenbirdkidslock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

public class SecretCodeReceiver extends BroadcastReceiver {
    private static final String TAG = "SecretCodeReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        Uri uri = intent.getData();
        if (uri == null || !"8899912".equals(uri.getHost())) {
            return;
        }
        Log.d(TAG, "收到暗码广播，准备唤起透明中转页面");
        Intent jumpAct = new Intent(context, SecretTransparentActivity.class);
        jumpAct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(jumpAct);
    }
}
