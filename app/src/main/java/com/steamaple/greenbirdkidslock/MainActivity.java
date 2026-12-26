package com.steamaple.greenbirdkidslock;

import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "HeHuosuo_Main";
    public static final String SP_NAME = "hehusuo_sp";
    public static final String KEY_LAST_HEARTBEAT = "last_heartbeat_time";

    // ====== 使用权限卡片 ======
    private LinearLayout permissionList;
    private TextView tvPermissionSummary;
    private Button btnEnableAllPermissions;
    private final java.util.List<PermissionItem> pendingPermissionItems = new java.util.ArrayList<>();
    private boolean permissionQueueRunning = false;
    private boolean waitingPermissionReturn = false;

    // ====== 后台保活卡片 ======
    private TextView tvAutoBootStatus;
    private TextView tvBatteryWhiteListStatus;
    private TextView tvGuardHeartbeatStatus;
    private Button btnOneKeyKeepAlive;
    private Button btnAddBatteryWhite;
    private Button btnOpenAutoStart;
    private Button btnLockRecentTask;

    // ====== 其他原有字段（防卸载等）保留 ======
    private boolean ownerUninstallBlocked = false;

    private static final class PermissionItem {
        final String key;
        final String title;
        final String desc;

        PermissionItem(String key, String title, String desc) {
            this.key = key;
            this.title = title;
            this.desc = desc;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        setupListeners();
        refreshPermissionCard();
        refreshKeepAliveStatus();
    }

    private void initViews() {
        // 使用权限控件
        permissionList = findViewById(R.id.permissionList);
        tvPermissionSummary = findViewById(R.id.tvPermissionSummary);
        btnEnableAllPermissions = findViewById(R.id.btnEnableAllPermissions);

        // 后台保活控件
        tvAutoBootStatus = findViewById(R.id.tvAutoBootStatus);
        tvBatteryWhiteListStatus = findViewById(R.id.tvBatteryWhiteListStatus);
        tvGuardHeartbeatStatus = findViewById(R.id.tvGuardHeartbeatStatus);

        btnOneKeyKeepAlive = findViewById(R.id.btnOneKeyKeepAlive);
        btnAddBatteryWhite = findViewById(R.id.btnAddBatteryWhite);
        btnOpenAutoStart = findViewById(R.id.btnOpenAutoStart);
        btnLockRecentTask = findViewById(R.id.btnLockRecentTask);
    }

    private void setupListeners() {
        // 一键开启权限
        btnEnableAllPermissions.setOnClickListener(v -> startPermissionQueue());

        // 一键完成保活设置：先注册看门狗，再跳转电池优化
        btnOneKeyKeepAlive.setOnClickListener(v -> {
            scheduleWatchdog();
            openBatteryOptSetting();
        });

        btnAddBatteryWhite.setOnClickListener(v -> openBatteryOptSetting());
        btnOpenAutoStart.setOnClickListener(v -> openAutoStartSetting());
        btnLockRecentTask.setOnClickListener(v -> showLockTaskTip());
    }

    // =========================================================
    // 一、使用权限卡片逻辑
    // =========================================================

    private java.util.List<PermissionItem> buildPermissionItems() {
        java.util.List<PermissionItem> items = new java.util.ArrayList<>();
        items.add(new PermissionItem("notification", "通知权限", "用于显示常驻状态和更新提醒"));
        items.add(new PermissionItem("battery", "电池优化白名单", "避免后台被系统清理"));
        items.add(new PermissionItem("admin", "设备管理器", "防止答题锁被直接卸载"));
        items.add(new PermissionItem("accessibility", "无障碍服务", "必须开启，否则锁屏辅助功能可能不生效"));
        items.add(new PermissionItem("usage", "使用情况访问权限", "建议开启：锁屏解锁后判断前台应用更准确，锁不住的问题大多靠它解决"));
        return items;
    }

    private void refreshPermissionCard() {
        if (permissionList == null || tvPermissionSummary == null || btnEnableAllPermissions == null) {
            return;
        }

        permissionList.removeAllViews();
        java.util.List<PermissionItem> all = buildPermissionItems();
        java.util.List<PermissionItem> remaining = new java.util.ArrayList<>();

        for (PermissionItem item : all) {
            boolean granted = isPermissionGranted(item.key);
            if (!granted) {
                remaining.add(item);
            }
            permissionList.addView(createPermissionRow(item, granted));
        }

        if (remaining.isEmpty()) {
            tvPermissionSummary.setText("全部权限已开启，锁屏功能可以正常使用。");
            tvPermissionSummary.setTextColor(getResources().getColor(R.color.correct_green));
            btnEnableAllPermissions.setText("全部已开启");
            btnEnableAllPermissions.setEnabled(false);
            btnEnableAllPermissions.setAlpha(0.65f);
        } else {
            tvPermissionSummary.setText("还差 " + remaining.size() + " 项没开。点下面的按钮，App 会自己跳到对应的系统页面。");
            tvPermissionSummary.setTextColor(getResources().getColor(R.color.wrong_red));
            btnEnableAllPermissions.setText("一键开启剩余 " + remaining.size() + " 项");
            btnEnableAllPermissions.setEnabled(true);
            btnEnableAllPermissions.setAlpha(1f);
        }
    }

    private View createPermissionRow(PermissionItem item, boolean granted) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));

        LinearLayout textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textBox.setLayoutParams(textLp);

        TextView title = new TextView(this);
        title.setText(item.title);
        title.setTextColor(Color.parseColor("#2C1A0E"));
        title.setTextSize(16);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        textBox.addView(title);

        TextView desc = new TextView(this);
        desc.setText(item.desc);
        desc.setTextColor(Color.parseColor("#704C32"));
        desc.setTextSize(13);
        desc.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(4);
        textBox.addView(desc, descLp);

        row.addView(textBox);

        TextView status = new TextView(this);
        status.setText(granted ? "已开启" : "去开启");
        status.setTextSize(15);
        status.setTypeface(null, android.graphics.Typeface.BOLD);
        status.setTextColor(getResources().getColor(
                granted ? R.color.correct_green : R.color.wrong_red));
        status.setPadding(dp(12), dp(8), dp(4), dp(8));
        status.setClickable(!granted);
        status.setFocusable(!granted);
        if (!granted) {
            status.setOnClickListener(v -> openPermissionSetting(item.key));
        }
        row.addView(status);

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor("#F0E3D4"));
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        dividerLp.bottomMargin = dp(1);

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.addView(row);
        wrapper.addView(divider);
        return wrapper;
    }

    private boolean isPermissionGranted(String key) {
        switch (key) {
            case "notification":
                return isNotificationEnabled();
            case "battery":
                return isIgnoringBatteryOptimizations();
            case "admin":
                return isAdminActive();
            case "accessibility":
                return isAccessibilityEnabled();
            case "usage":
                return isUsageAccessGranted();
            default:
                return false;
        }
    }

    private boolean isNotificationEnabled() {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return manager.areNotificationsEnabled();
        }
        return true;
    }

    private boolean isAccessibilityEnabled() {
        try {
            String enabledServices = Settings.Secure.getString(
                    getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (TextUtils.isEmpty(enabledServices)) return false;
            String packageName = getPackageName();
            return enabledServices.contains(packageName);
        } catch (Exception e) {
            Log.w(TAG, "检测无障碍服务失败", e);
            return false;
        }
    }

    private boolean isUsageAccessGranted() {
        try {
            UsageStatsManager manager = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
            if (manager == null) return false;
            long now = System.currentTimeMillis();
            java.util.List<UsageStats> stats = manager.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY, now - 200000L, now);
            return stats != null && !stats.isEmpty();
        } catch (Exception e) {
            Log.w(TAG, "检测使用情况访问权限失败", e);
            return false;
        }
    }

    private boolean isAdminActive() {
        try {
            android.app.admin.DevicePolicyManager dpm =
                    (android.app.admin.DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName adminComp = new ComponentName(this, BootReceiver.class);
            return dpm.isAdminActive(adminComp);
        } catch (Exception e) {
            return false;
        }
    }

    private void startPermissionQueue() {
        if (permissionQueueRunning) return;

        pendingPermissionItems.clear();
        for (PermissionItem item : buildPermissionItems()) {
            if (!isPermissionGranted(item.key)) {
                pendingPermissionItems.add(item);
            }
        }

        if (pendingPermissionItems.isEmpty()) {
            refreshPermissionCard();
            Toast.makeText(this, "所有权限均已开启", Toast.LENGTH_SHORT).show();
            return;
        }

        permissionQueueRunning = true;
        openNextPermission();
    }

    private void continuePermissionQueueIfNeeded() {
        if (!permissionQueueRunning || !waitingPermissionReturn) return;
        waitingPermissionReturn = false;
        refreshPermissionCard();
        openNextPermission();
    }

    private void openNextPermission() {
        if (pendingPermissionItems.isEmpty()) {
            permissionQueueRunning = false;
            waitingPermissionReturn = false;
            refreshPermissionCard();
            Toast.makeText(this, "权限设置流程已完成", Toast.LENGTH_SHORT).show();
            return;
        }

        PermissionItem current = pendingPermissionItems.get(0);
        if (isPermissionGranted(current.key)) {
            pendingPermissionItems.remove(0);
            openNextPermission();
            return;
        }

        waitingPermissionReturn = true;
        openPermissionSetting(current.key);
    }

    private void openPermissionSetting(String key) {
        Intent intent = null;

        switch (key) {
            case "notification":
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                    intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                } else {
                    intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName()));
                }
                break;
            case "battery":
                try {
                    intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName()));
                } catch (Exception ignored) {
                    intent = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                }
                break;
            case "admin":
                intent = new Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                intent.putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent());
                intent.putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "开启后，卸载本应用前必须先停用设备管理器，用于防止孩子误卸载。");
                break;
            case "accessibility":
                intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                break;
            case "usage":
                intent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
                break;
            default:
                intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                break;
        }

        try {
            if (intent != null) {
                startActivity(intent);
            }
        } catch (Exception e) {
            Log.w(TAG, "无法打开权限设置：" + key, e);
            Toast.makeText(this, "该手机未找到对应设置页，请手动到应用设置中开启", Toast.LENGTH_SHORT).show();
            openAppDetailsSettings();
        }
    }

    private ComponentName adminComponent() {
        return new ComponentName(this, BootReceiver.class);
    }

    private void openAppDetailsSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()));
        try {
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "打开应用详情失败", e);
        }
    }

    // =========================================================
    // 二、后台保活 + 看门狗任务逻辑
    // =========================================================

    /**
     * 检测看门狗任务是否已注册到系统 JobScheduler
     */
    private boolean isWatchdogRegistered() {
        try {
            JobScheduler js = (JobScheduler) getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return false;
            for (JobInfo job : js.getAllPendingJobs()) {
                if (job.getId() == WatchdogJobService.JOB_ID) {
                    return true;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "检测看门狗任务失败", e);
        }
        return false;
    }

    /**
     * 向系统注册看门狗定时任务（每5分钟检查一次守护服务）
     */
    private void scheduleWatchdog() {
        try {
            JobScheduler js = (JobScheduler) getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;

            // 已存在则先取消再重注册，确保参数最新
            if (isWatchdogRegistered()) {
                js.cancel(WatchdogJobService.JOB_ID);
            }

            ComponentName service = new ComponentName(this, WatchdogJobService.class);
            JobInfo.Builder builder = new JobInfo.Builder(WatchdogJobService.JOB_ID, service)
                    .setPeriodic(5 * 60 * 1000L)
                    .setPersisted(true)
                    .setRequiresDeviceIdle(false)
                    .setRequiresCharging(false);

            int result = js.schedule(builder.build());
            if (result == JobScheduler.RESULT_SUCCESS) {
                Log.d(TAG, "看门狗任务注册成功");
                Toast.makeText(this, "看门狗任务已注册", Toast.LENGTH_SHORT).show();
            } else {
                Log.e(TAG, "看门狗任务注册失败");
                Toast.makeText(this, "看门狗注册失败，请检查系统限制", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "调度看门狗异常", e);
            Toast.makeText(this, "看门狗注册异常", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 打开电池优化设置，加入白名单
     */
    private void openBatteryOptSetting() {
        Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
        intent.setData(Uri.parse("package:" + getPackageName()));
        try {
            startActivity(intent);
        } catch (Exception e) {
            Intent fallback = new Intent(Settings.ACTION_BATTERY_OPTIMIZATION_SETTINGS);
            startActivity(fallback);
        }
    }

    /**
     * 打开自启动管理，优先MIUI应用启动管理页面
     */
    private void openAutoStartSetting() {
        Intent intent;
        try {
            intent = new Intent("miui.intent.action.APP_MANAGER");
            if (intent.resolveActivity(getPackageManager()) != null) {
                startActivity(intent);
                Log.d(TAG, "跳转MIUI应用启动管理成功");
                return;
            }
        } catch (Exception e) {
            Log.w(TAG, "MIUI应用启动管理intent不可用", e);
        }

        try {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            if (intent.resolveActivity(getPackageManager()) != null) {
                startActivity(intent);
                Log.d(TAG, "降级跳转应用信息页");
                return;
            }
        } catch (Exception e) {
            Log.w(TAG, "跳转应用详情失败", e);
        }

        try {
            intent = new Intent(Settings.ACTION_SETTINGS);
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "全部跳转方式失败", e);
        }
    }

    /**
     * 锁定后台提示弹窗
     */
    private void showLockTaskTip() {
        new AlertDialog.Builder(this)
                .setTitle("锁定后台")
                .setMessage("请打开最近任务列表，找到呵护锁，向下滑动卡片完成加锁，防止系统后台清理！")
                .setPositiveButton("知道了", null)
                .show();
    }

    /**
     * 刷新保活状态文本（看门狗 + 电池白名单 + 守护心跳）
     */
    private void refreshKeepAliveStatus() {
        SharedPreferences sp = getSharedPreferences(SP_NAME, MODE_PRIVATE);
        long lastBeat = sp.getLong(KEY_LAST_HEARTBEAT, 0L);
        long now = System.currentTimeMillis();
        long diffMin = (now - lastBeat) / 1000 / 60;

        // 电池优化白名单状态
        boolean isIgnoreBattery = isIgnoringBatteryOptimizations();
        if (isIgnoreBattery) {
            tvBatteryWhiteListStatus.setText("电池优化白名单：已加入");
            tvBatteryWhiteListStatus.setTextColor(getResources().getColor(R.color.correct_green));
        } else {
            tvBatteryWhiteListStatus.setText("电池优化白名单：未加入");
            tvBatteryWhiteListStatus.setTextColor(getResources().getColor(R.color.wrong_red));
        }

        // 看门狗任务状态：真实读取系统调度
        if (isWatchdogRegistered()) {
            tvAutoBootStatus.setText("开机自动恢复（看门狗任务）：已注册");
            tvAutoBootStatus.setTextColor(getResources().getColor(R.color.correct_green));
        } else {
            tvAutoBootStatus.setText("开机自动恢复（看门狗任务）：待启动");
            tvAutoBootStatus.setTextColor(getResources().getColor(R.color.wrong_red));
        }

        // 守护服务心跳状态
        if (lastBeat <= 0) {
            tvGuardHeartbeatStatus.setText("守护服务：当前未启动。开启答题锁后会启动计时和锁屏守护；关机重启后由开机广播自动恢复。");
        } else if (diffMin <= 5) {
            tvGuardHeartbeatStatus.setText("守护服务：运行正常，最近心跳 " + diffMin + " 分钟前");
        } else {
            tvGuardHeartbeatStatus.setText("守护服务：最近心跳在 " + diffMin + " 分钟前，可能已被系统清理");
        }
    }

    private boolean isIgnoringBatteryOptimizations() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        }
        return true;
    }

    // =========================================================
    // 三、生命周期
    // =========================================================

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionCard();
        continuePermissionQueueIfNeeded();
        refreshKeepAliveStatus();
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return (int) (value * density + 0.5f);
    }

    public static long getLastHeartBeatTime(Context context) {
        SharedPreferences sp = context.getSharedPreferences(SP_NAME, MODE_PRIVATE);
        return sp.getLong(KEY_LAST_HEARTBEAT, 0L);
    }
}
