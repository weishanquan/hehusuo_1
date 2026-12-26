package com.steamaple.greenbirdkidslock;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Intent;
import android.util.Log;

public class WatchdogJobService extends JobService {
    private static final String TAG = "WatchdogJob";
    public static final int JOB_ID = 1001;

    @Override
    public boolean onStartJob(JobParameters params) {
        Log.d(TAG, "看门狗触发，检查守护服务状态");
        
        // 检查 LockService 是否存活，不存活则重启
        if (!LockService.isServiceRunning(this)) {
            Intent intent = new Intent(this, LockService.class);
            try {
                startService(intent);
                Log.d(TAG, "守护服务已重启");
            } catch (Exception e) {
                Log.e(TAG, "重启守护服务失败", e);
            }
        }
        
        // 任务执行完，告诉系统
        jobFinished(params, false);
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        // 系统强制终止时，重新调度
        return true;
    }
}
