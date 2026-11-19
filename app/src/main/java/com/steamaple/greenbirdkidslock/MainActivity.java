package com.steamaple.greenbirdkidslock;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private PrefManager prefManager;
    private TextView tvStatus, tvRemaining, tvGrade, tvSubjects, tvInterval, tvUnlockCount, tvOnline, tvSecurityHint, tvMode, tvOverlayHint, tvAdminHint;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefManager = new PrefManager(this);

        // 绑定 UI 控件
        tvStatus = findViewById(R.id.tvStatus);
        tvRemaining = findViewById(R.id.tvRemaining);
        tvGrade = findViewById(R.id.tvGrade);
        tvSubjects = findViewById(R.id.tvSubjects);
        tvInterval = findViewById(R.id.tvInterval);
        tvUnlockCount = findViewById(R.id.tvUnlockCount);
        tvOnline = findViewById(R.id.tvOnline);
        tvSecurityHint = findViewById(R.id.tvSecurityHint);
        tvMode = findViewById(R.id.tvMode);
        tvOverlayHint = findViewById(R.id.tvOverlayHint);
        tvAdminHint = findViewById(R.id.tvAdminHint);

        // 绑定按钮事件
        findViewById(R.id.btnGradeDown).setOnClickListener(v -> changeGrade(-1));
        findViewById(R.id.btnGradeUp).setOnClickListener(v -> changeGrade(1));

        findViewById(R.id.btnInt10).setOnClickListener(v -> setInterval(10));
        findViewById(R.id.btnInt15).setOnClickListener(v -> setInterval(15));
        findViewById(R.id.btnInt30).setOnClickListener(v -> setInterval(30));
        findViewById(R.id.btnInt45).setOnClickListener(v -> setInterval(45));
        findViewById(R.id.btnInt60).setOnClickListener(v -> setInterval(60));
        findViewById(R.id.btnInt90).setOnClickListener(v -> setInterval(90));
        findViewById(R.id.btnInt120).setOnClickListener(v -> setInterval(120));
        findViewById(R.id.btnInt10s).setOnClickListener(v -> setInterval(0)); // 0 代表10秒测试

        findViewById(R.id.btnUnlock1).setOnClickListener(v -> setUnlockCount(1));
        findViewById(R.id.btnUnlock3).setOnClickListener(v -> setUnlockCount(3));
        findViewById(R.id.btnUnlock5).setOnClickListener(v -> setUnlockCount(5));
        findViewById(R.id.btnUnlock10).setOnClickListener(v -> setUnlockCount(10));

        // 自定义时间
        EditText etCustomInterval = findViewById(R.id.etCustomInterval);
        Button btnApplyCustomInterval = findViewById(R.id.btnApplyCustomInterval);
        btnApplyCustomInterval.setOnClickListener(v -> {
            String input = etCustomInterval.getText().toString().trim();
            if (!input.isEmpty()) {
                try {
                    int mins = Integer.parseInt(input);
                    if (mins > 0 && mins <= 1440) {
                        prefManager.setIntervalMinutes(mins);
                        Toast.makeText(this, "已设置为 " + mins + " 分钟", Toast.LENGTH_SHORT).show();
                        updateUi();
                    } else {
                        Toast.makeText(this, "请输入1~1440之间的分钟数", Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "输入格式错误", Toast.LENGTH_SHORT).show();
                }
            }
        });

        // 开启孩子模式（延迟锁屏）
        findViewById(R.id.btnEnableChild).setOnClickListener(v -> {
            prefManager.setChildMode(true);
            int interval = prefManager.getIntervalMinutes();
            
            // 告诉服务：这次是计时启动，不要立刻弹窗
            Intent serviceIntent = new Intent(this, LockService.class);
            serviceIntent.putExtra("start_by_timer", true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
            
            Toast.makeText(this, "已开启孩子模式，" + (interval == 0 ? "10秒" : interval + "分钟") + "后锁屏", Toast.LENGTH_LONG).show();
            updateUi();
            
            // 自动回到桌面
            Intent homeIntent = new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            homeIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(homeIntent);
        });

        // 切换到家长模式
        findViewById(R.id.btnEnableParent).setOnClickListener(v -> {
            prefManager.setChildMode(false);
            stopService(new Intent(this, LockService.class));
            Toast.makeText(this, "已切换到家长模式，停止锁屏", Toast.LENGTH_SHORT).show();
            updateUi();
        });

        // 悬浮窗权限提示点击事件
        tvOverlayHint.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        });

        // 防卸载保护
        findViewById(R.id.btnAdminProtect).setOnClickListener(v -> {
            ComponentName adminComponent = new ComponentName(this, KidsLockDeviceAdminReceiver.class);
            DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (dpm.isAdminActive(adminComponent)) {
                dpm.removeActiveAdmin(adminComponent);
                Toast.makeText(this, "已关闭防卸载保护", Toast.LENGTH_SHORT).show();
            } else {
                Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent);
                startActivity(intent);
            }
            updateUi();
        });

        // 设置 PIN 和解锁问题（占位，如果你原代码有就保留原逻辑）
        findViewById(R.id.btnSetPin).setOnClickListener(v -> showSetPinDialog());
        findViewById(R.id.btnSetSecurity).setOnClickListener(v -> showSetSecurityDialog());
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateUi();
    }

    private void updateUi() {
        int grade = prefManager.getGrade();
        tvGrade.setText("当前年级：" + grade + "年级");
        
        int interval = prefManager.getIntervalMinutes();
        String intervalText = (interval == 0) ? "10秒(测试)" : interval + "分钟";
        tvInterval.setText("出题间隔：" + intervalText);
        
        tvUnlockCount.setText("解锁需要答对：" + prefManager.getUnlockCount() + " 题");
        
        boolean isChild = prefManager.isChildMode();
        tvMode.setText("当前模式：" + (isChild ? "孩子模式" : "家长模式"));
        tvStatus.setText(isChild ? "状态：运行中" : "状态：已暂停");

        boolean hasOverlay = Settings.canDrawOverlays(this);
        tvOverlayHint.setText(hasOverlay ? "✓ 悬浮窗权限已开启" : "⚠ 点击此处开启悬浮窗权限（必须）");
        tvOverlayHint.setTextColor(hasOverlay ? 0xFF4CAF50 : 0xFFF44336);
        
        boolean online = prefManager.isOnlineEnabled();
        tvOnline.setText(online ? "在线题库：已开启" : "在线题库：已关闭");
    }

    private void changeGrade(int delta) {
        int current = prefManager.getGrade();
        int next = Math.max(1, Math.min(9, current + delta));
        prefManager.setGrade(next);
        updateUi();
    }

    private void setInterval(int mins) {
        prefManager.setIntervalMinutes(mins);
        updateUi();
    }

    private void setUnlockCount(int count) {
        prefManager.setUnlockCount(count);
        updateUi();
    }

    // --- 以下为 PIN 和问题的简单弹窗占位（如果你的原版有更复杂的弹窗，请保留原版方法） ---
    private void showSetPinDialog() {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setText(prefManager.getPin());
        new AlertDialog.Builder(this)
                .setTitle("设置家长 PIN")
                .setView(et)
                .setPositiveButton("保存", (dialog, which) -> {
                    String pin = et.getText().toString();
                    if (pin.length() >= 4) {
                        prefManager.setPin(pin);
                        Toast.makeText(this, "PIN 已更新", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "PIN 必须大于 4 位", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showSetSecurityDialog() {
        Toast.makeText(this, "请按原版逻辑修改解锁问题", Toast.LENGTH_SHORT).show();
    }
}
