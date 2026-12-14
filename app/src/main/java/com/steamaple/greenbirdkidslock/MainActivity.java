package com.steamaple.greenbirdkidslock;

import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;package com.steamaple.greenbirdkidslock;

import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;   // 🔴 关键引入
import android.widget.RadioGroup;    // 🔴 关键引入
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "MainActivity";
    private PrefManager pref;
    private QuestionBank bank;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean launchedGate = false;
    private AlertDialog vipDialog;

    private TextView tvStatus, tvRemaining, tvMode, tvInterval, tvUnlockCount, tvOverlayHint;
    private TextView tvVipTitle, tvVipSubtitle, tvAdminHint;
    private Button btnEnableChild, btnEnableParent, btnAdminProtect;
    private Button btnBuyVip, btnInputVip;
    
    private GridLayout gridSubjects;
    private CheckBox cbLifeSafety;
    private Spinner spinnerDifficulty, spinnerSemester;
    
    private int currentGrade = 1;
    private final String[] gradeStrings = {"", "一年级", "二年级", "三年级", "四年级", "五年级", "六年级", "初一", "初二", "初三"};
    
    private final String[] diffs = {"简单", "中等", "困难", "不限难度"};
    private final String[] sems = {"上学期", "下学期", "不限学期"};
    
    private boolean permissionPromptShown = false;
    private boolean batterySettingsAttempted = false;
    private boolean ownerUninstallBlocked = false;

    private final Runnable updateRunnable = new Runnable() {
        @Override
        public void run() {
            updateStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pref = new PrefManager(this);

        try {
            bank = QuestionBank.loadFromAssets(this);
        } catch (Exception e) {
            Log.e(TAG, "加载题库异常", e);
            bank = null;
        }

        if (pref.isLocked()) {
            launchedGate = false;
            Intent lockIntent = new Intent(this, LockScreenActivity.class);
            lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(lockIntent);
            finish();
            return;
        }
        if (pref.isChildMode()) {
            launchedGate = false;
            Intent gate = new Intent(this, LockScreenActivity.class);
            gate.putExtra(LockScreenActivity.EXTRA_PARENT_GATE, true);
            gate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(gate);
            finish();
            return;
        }

        setContentView(R.layout.activity_main);
        initViews();
        setupListeners();
        setupFilters(); 
        setupBottomNav(); 
        updateStatus();
        promptPermissionsIfNeeded();
        launchedGate = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (launchedGate) {
            handler.post(updateRunnable);
            refreshMainUI(); 
        }
        if (batterySettingsAttempted) {
            batterySettingsAttempted = false;
            if (!isIgnoringBatteryOptimizations()) {
                toast("如系统页面没有反应，请重新点“②”并选择“打开应用详情”手动允许后台运行");
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(updateRunnable);
    }

    @Override
    public void onBackPressed() {
        if (vipDialog != null && vipDialog.isShowing()) {
            vipDialog.dismiss();
            refreshMainUI();
            return;
        }

        View layoutHome = findViewById(R.id.layoutHomeContainer);
        if (layoutHome != null && layoutHome.getVisibility() != View.VISIBLE) {
            findViewById(R.id.navHome).performClick(); 
        } else {
            super.onBackPressed(); 
        }
    }
    
    private void refreshMainUI() {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            View layoutHome = findViewById(R.id.layoutHomeContainer);
            if (layoutHome != null) {
                layoutHome.requestLayout();
                layoutHome.invalidate();
            }
            updateStatus();
        }, 10);
    }

    private void initViews() {
        tvStatus = findViewById(R.id.tvStatus);
        tvRemaining = findViewById(R.id.tvRemaining);
        tvMode = findViewById(R.id.tvMode);
        tvOverlayHint = findViewById(R.id.tvOverlayHint);
        tvOverlayHint.setOnClickListener(v -> {
            if (isFinishing()) return;
            showPermissionGuideDialog(true, true);
        });
        tvInterval = findViewById(R.id.tvInterval);
        tvUnlockCount = findViewById(R.id.tvUnlockCount);
        btnEnableChild = findViewById(R.id.btnEnableChild);
        btnEnableParent = findViewById(R.id.btnEnableParent);
        btnAdminProtect = findViewById(R.id.btnAdminProtect);
        tvAdminHint = findViewById(R.id.tvAdminHint);
        tvVipTitle = findViewById(R.id.tvVipTitle);
        tvVipSubtitle = findViewById(R.id.tvVipSubtitle);
        btnBuyVip = findViewById(R.id.btnBuyVip);
        btnInputVip = findViewById(R.id.btnInputVip);

        if (pref.isVipValid()) {
            long remainDays = (pref.getVipExpireTime() - System.currentTimeMillis()) / (1000 * 60 * 60 * 24);
            tvVipTitle.setText("VIP 会员生效中");
            tvVipTitle.setTextColor(getResources().getColor(android.R.color.holo_green_dark));
            tvVipSubtitle.setText("剩余有效期：" + Math.max(1, remainDays) + " 天。感谢您的支持！");
            btnBuyVip.setText("续费");
        } else if (!pref.isTrialExpired()) {
            long diff = (System.currentTimeMillis() - pref.getFirstLaunchTime()) / (1000 * 60 * 60 * 24);
            long remainDays = 7 - diff;
            tvVipTitle.setText("试用期剩余 " + remainDays + " 天");
            tvVipTitle.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
            tvVipSubtitle.setText("试用结束后，需要输入 VIP 激活码才能继续锁定应用。");
        } else {
            tvVipTitle.setText("试用已结束");
            tvVipTitle.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
            tvVipSubtitle.setText("锁定功能已受限。请获取 VIP 激活码以继续使用。");
        }

        btnBuyVip.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, WebActivity.class);
            intent.putExtra(WebActivity.EXTRA_URL, "https://biduncle.com/hehusuo/goumai.html");
            startActivity(intent);
        });
        btnInputVip.setOnClickListener(v -> showVipInputDialog());
    }

    private void setupListeners() {
        findViewById(R.id.btnSetPin).setOnClickListener(v -> showPinDialog());
        findViewById(R.id.btnSetSecurity).setOnClickListener(v -> showSecurityQuestionsDialog());
        btnEnableChild.setOnClickListener(v -> enterChildModeAndLock());
        btnEnableParent.setOnClickListener(v -> enterParentMode());
        btnAdminProtect.setOnClickListener(v -> toggleAdminProtection());

        // 🔴 出题间隔（单选逻辑）
        RadioGroup rgInterval = findViewById(R.id.rgInterval);
        if (rgInterval != null) {
            rgInterval.setOnCheckedChangeListener((group, checkedId) -> {
                int seconds = -1;
                if (checkedId == R.id.rbInt10) seconds = 10 * 60;
                else if (checkedId == R.id.rbInt15) seconds = 15 * 60;
                else if (checkedId == R.id.rbInt30) seconds = 30 * 60;
                else if (checkedId == R.id.rbInt45) seconds = 45 * 60;
                else if (checkedId == R.id.rbInt60) seconds = 60 * 60;
                else if (checkedId == R.id.rbInt90) seconds = 90 * 60;
                else if (checkedId == R.id.rbInt120) seconds = 120 * 60;
                else if (checkedId == R.id.rbInt10s) seconds = PrefManager.TEST_INTERVAL_SECONDS;

                if (seconds != -1) {
                    pref.setIntervalSeconds(seconds);
                    updateStatus();
                    toast("出题间隔设为 " + formatInterval(seconds) + (seconds < 60 ? "（测试用）" : ""));
                }
            });

            int currentSec = pref.getIntervalSeconds();
            if (currentSec == PrefManager.TEST_INTERVAL_SECONDS) ((RadioButton) findViewById(R.id.rbInt10s)).setChecked(true);
            else if (currentSec == 10 * 60) ((RadioButton) findViewById(R.id.rbInt10)).setChecked(true);
            else if (currentSec == 15 * 60) ((RadioButton) findViewById(R.id.rbInt15)).setChecked(true);
            else if (currentSec == 30 * 60) ((RadioButton) findViewById(R.id.rbInt30)).setChecked(true);
            else if (currentSec == 45 * 60) ((RadioButton) findViewById(R.id.rbInt45)).setChecked(true);
            else if (currentSec == 60 * 60) ((RadioButton) findViewById(R.id.rbInt60)).setChecked(true);
            else if (currentSec == 90 * 60) ((RadioButton) findViewById(R.id.rbInt90)).setChecked(true);
            else if (currentSec == 120 * 60) ((RadioButton) findViewById(R.id.rbInt120)).setChecked(true);
        }

        // 🔴 解锁题数（单选逻辑）
        RadioGroup rgUnlockCount = findViewById(R.id.rgUnlockCount);
        if (rgUnlockCount != null) {
            rgUnlockCount.setOnCheckedChangeListener((group, checkedId) -> {
                int count = 3;
                if (checkedId == R.id.rbUnlock1) count = 1;
                else if (checkedId == R.id.rbUnlock3) count = 3;
                else if (checkedId == R.id.rbUnlock5) count = 5;
                else if (checkedId == R.id.rbUnlock10) count = 10;

                pref.setUnlockCount(count);
                updateStatus();
                toast("解锁题数设为 " + count + " 题");
            });

            int currentCount = pref.getUnlockCount();
            if (currentCount == 1) ((RadioButton) findViewById(R.id.rbUnlock1)).setChecked(true);
            else if (currentCount == 3) ((RadioButton) findViewById(R.id.rbUnlock3)).setChecked(true);
            else if (currentCount == 5) ((RadioButton) findViewById(R.id.rbUnlock5)).setChecked(true);
            else if (currentCount == 10) ((RadioButton) findViewById(R.id.rbUnlock10)).setChecked(true);
        }

        EditText etCustomInterval = findViewById(R.id.etCustomInterval);
        Button btnApplyCustomInterval = findViewById(R.id.btnApplyCustomInterval);
        if (btnApplyCustomInterval != null) {
            btnApplyCustomInterval.setOnClickListener(v -> {
                String input = etCustomInterval.getText().toString().trim();
                if (!input.isEmpty()) {
                    try {
                        int mins = Integer.parseInt(input);
                        if (mins > 0 && mins <= 1440) {
                            pref.setIntervalSeconds(mins * 60);
                            updateStatus();
                            toast("已设置为 " + mins + " 分钟");
                            if (rgInterval != null) rgInterval.clearCheck();
                        } else {
                            toast("请输入1~1440之间的分钟数");
                        }
                    } catch (Exception e) {
                        toast("输入格式错误");
                    }
                }
            });
        }
        
        findViewById(R.id.btnSyncBank).setOnClickListener(v -> syncBankFromCloud());
    }

    // ================= 底部导航栏逻辑 =================
    private void setupBottomNav() {
        TextView navHome = findViewById(R.id.navHome);
        TextView navSettings = findViewById(R.id.navSettings);
        TextView navStats = findViewById(R.id.navStats);
        TextView navMine = findViewById(R.id.navMine);

        View layoutHome = findViewById(R.id.layoutHomeContainer);
        View layoutSettings = findViewById(R.id.layoutSettingsContainer);
        View layoutStats = findViewById(R.id.layoutStatsContainer);
        View layoutMine = findViewById(R.id.layoutMineContainer);

        navHome.setOnClickListener(v -> {
            layoutHome.setVisibility(View.VISIBLE);
            layoutSettings.setVisibility(View.GONE);
            layoutStats.setVisibility(View.GONE);
            layoutMine.setVisibility(View.GONE);
            updateNavTextColor(navHome);
        });

        navSettings.setOnClickListener(v -> {
            layoutHome.setVisibility(View.GONE);
            layoutSettings.setVisibility(View.VISIBLE);
            layoutStats.setVisibility(View.GONE);
            layoutMine.setVisibility(View.GONE);
            updateNavTextColor(navSettings);
        });

        navStats.setOnClickListener(v -> {
            layoutHome.setVisibility(View.GONE);
            layoutSettings.setVisibility(View.GONE);
            layoutStats.setVisibility(View.VISIBLE);
            layoutMine.setVisibility(View.GONE);
            updateNavTextColor(navStats);
            loadStatistics(); 
        });

        navMine.setOnClickListener(v -> {
            layoutHome.setVisibility(View.GONE);
            layoutSettings.setVisibility(View.GONE);
            layoutStats.setVisibility(View.GONE);
            layoutMine.setVisibility(View.VISIBLE);
            updateNavTextColor(navMine);
            setupMinePage();
        });
    }

    private void updateNavTextColor(TextView activeNav) {
        int activeColor = Color.parseColor("#4CAF50");
        int inactiveColor = Color.parseColor("#999999");

        ((TextView) findViewById(R.id.navHome)).setTextColor(inactiveColor);
        ((TextView) findViewById(R.id.navSettings)).setTextColor(inactiveColor);
        ((TextView) findViewById(R.id.navStats)).setTextColor(inactiveColor);
        ((TextView) findViewById(R.id.navMine)).setTextColor(inactiveColor);

        activeNav.setTextColor(activeColor);
    }

    // ================= 🔴 我的页面（病毒营销核心逻辑） =================
    private void setupMinePage() {
        TextView tvMineVipStatus = findViewById(R.id.tvMineVipStatus);
        TextView tvMineVipDesc = findViewById(R.id.tvMineVipDesc);
        TextView tvMineInviteCode = findViewById(R.id.tvMineInviteCode);
        TextView tvMineInviteProgress = findViewById(R.id.tvMineInviteProgress);
        TextView tvMineDeviceId = findViewById(R.id.tvMineDeviceId);
        TextView tvMineVersion = findViewById(R.id.tvMineVersion);

        if (pref.isVipValid()) {
            long remainDays = (pref.getVipExpireTime() - System.currentTimeMillis()) / (1000 * 60 * 60 * 24);
            tvMineVipStatus.setText("VIP 生效中 (剩余 " + Math.max(1, remainDays) + " 天)");
            tvMineVipStatus.setTextColor(Color.parseColor("#4CAF50"));
            tvMineVipDesc.setText("所有功能均可无限次使用。邀请好友可继续累加时长。");
        } else if (!pref.isTrialExpired()) {
            long diff = (System.currentTimeMillis() - pref.getFirstLaunchTime()) / (1000 * 60 * 60 * 24);
            long remainDays = Math.max(1, 7 - diff);
            tvMineVipStatus.setText("试用期剩余 " + remainDays + " 天");
            tvMineVipStatus.setTextColor(Color.parseColor("#E53935"));
            tvMineVipDesc.setText("试用结束后，需要输入 VIP 激活码才能继续锁定应用。");
        } else {
            tvMineVipStatus.setText("试用已结束");
            tvMineVipStatus.setTextColor(Color.parseColor("#E53935"));
            tvMineVipDesc.setText("锁定数量降为 2 个。邀请 3 位好友可再得 3 个月。");
        }

        tvMineInviteCode.setText(pref.getInviteCode());

        int inviteCount = pref.getInviteCount();
        tvMineInviteProgress.setText("已邀请 " + inviteCount + " 人，还差 " + Math.max(0, 3 - (inviteCount % 3)) + " 人可 +3 个月");

        tvMineDeviceId.setText(pref.getDeviceId());

        try {
            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            tvMineVersion.setText(pInfo.versionName + " (版本号 " + pInfo.versionCode + ")");
        } catch (Exception e) {
            tvMineVersion.setText("1.0.0");
        }

        String finalInviteCode = pref.getInviteCode();
        findViewById(R.id.btnCopyCode).setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText("邀请码", finalInviteCode);
            clipboard.setPrimaryClip(clip);
            toast("邀请码已复制，快去分享给家长群吧！");
        });

        findViewById(R.id.btnShareCode).setOnClickListener(v -> {
            Intent sendIntent = new Intent();
            sendIntent.setAction(Intent.ACTION_SEND);
            sendIntent.putExtra(Intent.EXTRA_TEXT, "我在用《呵护锁》给孩子防沉迷，答题才能解锁手机，特别好用！填我的邀请码 " + finalInviteCode + " ，咱们俩都能增加 VIP 时长！下载链接：https://biduncle.com/hehusuo/");
            sendIntent.setType("text/plain");
            startActivity(Intent.createChooser(sendIntent, "分享给好友"));
        });

        findViewById(R.id.btnInputInviteCode).setOnClickListener(v -> {
            if (pref.hasUsedInviteCode()) {
                toast("每台设备只能填写一次邀请码哦！");
                return;
            }
            showInputInviteDialog();
        });
    }

    private void showInputInviteDialog() {
        EditText input = new EditText(this);
        input.setHint("请输入对方给你的 6 位邀请码");
        input.setSingleLine(true);
        
        new AlertDialog.Builder(this)
                .setTitle("填写邀请码")
                .setView(input)
                .setPositiveButton("确定", (dialog, which) -> {
                    String code = input.getText().toString().trim().toUpperCase();
                    if (code.length() != 6) {
                        toast("邀请码格式错误");
                        return;
                    }
                    if (code.equals(pref.getInviteCode())) {
                        toast("不能填写自己的邀请码");
                        return;
                    }
                    requestBindInviteCode(code);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void requestBindInviteCode(String code) {
        new Thread(() -> {
            try {
                String url = "https://biduncle.com/wp-json/quizlock/v1/invite/bind";
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

                JSONObject postData = new JSONObject();
                postData.put("invite_code", code);
                postData.put("invitee_device", pref.getDeviceId()); 

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(postData.toString().getBytes("UTF-8"));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    InputStream is = conn.getInputStream();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    reader.close();

                    JSONObject json = new JSONObject(response.toString());
                    String msg = json.optString("message", "绑定成功！");
                    int rewardDays = json.optInt("reward_days", 7);

                    runOnUiThread(() -> {
                        pref.setHasUsedInviteCode(true);
                        pref.addVipExpireTime(rewardDays); 
                        toast(msg);
                        setupMinePage(); 
                    });
                } else {
                    runOnUiThread(() -> toast("邀请码无效或已被使用"));
                }
                conn.disconnect();
            } catch (Exception e) {
                runOnUiThread(() -> toast("网络错误，请稍后再试"));
            }
        }).start();
    }

    // ================= 统计页面真实数据逻辑 =================
    private void loadStatistics() {
        int totalCount = pref.getTotalAnswered();
        int totalCorrect = pref.getTotalCorrect();
        int accuracy = totalCount == 0 ? 0 : Math.round((totalCorrect * 100.0f) / totalCount);

        TextView tvTotalCount = findViewById(R.id.tvStatTotalCount);
        TextView tvAccuracy = findViewById(R.id.tvStatAccuracy);
        if (tvTotalCount != null) tvTotalCount.setText(totalCount + " 题");
        if (tvAccuracy != null) tvAccuracy.setText(accuracy + "%");

        renderPeriodStats(findViewById(R.id.llStat7Days));
        renderPeriodStats(findViewById(R.id.llStat10Days));
        renderPeriodStats(findViewById(R.id.llStat30Days));

        renderWrongQuestions();
    }

    private void renderPeriodStats(LinearLayout container) {
        if (container == null) return;
        container.removeAllViews();

        String filterStr = pref.getFilterSubjects();
        List<String> selectedSubjects = new ArrayList<>();
        
        if (filterStr != null && !filterStr.isEmpty()) {
            for (String s : filterStr.split(",")) {
                if (!s.trim().isEmpty()) {
                    selectedSubjects.add(s.trim());
                }
            }
        } else {
            TextView tv = new TextView(this);
            tv.setText("尚未配置学科，请前往「设置」选择。");
            tv.setTextColor(Color.parseColor("#999999"));
            container.addView(tv);
            return;
        }

        for (String sub : selectedSubjects) {
            int count = pref.getSubCount(sub);
            int correct = pref.getSubCorrect(sub);
            
            String accuracyStr = count == 0 ? "0%" : Math.round((correct * 100.0f) / count) + "%";
            
            String analysis;
            if (count == 0) {
                analysis = "暂无数据，无法分析。";
            } else {
                float acc = (correct * 100.0f) / count;
                if (acc >= 90) analysis = "优秀，继续保持！";
                else if (acc >= 80) analysis = "良好，还有提升空间。";
                else if (acc >= 60) analysis = "及格，需加强练习。";
                else analysis = "薄弱，建议重点攻克。";
            }

            View item = getLayoutInflater().inflate(android.R.layout.simple_list_item_2, null);
            TextView text1 = item.findViewById(android.R.id.text1);
            TextView text2 = item.findViewById(android.R.id.text2);
            
            text1.setText(sub + "：" + count + "题 | 正确率 " + accuracyStr);
            text1.setTextColor(Color.parseColor("#333333"));
            text2.setText("成绩分析：" + analysis);
            text2.setTextColor(Color.parseColor("#666666"));

            container.addView(item);
        }
    }

    private void renderWrongQuestions() {
        LinearLayout wrongContainer = findViewById(R.id.llStatWrongQuestions);
        TextView wrongOverview = findViewById(R.id.tvStatWrongOverview);
        if (wrongContainer == null || wrongOverview == null) return;

        wrongContainer.removeAllViews();
        
        int totalWrong = pref.getTotalAnswered() - pref.getTotalCorrect();
        
        if (totalWrong <= 0) {
            TextView tv = new TextView(this);
            tv.setText("暂无数据。");
            tv.setTextColor(Color.parseColor("#999999"));
            tv.setPadding(0, 16, 0, 16);
            wrongContainer.addView(tv);
            wrongOverview.setText("累计错题：0 道。");
        } else {
            TextView tv = new TextView(this);
            tv.setText("暂无具体排行，请答题后查看。");
            tv.setTextColor(Color.parseColor("#999999"));
            tv.setPadding(0, 16, 0, 16);
            wrongContainer.addView(tv);
            wrongOverview.setText("累计错题：" + totalWrong + " 道。");
        }
    }

    // ================= 题库联动与预览逻辑 =================
    private void setupFilters() {
        gridSubjects = findViewById(R.id.gridSubjects);
        cbLifeSafety = findViewById(R.id.cbLifeSafety);
        spinnerSemester = findViewById(R.id.spinnerSemester);
        spinnerDifficulty = findViewById(R.id.spinnerDifficulty);

        ArrayAdapter<String> semAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, sems) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView v = (TextView) super.getView(position, convertView, parent);
                v.setTextColor(Color.parseColor("#333333"));
                return v;
            }
        };
        ArrayAdapter<String> diffAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, diffs) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView v = (TextView) super.getView(position, convertView, parent);
                v.setTextColor(Color.parseColor("#333333"));
                return v;
            }
        };
        spinnerSemester.setAdapter(semAdapter);
        spinnerDifficulty.setAdapter(diffAdapter);

        int[] gradeIds = {R.id.cbG1, R.id.cbG2, R.id.cbG3, R.id.cbG4, R.id.cbG5, R.id.cbG6, R.id.cbG7, R.id.cbG8, R.id.cbG9};

        for (int i = 0; i < gradeIds.length; i++) {
            final int grade = i + 1;
            CheckBox cb = findViewById(gradeIds[i]);
            cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    for (int id : gradeIds) {
                        if (id != gradeIds[grade - 1]) {
                            ((CheckBox) findViewById(id)).setChecked(false);
                        }
                    }
                    currentGrade = grade;
                    updateSubjectsForGrade(grade);
                    updateBankPreview(); 
                    pref.setGrade(currentGrade);
                }
            });
        }

        cbLifeSafety.setOnCheckedChangeListener((buttonView, isChecked) -> updateBankPreview());
        
        spinnerSemester.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { updateBankPreview(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        spinnerDifficulty.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { updateBankPreview(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        int savedGrade = pref.getGrade();
        if (savedGrade >= 1 && savedGrade <= 9) {
            currentGrade = savedGrade;
            ((CheckBox) findViewById(gradeIds[currentGrade - 1])).setChecked(true);
            updateSubjectsForGrade(currentGrade);
        } else {
            ((CheckBox) findViewById(R.id.cbG1)).setChecked(true);
            updateSubjectsForGrade(1);
        }
        
        updateBankPreview(); 
    }

    private void updateSubjectsForGrade(int grade) {
        gridSubjects.removeAllViews();
        String[] subjects;

        if (grade >= 1 && grade <= 6) {
            subjects = new String[]{"语文", "数学", "英语", "科学"};
        } else if (grade == 7) {
            subjects = new String[]{"语文", "数学", "英语", "历史", "地理", "生物", "道法"};
        } else if (grade == 8) {
            subjects = new String[]{"语文", "数学", "英语", "历史", "地理", "生物", "物理", "道法"};
        } else {
            subjects = new String[]{"语文", "数学", "英语", "历史", "物理", "化学", "道法"};
        }

        String savedSubjectsStr = pref.getFilterSubjects();
        
        for (String subject : subjects) {
            CheckBox cb = new CheckBox(this);
            cb.setText(subject);
            cb.setTextColor(Color.parseColor("#333333"));
            
            if (savedSubjectsStr == null || savedSubjectsStr.isEmpty()) {
                cb.setChecked(true);
            } else {
                cb.setChecked(savedSubjectsStr.contains(subject));
            }
            
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            params.setMargins(0, 0, 0, 16);
            cb.setLayoutParams(params);
            
            cb.setOnCheckedChangeListener((buttonView, isChecked) -> updateBankPreview());
            
            gridSubjects.addView(cb);
        }
    }

    private void updateBankPreview() {
        TextView tvPreview = findViewById(R.id.tvBankPreview);
        if (tvPreview == null) return;

        StringBuilder sb = new StringBuilder("当前配置：");
        
        sb.append(gradeStrings[currentGrade]).append(" / ");

        List<String> selectedSubjects = new ArrayList<>();
        for (int i = 0; i < gridSubjects.getChildCount(); i++) {
            CheckBox cb = (CheckBox) gridSubjects.getChildAt(i);
            if (cb.isChecked()) {
                selectedSubjects.add(cb.getText().toString());
            }
        }
        if (selectedSubjects.isEmpty()) {
            sb.append("未选学科");
        } else {
            sb.append(String.join("、", selectedSubjects));
        }
        sb.append(" / ");

        sb.append(sems[spinnerSemester.getSelectedItemPosition()]).append(" / ");
        sb.append(diffs[spinnerDifficulty.getSelectedItemPosition()]);

        if (cbLifeSafety.isChecked()) {
            sb.append(" / 生活安全");
        }

        tvPreview.setText(sb.toString());
        tvPreview.setTextColor(Color.parseColor("#1E5A46"));
    }

    private void syncBankFromCloud() {
        List<String> selectedGrades = new ArrayList<>();
        
        String uiGradeStr = gradeStrings[currentGrade]; 
        String dbGradeStr = uiGradeStr;
        
        if (currentGrade >= 1 && currentGrade <= 6) {
            dbGradeStr = "小学" + uiGradeStr; 
        } else if (currentGrade == 7) {
            dbGradeStr = "初中一年级";
        } else if (currentGrade == 8) {
            dbGradeStr = "初中二年级";
        } else if (currentGrade == 9) {
            dbGradeStr = "初中三年级";
        }
        
        selectedGrades.add(dbGradeStr); 

        List<String> selectedSubjects = new ArrayList<>();
        for (int i = 0; i < gridSubjects.getChildCount(); i++) {
            CheckBox cb = (CheckBox) gridSubjects.getChildAt(i);
            if (cb.isChecked()) {
                selectedSubjects.add(cb.getText().toString());
            }
        }
        
        boolean includeLifeSafety = cbLifeSafety.isChecked();

        if (selectedSubjects.isEmpty() && !includeLifeSafety) {
            toast("请至少选择一个学科或生活安全");
            return;
        }

        if (includeLifeSafety) {
            selectedSubjects.add("生活安全");
        }

        String selectedSemester = "0";
        int semPos = spinnerSemester.getSelectedItemPosition();
        if (semPos == 0) {
            selectedSemester = "1"; 
        } else if (semPos == 1) {
            selectedSemester = "2"; 
        } else if (semPos == 2) {
            selectedSemester = "0"; 
        }

        String selectedDiff = "all";
        int diffPos = spinnerDifficulty.getSelectedItemPosition();
        if (diffPos == 0) selectedDiff = "easy";
        else if (diffPos == 1) selectedDiff = "medium";
        else if (diffPos == 2) selectedDiff = "hard";
        else if (diffPos == 3) selectedDiff = "all";

        pref.saveFilterSettings(
            dbGradeStr, 
            selectedDiff, 
            String.join(",", selectedSubjects)
        );
        
        pref.setGrade(currentGrade);

        toast("正在从云端同步题库...");
        final String finalSemester = selectedSemester;
        final String finalDiff = selectedDiff;

        new Thread(() -> {
            try {
                String url = "https://biduncle.com/wp-json/quizlock/v1/bank/fetch";
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

                JSONObject postData = new JSONObject();
                postData.put("grades", new JSONArray(selectedGrades));
                postData.put("subjects", new JSONArray(selectedSubjects));
                postData.put("semester", finalSemester);
                postData.put("difficulties", new JSONArray().put(finalDiff));
                postData.put("include_life", includeLifeSafety);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(postData.toString().getBytes("UTF-8"));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    InputStream is = conn.getInputStream();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    reader.close();

                    String jsonStr = response.toString();
                    boolean isValidBank = false;
                    try {
                        JSONObject json = new JSONObject(jsonStr);
                        if (json.has("items")) {
                            JSONArray items = json.getJSONArray("items");
                            if (items.length() > 0) {
                                isValidBank = true;
                            }
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析云端返回的 JSON 失败", e);
                    }

                    if (!isValidBank) {
                        final String debugMsg = jsonStr.length() > 100 ? jsonStr.substring(0, 100) + "..." : jsonStr;
                        runOnUiThread(() -> toast("同步失败，返回内容：" + debugMsg));
                        Log.e("SERVER_DEBUG", "服务器返回了: " + jsonStr);
                        conn.disconnect();
                        return; 
                    }

                    try (java.io.FileOutputStream fos = openFileOutput("questions_cache.json", MODE_PRIVATE)) {
                        fos.write(jsonStr.getBytes());
                    }

                    runOnUiThread(() -> {
                        try {
                            bank = QuestionBank.loadFromAssets(this);
                            toast("题库同步成功！锁屏将使用最新题库。");
                            
                            TextView tvPreview = findViewById(R.id.tvBankPreview);
                            if (tvPreview != null) {
                                tvPreview.setText("✅ 已同步 -> " + tvPreview.getText().toString().replace("当前配置：", ""));
                            }
                        } catch (Exception e) {
                            Log.e(TAG, "刷新题库失败", e);
                            toast("题库已下载，但解析失败");
                        }
                    });
                } else {
                    runOnUiThread(() -> toast("同步失败，服务器错误码：" + responseCode));
                }
                conn.disconnect();
            } catch (Exception e) {
                runOnUiThread(() -> toast("网络错误，同步失败，请检查网络或服务器地址"));
            }
        }).start();
    }

    // ================= 剩余代码（VIP、权限、PIN、设备管理器、UI更新） =================
    
    private void showVipInputDialog() {
        if (vipDialog != null && vipDialog.isShowing()) return;
        
        EditText input = new EditText(this);
        input.setHint("请输入激活码 (例如 VIP1-XXXX-XXXX)");
        input.setSingleLine(true);
        
        vipDialog = new AlertDialog.Builder(this)
                .setTitle("激活 VIP")
                .setView(input)
                .setPositiveButton("激活", (dialog, which) -> {
                    String code = input.getText().toString().trim();
                    if (code.isEmpty()) {
                        toast("激活码不能为空");
                        return;
                    }
                    verifyVipCode(code);
                })
                .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                .setCancelable(true)
                .create();
                
        vipDialog.setOnDismissListener(dialog -> refreshMainUI());
        vipDialog.show();
    }

    private void verifyVipCode(String code) {
        new Thread(() -> {
            try {
                String url = "https://biduncle.com/wp-json/quizlock/v1/vip/verify";
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                String postData = "code=" + URLEncoder.encode(code, "UTF-8");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(postData.getBytes("UTF-8"));
                }
                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    InputStream is = conn.getInputStream();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    reader.close();
                    int validDays = 30;
                    try {
                        JSONObject jsonObject = new JSONObject(response.toString());
                        if (jsonObject.has("valid_days")) {
                            validDays = jsonObject.getInt("valid_days");
                        }
                    } catch (Exception e) {
                        Log.e("VIP", "解析天数失败", e);
                    }
                    final int finalValidDays = validDays;
                    runOnUiThread(() -> {
                        pref.setVipExpireTime(finalValidDays);
                        toast("激活成功！有效期已增加 " + finalValidDays + " 天");
                        recreate();
                    });
                } else {
                    runOnUiThread(() -> toast("激活失败，激活码无效或已被使用"));
                }
                conn.disconnect();
            } catch (Exception e) {
                runOnUiThread(() -> toast("网络错误，请稍后再试"));
            }
        }).start();
    }

    private void enterParentMode() {
        pref.setMode(PrefManager.MODE_PARENT);
        pref.setLocked(false);
        pref.setHomeAliasEnabled(this, false);
        pref.stopTimer();
        stopService(new Intent(this, LockService.class));
        toast("已切换到家长模式，锁屏已解除，不再弹题");
        updateStatus();
    }

    private void enterChildModeAndLock() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("建议开启「悬浮窗」权限")
                    .setMessage("从 Android 10 开始，系统会拦截后台自动弹出答题界面。\n"
                            + "开启「悬浮窗/显示在其他应用上层」后，到点会用全屏悬浮窗挡住屏幕，点击即可答题；"
                            + "不开启时，按 HOME 也可能绕过锁屏。")
                    .setPositiveButton("去开启", (d, w) -> openOverlaySettings())
                    .setNegativeButton("仍要锁屏", (d, w) -> doEnterChildModeAndLock())
                    .show();
            return;
        }
        doEnterChildModeAndLock();
    }

    private void openOverlaySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e2) {
                toast("请在系统设置 → 应用权限中开启「悬浮窗/显示在其他应用上层」");
            }
        }
    }

    private boolean needsOverlayPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this);
    }

    private void promptPermissionsIfNeeded() {
        if (permissionPromptShown) return;
        boolean needOverlay = needsOverlayPermission();
        boolean needBattery = !isIgnoringBatteryOptimizations();
        boolean autoStartGuideSeen = getSharedPreferences("kids_lock_ui", MODE_PRIVATE)
                .getBoolean("autostart_guide_seen", false);
        if (!needOverlay && !needBattery && autoStartGuideSeen) return;
        permissionPromptShown = true;
        getSharedPreferences("kids_lock_ui", MODE_PRIVATE)
                .edit().putBoolean("autostart_guide_seen", true).apply();
        showPermissionGuideDialog(needOverlay, needBattery);
    }

    private void showPermissionGuideDialog(boolean needOverlay, boolean needBattery) {
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(28), dp(20), dp(28), dp(20));
        box.setMinimumWidth(dp(520));
        
        TextView title = new TextView(this);
        title.setText("开机自动锁屏还需要以下设置");
        title.setTextColor(getResources().getColor(R.color.accent));
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        
        TextView desc = new TextView(this);
        desc.setText("建议全部开启，否则关机重启或到点后可能无法自动弹题：");
        desc.setTextColor(getResources().getColor(R.color.text_secondary));
        desc.setTextSize(16);
        desc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.setMargins(dp(0), dp(8), dp(0), dp(12));
        box.addView(desc, descLp);
        
        if (needOverlay) {
            box.addView(guideButton("① 开启「悬浮窗」权限", v -> openOverlaySettings()));
        }
        if (needBattery) {
            box.addView(guideButton("② 加入电池省电白名单", v -> requestIgnoreBatteryOptimizations()));
        }
        box.addView(guideButton("③ 允许「开机自启动」", v -> openAutoStartSettings()));
        
        Button close = guideButton("确定", v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        closeLp.setMargins(dp(4), dp(12), dp(4), dp(4));
        box.addView(close, closeLp);
        
        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;
        
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

    private Button guideButton(String text, android.view.View.OnClickListener listener) {
        Button b = new Button(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        b.setText(text);
        b.setTextSize(18);
        b.setTextColor(getResources().getColor(R.color.btn_text));
        b.setBackgroundResource(R.drawable.btn_settings_bg);
        b.setFocusable(true);
        b.setClickable(true);
        b.setAllCaps(false);
        b.setOnClickListener(listener);
        return b;
    }

    private boolean isIgnoringBatteryOptimizations() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void requestIgnoreBatteryOptimizations() {
        if (isIgnoringBatteryOptimizations()) {
            toast("本应用已在省电白名单中，无需设置");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("加入电池省电白名单")
                .setMessage("为避免锁屏服务被系统清理，请允许本应用后台运行。\n\n"
                        + "一般路径：设置 → 应用 → 呵护锁 → 电池/省电 → 允许后台运行（或“不限制”）。\n\n"
                        + "系统如果不支持自动跳转，可点“打开应用详情”手动设置。")
                .setPositiveButton("尝试打开系统设置", (d, w) -> openBatterySettings())
                .setNeutralButton("打开应用详情", (d, w) -> openAppDetailsSettings())
                .setNegativeButton("取消", null)
                .show();
    }

    private void openBatterySettings() {
        try {
            batterySettingsAttempted = true;
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
            return;
        } catch (Exception e) {
            batterySettingsAttempted = false;
            Log.w(TAG, "battery request page unavailable", e);
        }
        try {
            batterySettingsAttempted = true;
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            return;
        } catch (Exception e) {
            batterySettingsAttempted = false;
            Log.w(TAG, "battery settings list unavailable", e);
        }
        toast("系统没有电池设置页，已打开应用详情，请手动允许后台运行");
        openAppDetailsSettings();
    }

    private void openAppDetailsSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            toast("请到系统「设置 → 应用」中找到本应用，手动允许后台运行");
        }
    }

    private void openAutoStartSettings() {
        try {
            Intent miui = new Intent();
            miui.setComponent(new ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"));
            startActivity(miui);
            return;
        } catch (Exception ignored) {
        }
        toast("若没有自启动选项，请到系统「安全中心 → 自启动管理」中允许本应用");
        openAppDetailsSettings();
    }

    private void doEnterChildModeAndLock() {
        pref.setMode(PrefManager.MODE_CHILD);
        pref.setLocked(true);
        pref.setHomeAliasEnabled(this, true);
        pref.stopTimer();
        startLockService();
        Intent lockIntent = new Intent(this, LockScreenActivity.class);
        lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(lockIntent);
    }

    private ComponentName adminComponent() {
        return new ComponentName(this, KidsLockDeviceAdminReceiver.class);
    }

    private boolean isAdminActive() {
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isAdminActive(adminComponent());
    }

    private void toggleAdminProtection() {
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = adminComponent();
        if (dpm == null) {
            toast("当前系统不支持设备管理器");
            return;
        }
        if (dpm.isAdminActive(admin)) {
            new AlertDialog.Builder(this)
                    .setTitle("关闭防卸载保护？")
                    .setMessage("关闭后，本应用会像普通应用一样可以被直接卸载。")
                    .setPositiveButton("关闭", (d, w) -> {
                        try {
                            dpm.removeActiveAdmin(admin);
                            ownerUninstallBlocked = false;
                            toast("已关闭防卸载保护");
                        } catch (Exception e) {
                            toast("取消失败，请到系统设置 → 设备管理器中停用");
                        }
                        updateStatus();
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin);
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "开启后，卸载本应用前必须先停用设备管理器，用于防止孩子误卸载。");
        try {
            startActivity(intent);
        } catch (Exception e) {
            toast("系统没有设备管理器页面，无法开启防卸载保护");
        }
    }

    private void showPinDialog() {
        final StringBuilder pin = new StringBuilder();
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(32), dp(20), dp(32), dp(20));
        box.setMinimumWidth(dp(380));
        
        TextView title = new TextView(this);
        title.setText("设置家长PIN码（4位数字）");
        title.setTextColor(getResources().getColor(R.color.accent));
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        
        final TextView display = new TextView(this);
        display.setText("○  ○  ○  ○");
        display.setTextColor(getResources().getColor(R.color.text_primary));
        display.setTextSize(28);
        display.setLetterSpacing(0.3f);
        display.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams displayLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        displayLp.setMargins(dp(0), dp(16), dp(0), dp(16));
        box.addView(display, displayLp);
        
        final Button save = pinPadButton("保存");
        save.setEnabled(false);
        save.setAlpha(0.5f);
        save.setOnClickListener(v -> {
            if (pin.length() != 4) return;
            pref.setParentPin(pin.toString());
            toast("PIN码已设置");
            if (holder[0] != null) holder[0].dismiss();
        });
        
        for (int row = 0; row < 3; row++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER);
            for (int col = 0; col < 3; col++) {
                final int digit = row * 3 + col + 1;
                Button b = pinPadButton(String.valueOf(digit));
                b.setOnClickListener(v -> appendPinDigit(pin, digit, display, save));
                line.addView(b);
            }
            box.addView(line);
        }
        
        LinearLayout lastRow = new LinearLayout(this);
        lastRow.setOrientation(LinearLayout.HORIZONTAL);
        lastRow.setGravity(Gravity.CENTER);
        
        Button clear = pinPadButton("清除");
        clear.setOnClickListener(v -> {
            pin.setLength(0);
            updatePinDots(display, 0);
            save.setEnabled(false);
            save.setAlpha(0.5f);
        });
        lastRow.addView(clear);
        
        Button zero = pinPadButton("0");
        zero.setOnClickListener(v -> appendPinDigit(pin, 0, display, save));
        lastRow.addView(zero);
        
        Button cancel = pinPadButton("取消");
        cancel.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        lastRow.addView(cancel);
        box.addView(lastRow);
        
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        saveLp.setMargins(dp(4), dp(12), dp(4), dp(4));
        box.addView(save, saveLp);
        
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .create();
        holder[0] = dialog;
        
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

    private Button pinPadButton(String text) {
        Button b = new Button(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), dp(56));
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        b.setText(text);
        b.setTextSize(20);
        b.setTextColor(getResources().getColor(R.color.btn_text));
        b.setBackgroundResource(R.drawable.btn_pin_bg);
        b.setFocusable(true);
        b.setClickable(true);
        b.setAllCaps(false);
        return b;
    }

    private void appendPinDigit(StringBuilder pin, int digit, TextView display, Button save) {
        if (pin.length() >= 4) return;
        pin.append(digit);
        updatePinDots(display, pin.length());
        if (pin.length() == 4) {
            save.setEnabled(true);
            save.setAlpha(1f);
            save.post(() -> save.requestFocus());
        }
    }

    private void updatePinDots(TextView display, int filled) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append("  ");
            sb.append(i < filled ? "●" : "○");
        }
        display.setText(sb.toString());
    }

    private interface YearCallback {
        void onYearEntered(int year);
    }

    private void showSecurityQuestionsDialog() {
        showYearEntryDialog("解锁问题 1/2：母亲的出生年份", "下一步", motherYear ->
                showYearEntryDialog("解锁问题 2/2：父亲的出生年份", "保存", fatherYear -> {
                    pref.setSecurityAnswers(String.valueOf(motherYear), String.valueOf(fatherYear));
                    toast("解锁问题已设置：母亲 " + motherYear + " 年，父亲 " + fatherYear + " 年");
                }));
    }

    private void showYearEntryDialog(String titleText, String actionText, YearCallback callback) {
        final StringBuilder year = new StringBuilder();
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(32), dp(20), dp(32), dp(20));
        box.setMinimumWidth(dp(380));
        
        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(getResources().getColor(R.color.accent));
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        
        TextView hint = new TextView(this);
        hint.setText("请输入 4 位出生年份，例如 1975");
        hint.setTextColor(getResources().getColor(R.color.text_secondary));
        hint.setTextSize(16);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hintLp.setMargins(dp(0), dp(8), dp(0), dp(8));
        box.addView(hint, hintLp);
        
        final TextView display = new TextView(this);
        display.setTextColor(getResources().getColor(R.color.text_primary));
        display.setTextSize(28);
        display.setLetterSpacing(0.3f);
        display.setGravity(Gravity.CENTER);
        updatePinDots(display, 0);
        LinearLayout.LayoutParams displayLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        displayLp.setMargins(dp(0), dp(8), dp(0), dp(12));
        box.addView(display, displayLp);
        
        final Button action = pinPadButton(actionText);
        action.setEnabled(false);
        action.setAlpha(0.5f);
        action.setOnClickListener(v -> {
            if (year.length() != 4) return;
            int value = Integer.parseInt(year.toString());
            if (value < 1900 || value > 2099) {
                toast("年份需在 1900–2099 之间");
                year.setLength(0);
                updatePinDots(display, 0);
                action.setEnabled(false);
                action.setAlpha(0.5f);
                return;
            }
            if (holder[0] != null) holder[0].dismiss();
            callback.onYearEntered(value);
        });
        
        for (int row = 0; row < 3; row++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER);
            for (int col = 0; col < 3; col++) {
                final int digit = row * 3 + col + 1;
                Button b = pinPadButton(String.valueOf(digit));
                b.setOnClickListener(v -> appendPinDigit(year, digit, display, action));
                line.addView(b);
            }
            box.addView(line);
        }
        
        LinearLayout lastRow = new LinearLayout(this);
        lastRow.setOrientation(LinearLayout.HORIZONTAL);
        lastRow.setGravity(Gravity.CENTER);
        
        Button clear = pinPadButton("清除");
        clear.setOnClickListener(v -> {
            year.setLength(0);
            updatePinDots(display, 0);
            action.setEnabled(false);
            action.setAlpha(0.5f);
        });
        lastRow.addView(clear);
        
        Button zero = pinPadButton("0");
        zero.setOnClickListener(v -> appendPinDigit(year, 0, display, action));
        lastRow.addView(zero);
        
        Button cancel = pinPadButton("取消");
        cancel.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        lastRow.addView(cancel);
        box.addView(lastRow);
        
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        actionLp.setMargins(dp(4), dp(12), dp(4), dp(4));
        box.addView(action, actionLp);
        
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .create();
        holder[0] = dialog;
        
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

    private void updateStatus() {
        if (tvMode == null || tvStatus == null || tvRemaining == null
                || tvOverlayHint == null || tvInterval == null
                || tvUnlockCount == null || btnAdminProtect == null || tvAdminHint == null) {
            return;
        }

        boolean child = pref.isChildMode();
        tvMode.setText("当前模式：" + (child ? "孩子模式（答题解锁）" : "家长模式（不弹题）"));
        
        boolean canOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || Settings.canDrawOverlays(this);
        boolean canBattery = isIgnoringBatteryOptimizations();

        tvOverlayHint.setGravity(Gravity.START);
        StringBuilder sb = new StringBuilder();
        
        if (canOverlay) {
            sb.append("✅「悬浮窗」权限：已开启\n开启孩子模式后会正常弹出答题面页，答对设定的题数会自动解锁，而且孩子按HOME也不能绕过锁屏。\n\n");
        } else {
            sb.append("❌「悬浮窗」权限：未开启\n从 Android 10 开始，系统会拦截后台自动弹出答题界面。开启后，到点会用全屏悬浮窗挡住屏幕，点击即可答题；不开启时，按 HOME 可能绕过锁屏。\n\n");
        }

        if (canBattery) {
            sb.append("✅「电池白名单」：已开启\n系统不会为了省电而强行杀掉锁屏服务，确保到点能准时弹题。\n\n");
        } else {
            sb.append("❌「电池白名单」：未开启\n系统为了省电可能会在后台杀掉本应用，导致到点不弹题或计时器失效。请加入白名单。\n\n");
        }

        sb.append("💡「开机自启动」：请手动确认\n若未开启，关机重启后可能无法自动恢复锁屏。请去系统安全中心/自启动管理中允许本应用。");

        tvOverlayHint.setText(sb.toString());
        
        if (canOverlay && canBattery) {
            tvOverlayHint.setTextColor(getResources().getColor(R.color.correct_green));
        } else {
            tvOverlayHint.setTextColor(getResources().getColor(R.color.wrong_red));
        }

        tvInterval.setText("出题间隔（自由观看）：" + formatInterval(pref.getIntervalSeconds()));
        tvUnlockCount.setText("解锁题数：" + pref.getUnlockCount() + " 道连续答对");
        
        if (pref.isLocked()) {
            tvStatus.setText("当前状态：已锁屏");
            tvStatus.setTextColor(getResources().getColor(R.color.wrong_red));
            tvRemaining.setText("请答题解锁");
        } else if (pref.isTimerActive()) {
            long remaining = pref.getRemainingMillis();
            if (remaining <= 0) {
                tvStatus.setText("当前状态：时间到");
                tvStatus.setTextColor(getResources().getColor(R.color.wrong_red));
            } else {
                long totalSec = remaining / 1000;
                tvStatus.setText("当前状态：自由观看中");
                tvStatus.setTextColor(getResources().getColor(R.color.correct_green));
                tvRemaining.setText("距下次答题：" + String.format("%02d:%02d", totalSec / 60, totalSec % 60));
            }
        } else {
            tvStatus.setText("当前状态：待命");
            tvStatus.setTextColor(getResources().getColor(R.color.text_secondary));
            tvRemaining.setText("");
        }

        boolean adminActive = isAdminActive();
        btnAdminProtect.setText(adminActive
                ? "关闭防卸载保护（关闭后才能卸载）"
                : "开启防卸载保护（设备管理器）");
        tvAdminHint.setText(adminActive
                ? "防卸载保护：已开启（卸载前需先在系统设置里停用设备管理器）"
                : "防卸载保护：未开启（孩子可以直接卸载本应用）");
        tvAdminHint.setTextColor(getResources().getColor(
                adminActive ? R.color.correct_green : R.color.wrong_red));
                
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        try {
            if (!adminActive) {
                ownerUninstallBlocked = false;
            } else if (!ownerUninstallBlocked && dpm != null
                    && dpm.isDeviceOwnerApp(getPackageName())) {
                dpm.setUninstallBlocked(adminComponent(), getPackageName(), true);
                ownerUninstallBlocked = true;
            }
        } catch (Exception ignored) {
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void startLockService() {
        Intent serviceIntent = new Intent(this, LockService.class);
        serviceIntent.putExtra("action", "start_timer");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
    }

    private static String formatInterval(int seconds) {
        if (seconds < 60) return seconds + " 秒";
        return (seconds / 60) + " 分钟";
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "MainActivity";
    private PrefManager pref;
    private QuestionBank bank;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean launchedGate = false;
    private AlertDialog vipDialog;

    private TextView tvStatus, tvRemaining, tvMode, tvInterval, tvUnlockCount, tvOverlayHint;
    private TextView tvVipTitle, tvVipSubtitle, tvAdminHint;
    private Button btnEnableChild, btnEnableParent, btnAdminProtect;
    private Button btnBuyVip, btnInputVip;
    
    private GridLayout gridSubjects;
    private CheckBox cbLifeSafety;
    private Spinner spinnerDifficulty, spinnerSemester;
    
    private int currentGrade = 1;
    private final String[] gradeStrings = {"", "一年级", "二年级", "三年级", "四年级", "五年级", "六年级", "初一", "初二", "初三"};
    
    private final String[] diffs = {"简单", "中等", "困难", "不限难度"};
    private final String[] sems = {"上学期", "下学期", "不限学期"};
    
    private boolean permissionPromptShown = false;
    private boolean batterySettingsAttempted = false;
    private boolean ownerUninstallBlocked = false;

    private final Runnable updateRunnable = new Runnable() {
        @Override
        public void run() {
            updateStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pref = new PrefManager(this);

        try {
            bank = QuestionBank.loadFromAssets(this);
        } catch (Exception e) {
            Log.e(TAG, "加载题库异常", e);
            bank = null;
        }

        if (pref.isLocked()) {
            launchedGate = false;
            Intent lockIntent = new Intent(this, LockScreenActivity.class);
            lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(lockIntent);
            finish();
            return;
        }
        if (pref.isChildMode()) {
            launchedGate = false;
            Intent gate = new Intent(this, LockScreenActivity.class);
            gate.putExtra(LockScreenActivity.EXTRA_PARENT_GATE, true);
            gate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(gate);
            finish();
            return;
        }

        setContentView(R.layout.activity_main);
        initViews();
        setupListeners();
        setupFilters(); 
        setupBottomNav(); 
        updateStatus();
        promptPermissionsIfNeeded();
        launchedGate = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (launchedGate) {
            handler.post(updateRunnable);
            refreshMainUI(); 
        }
        if (batterySettingsAttempted) {
            batterySettingsAttempted = false;
            if (!isIgnoringBatteryOptimizations()) {
                toast("如系统页面没有反应，请重新点“②”并选择“打开应用详情”手动允许后台运行");
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(updateRunnable);
    }

    @Override
    public void onBackPressed() {
        if (vipDialog != null && vipDialog.isShowing()) {
            vipDialog.dismiss();
            refreshMainUI();
            return;
        }

        View layoutHome = findViewById(R.id.layoutHomeContainer);
        if (layoutHome != null && layoutHome.getVisibility() != View.VISIBLE) {
            findViewById(R.id.navHome).performClick(); 
        } else {
            super.onBackPressed(); 
        }
    }
    
    private void refreshMainUI() {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            View layoutHome = findViewById(R.id.layoutHomeContainer);
            if (layoutHome != null) {
                layoutHome.requestLayout();
                layoutHome.invalidate();
            }
            updateStatus();
        }, 10);
    }

    private void initViews() {
        tvStatus = findViewById(R.id.tvStatus);
        tvRemaining = findViewById(R.id.tvRemaining);
        tvMode = findViewById(R.id.tvMode);
        tvOverlayHint = findViewById(R.id.tvOverlayHint);
        tvOverlayHint.setOnClickListener(v -> {
            if (isFinishing()) return;
            showPermissionGuideDialog(true, true);
        });
        tvInterval = findViewById(R.id.tvInterval);
        tvUnlockCount = findViewById(R.id.tvUnlockCount);
        btnEnableChild = findViewById(R.id.btnEnableChild);
        btnEnableParent = findViewById(R.id.btnEnableParent);
        btnAdminProtect = findViewById(R.id.btnAdminProtect);
        tvAdminHint = findViewById(R.id.tvAdminHint);
        tvVipTitle = findViewById(R.id.tvVipTitle);
        tvVipSubtitle = findViewById(R.id.tvVipSubtitle);
        btnBuyVip = findViewById(R.id.btnBuyVip);
        btnInputVip = findViewById(R.id.btnInputVip);

        if (pref.isVipValid()) {
            long remainDays = (pref.getVipExpireTime() - System.currentTimeMillis()) / (1000 * 60 * 60 * 24);
            tvVipTitle.setText("VIP 会员生效中");
            tvVipTitle.setTextColor(getResources().getColor(android.R.color.holo_green_dark));
            tvVipSubtitle.setText("剩余有效期：" + Math.max(1, remainDays) + " 天。感谢您的支持！");
            btnBuyVip.setText("续费");
        } else if (!pref.isTrialExpired()) {
            long diff = (System.currentTimeMillis() - pref.getFirstLaunchTime()) / (1000 * 60 * 60 * 24);
            long remainDays = 7 - diff;
            tvVipTitle.setText("试用期剩余 " + remainDays + " 天");
            tvVipTitle.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
            tvVipSubtitle.setText("试用结束后，需要输入 VIP 激活码才能继续锁定应用。");
        } else {
            tvVipTitle.setText("试用已结束");
            tvVipTitle.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
            tvVipSubtitle.setText("锁定功能已受限。请获取 VIP 激活码以继续使用。");
        }

        btnBuyVip.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, WebActivity.class);
            intent.putExtra(WebActivity.EXTRA_URL, "https://biduncle.com/hehusuo/goumai.html");
            startActivity(intent);
        });
        btnInputVip.setOnClickListener(v -> showVipInputDialog());
    }

    private void setupListeners() {
        findViewById(R.id.btnSetPin).setOnClickListener(v -> showPinDialog());
        findViewById(R.id.btnSetSecurity).setOnClickListener(v -> showSecurityQuestionsDialog());
        btnEnableChild.setOnClickListener(v -> enterChildModeAndLock());
        btnEnableParent.setOnClickListener(v -> enterParentMode());
        btnAdminProtect.setOnClickListener(v -> toggleAdminProtection());

        // ================= 🔴 出题间隔（单选逻辑） =================
        RadioGroup rgInterval = findViewById(R.id.rgInterval);
        if (rgInterval != null) {
            rgInterval.setOnCheckedChangeListener((group, checkedId) -> {
                int seconds = -1;
                if (checkedId == R.id.rbInt10) seconds = 10 * 60;
                else if (checkedId == R.id.rbInt15) seconds = 15 * 60;
                else if (checkedId == R.id.rbInt30) seconds = 30 * 60;
                else if (checkedId == R.id.rbInt45) seconds = 45 * 60;
                else if (checkedId == R.id.rbInt60) seconds = 60 * 60;
                else if (checkedId == R.id.rbInt90) seconds = 90 * 60;
                else if (checkedId == R.id.rbInt120) seconds = 120 * 60;
                else if (checkedId == R.id.rbInt10s) seconds = PrefManager.TEST_INTERVAL_SECONDS;

                if (seconds != -1) {
                    pref.setIntervalSeconds(seconds);
                    updateStatus(); // 动态刷新最上面的大标题文字
                    toast("出题间隔设为 " + formatInterval(seconds) + (seconds < 60 ? "（测试用）" : ""));
                }
            });

            // 🔴 核心修复 1：进入页面时先 clearCheck，再精准勾选当前保存的值，防止出现多选
            rgInterval.clearCheck();
            int currentSec = pref.getIntervalSeconds();
            if (currentSec == PrefManager.TEST_INTERVAL_SECONDS) ((RadioButton) findViewById(R.id.rbInt10s)).setChecked(true);
            else if (currentSec == 10 * 60) ((RadioButton) findViewById(R.id.rbInt10)).setChecked(true);
            else if (currentSec == 15 * 60) ((RadioButton) findViewById(R.id.rbInt15)).setChecked(true);
            else if (currentSec == 30 * 60) ((RadioButton) findViewById(R.id.rbInt30)).setChecked(true);
            else if (currentSec == 45 * 60) ((RadioButton) findViewById(R.id.rbInt45)).setChecked(true);
            else if (currentSec == 60 * 60) ((RadioButton) findViewById(R.id.rbInt60)).setChecked(true);
            else if (currentSec == 90 * 60) ((RadioButton) findViewById(R.id.rbInt90)).setChecked(true);
            else if (currentSec == 120 * 60) ((RadioButton) findViewById(R.id.rbInt120)).setChecked(true);
        }

        // ================= 🔴 解锁题数（单选逻辑） =================
        RadioGroup rgUnlockCount = findViewById(R.id.rgUnlockCount);
        if (rgUnlockCount != null) {
            rgUnlockCount.setOnCheckedChangeListener((group, checkedId) -> {
                int count = 3; // 默认3题
                if (checkedId == R.id.rbUnlock1) count = 1;
                else if (checkedId == R.id.rbUnlock3) count = 3;
                else if (checkedId == R.id.rbUnlock5) count = 5;
                else if (checkedId == R.id.rbUnlock10) count = 10;

                pref.setUnlockCount(count);
                updateStatus();
                toast("解锁题数设为 " + count + " 题");
            });

            // 🔴 核心修复 2：同上，先 clearCheck 防多选
            rgUnlockCount.clearCheck();
            int currentCount = pref.getUnlockCount();
            if (currentCount == 1) ((RadioButton) findViewById(R.id.rbUnlock1)).setChecked(true);
            else if (currentCount == 3) ((RadioButton) findViewById(R.id.rbUnlock3)).setChecked(true);
            else if (currentCount == 5) ((RadioButton) findViewById(R.id.rbUnlock5)).setChecked(true);
            else if (currentCount == 10) ((RadioButton) findViewById(R.id.rbUnlock10)).setChecked(true);
        }

        EditText etCustomInterval = findViewById(R.id.etCustomInterval);
        Button btnApplyCustomInterval = findViewById(R.id.btnApplyCustomInterval);
        if (btnApplyCustomInterval != null) {
            btnApplyCustomInterval.setOnClickListener(v -> {
                String input = etCustomInterval.getText().toString().trim();
                if (!input.isEmpty()) {
                    try {
                        int mins = Integer.parseInt(input);
                        if (mins > 0 && mins <= 1440) {
                            pref.setIntervalSeconds(mins * 60);
                            updateStatus();
                            toast("已设置为 " + mins + " 分钟");
                            if (rgInterval != null) rgInterval.clearCheck();
                        } else {
                            toast("请输入1~1440之间的分钟数");
                        }
                    } catch (Exception e) {
                        toast("输入格式错误");
                    }
                }
            });
        }
        
        findViewById(R.id.btnSyncBank).setOnClickListener(v -> syncBankFromCloud());
    }

    // ================= 底部导航栏逻辑 =================
    private void setupBottomNav() {
        TextView navHome = findViewById(R.id.navHome);
        TextView navSettings = findViewById(R.id.navSettings);
        TextView navStats = findViewById(R.id.navStats);
        TextView navMine = findViewById(R.id.navMine);

        View layoutHome = findViewById(R.id.layoutHomeContainer);
        View layoutSettings = findViewById(R.id.layoutSettingsContainer);
        View layoutStats = findViewById(R.id.layoutStatsContainer);
        View layoutMine = findViewById(R.id.layoutMineContainer);

        navHome.setOnClickListener(v -> {
            layoutHome.setVisibility(View.VISIBLE);
            layoutSettings.setVisibility(View.GONE);
            layoutStats.setVisibility(View.GONE);
            layoutMine.setVisibility(View.GONE);
            updateNavTextColor(navHome);
        });

        navSettings.setOnClickListener(v -> {
            layoutHome.setVisibility(View.GONE);
            layoutSettings.setVisibility(View.VISIBLE);
            layoutStats.setVisibility(View.GONE);
            layoutMine.setVisibility(View.GONE);
            updateNavTextColor(navSettings);
        });

        navStats.setOnClickListener(v -> {
            layoutHome.setVisibility(View.GONE);
            layoutSettings.setVisibility(View.GONE);
            layoutStats.setVisibility(View.VISIBLE);
            layoutMine.setVisibility(View.GONE);
            updateNavTextColor(navStats);
            loadStatistics(); 
        });

        navMine.setOnClickListener(v -> {
            layoutHome.setVisibility(View.GONE);
            layoutSettings.setVisibility(View.GONE);
            layoutStats.setVisibility(View.GONE);
            layoutMine.setVisibility(View.VISIBLE);
            updateNavTextColor(navMine);
            setupMinePage();
        });
    }

    private void updateNavTextColor(TextView activeNav) {
        int activeColor = Color.parseColor("#4CAF50");
        int inactiveColor = Color.parseColor("#999999");

        ((TextView) findViewById(R.id.navHome)).setTextColor(inactiveColor);
        ((TextView) findViewById(R.id.navSettings)).setTextColor(inactiveColor);
        ((TextView) findViewById(R.id.navStats)).setTextColor(inactiveColor);
        ((TextView) findViewById(R.id.navMine)).setTextColor(inactiveColor);

        activeNav.setTextColor(activeColor);
    }

    // ================= 🔴 我的页面（病毒营销核心逻辑） =================
    private void setupMinePage() {
        TextView tvMineVipStatus = findViewById(R.id.tvMineVipStatus);
        TextView tvMineVipDesc = findViewById(R.id.tvMineVipDesc);
        TextView tvMineInviteCode = findViewById(R.id.tvMineInviteCode);
        TextView tvMineInviteProgress = findViewById(R.id.tvMineInviteProgress);
        TextView tvMineDeviceId = findViewById(R.id.tvMineDeviceId);
        TextView tvMineVersion = findViewById(R.id.tvMineVersion);

        if (pref.isVipValid()) {
            long remainDays = (pref.getVipExpireTime() - System.currentTimeMillis()) / (1000 * 60 * 60 * 24);
            tvMineVipStatus.setText("VIP 生效中 (剩余 " + Math.max(1, remainDays) + " 天)");
            tvMineVipStatus.setTextColor(Color.parseColor("#4CAF50"));
            tvMineVipDesc.setText("所有功能均可无限次使用。邀请好友可继续累加时长。");
        } else if (!pref.isTrialExpired()) {
            long diff = (System.currentTimeMillis() - pref.getFirstLaunchTime()) / (1000 * 60 * 60 * 24);
            long remainDays = Math.max(1, 7 - diff);
            tvMineVipStatus.setText("试用期剩余 " + remainDays + " 天");
            tvMineVipStatus.setTextColor(Color.parseColor("#E53935"));
            tvMineVipDesc.setText("试用结束后，需要输入 VIP 激活码才能继续锁定应用。");
        } else {
            tvMineVipStatus.setText("试用已结束");
            tvMineVipStatus.setTextColor(Color.parseColor("#E53935"));
            tvMineVipDesc.setText("锁定数量降为 2 个。邀请 3 位好友可再得 3 个月。");
        }

        tvMineInviteCode.setText(pref.getInviteCode());

        int inviteCount = pref.getInviteCount();
        tvMineInviteProgress.setText("已邀请 " + inviteCount + " 人，还差 " + Math.max(0, 3 - (inviteCount % 3)) + " 人可 +3 个月");

        tvMineDeviceId.setText(pref.getDeviceId());

        try {
            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            tvMineVersion.setText(pInfo.versionName + " (版本号 " + pInfo.versionCode + ")");
        } catch (Exception e) {
            tvMineVersion.setText("1.0.0");
        }

        String finalInviteCode = pref.getInviteCode();
        findViewById(R.id.btnCopyCode).setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText("邀请码", finalInviteCode);
            clipboard.setPrimaryClip(clip);
            toast("邀请码已复制，快去分享给家长群吧！");
        });

        findViewById(R.id.btnShareCode).setOnClickListener(v -> {
            Intent sendIntent = new Intent();
            sendIntent.setAction(Intent.ACTION_SEND);
            sendIntent.putExtra(Intent.EXTRA_TEXT, "我在用《呵护锁》给孩子防沉迷，答题才能解锁手机，特别好用！填我的邀请码 " + finalInviteCode + " ，咱们俩都能增加 VIP 时长！下载链接：https://biduncle.com/hehusuo/");
            sendIntent.setType("text/plain");
            startActivity(Intent.createChooser(sendIntent, "分享给好友"));
        });

        findViewById(R.id.btnInputInviteCode).setOnClickListener(v -> {
            if (pref.hasUsedInviteCode()) {
                toast("每台设备只能填写一次邀请码哦！");
                return;
            }
            showInputInviteDialog();
        });
    }

    private void showInputInviteDialog() {
        EditText input = new EditText(this);
        input.setHint("请输入对方给你的 6 位邀请码");
        input.setSingleLine(true);
        
        new AlertDialog.Builder(this)
                .setTitle("填写邀请码")
                .setView(input)
                .setPositiveButton("确定", (dialog, which) -> {
                    String code = input.getText().toString().trim().toUpperCase();
                    if (code.length() != 6) {
                        toast("邀请码格式错误");
                        return;
                    }
                    if (code.equals(pref.getInviteCode())) {
                        toast("不能填写自己的邀请码");
                        return;
                    }
                    requestBindInviteCode(code); // 🔴 调用网络请求
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void requestBindInviteCode(String code) {
        new Thread(() -> {
            try {
                String url = "https://biduncle.com/wp-json/quizlock/v1/invite/bind";
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

                JSONObject postData = new JSONObject();
                postData.put("invite_code", code);
                postData.put("invitee_device", pref.getDeviceId()); 

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(postData.toString().getBytes("UTF-8"));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    InputStream is = conn.getInputStream();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    reader.close();

                    JSONObject json = new JSONObject(response.toString());
                    String msg = json.optString("message", "绑定成功！");
                    int rewardDays = json.optInt("reward_days", 7);

                    runOnUiThread(() -> {
                        pref.setHasUsedInviteCode(true);
                        pref.addVipExpireTime(rewardDays); 
                        toast(msg);
                        setupMinePage(); 
                    });
                } else {
                    runOnUiThread(() -> toast("邀请码无效或已被使用"));
                }
                conn.disconnect();
            } catch (Exception e) {
                runOnUiThread(() -> toast("网络错误，请稍后再试"));
            }
        }).start();
    }

    // ================= 统计页面真实数据逻辑 =================
    private void loadStatistics() {
        int totalCount = pref.getTotalAnswered();
        int totalCorrect = pref.getTotalCorrect();
        int accuracy = totalCount == 0 ? 0 : Math.round((totalCorrect * 100.0f) / totalCount);

        TextView tvTotalCount = findViewById(R.id.tvStatTotalCount);
        TextView tvAccuracy = findViewById(R.id.tvStatAccuracy);
        if (tvTotalCount != null) tvTotalCount.setText(totalCount + " 题");
        if (tvAccuracy != null) tvAccuracy.setText(accuracy + "%");

        renderPeriodStats(findViewById(R.id.llStat7Days));
        renderPeriodStats(findViewById(R.id.llStat10Days));
        renderPeriodStats(findViewById(R.id.llStat30Days));

        renderWrongQuestions();
    }

    private void renderPeriodStats(LinearLayout container) {
        if (container == null) return;
        container.removeAllViews();

        String filterStr = pref.getFilterSubjects();
        List<String> selectedSubjects = new ArrayList<>();
        
        if (filterStr != null && !filterStr.isEmpty()) {
            for (String s : filterStr.split(",")) {
                if (!s.trim().isEmpty()) {
                    selectedSubjects.add(s.trim());
                }
            }
        } else {
            TextView tv = new TextView(this);
            tv.setText("尚未配置学科，请前往「设置」选择。");
            tv.setTextColor(Color.parseColor("#999999"));
            container.addView(tv);
            return;
        }

        for (String sub : selectedSubjects) {
            int count = pref.getSubCount(sub);
            int correct = pref.getSubCorrect(sub);
            
            String accuracyStr = count == 0 ? "0%" : Math.round((correct * 100.0f) / count) + "%";
            
            String analysis;
            if (count == 0) {
                analysis = "暂无数据，无法分析。";
            } else {
                float acc = (correct * 100.0f) / count;
                if (acc >= 90) analysis = "优秀，继续保持！";
                else if (acc >= 80) analysis = "良好，还有提升空间。";
                else if (acc >= 60) analysis = "及格，需加强练习。";
                else analysis = "薄弱，建议重点攻克。";
            }

            View item = getLayoutInflater().inflate(android.R.layout.simple_list_item_2, null);
            TextView text1 = item.findViewById(android.R.id.text1);
            TextView text2 = item.findViewById(android.R.id.text2);
            
            text1.setText(sub + "：" + count + "题 | 正确率 " + accuracyStr);
            text1.setTextColor(Color.parseColor("#333333"));
            text2.setText("成绩分析：" + analysis);
            text2.setTextColor(Color.parseColor("#666666"));

            container.addView(item);
        }
    }

    private void renderWrongQuestions() {
        LinearLayout wrongContainer = findViewById(R.id.llStatWrongQuestions);
        TextView wrongOverview = findViewById(R.id.tvStatWrongOverview);
        if (wrongContainer == null || wrongOverview == null) return;

        wrongContainer.removeAllViews();
        
        int totalWrong = pref.getTotalAnswered() - pref.getTotalCorrect();
        
        if (totalWrong <= 0) {
            TextView tv = new TextView(this);
            tv.setText("暂无数据。");
            tv.setTextColor(Color.parseColor("#999999"));
            tv.setPadding(0, 16, 0, 16);
            wrongContainer.addView(tv);
            wrongOverview.setText("累计错题：0 道。");
        } else {
            TextView tv = new TextView(this);
            tv.setText("暂无具体排行，请答题后查看。");
            tv.setTextColor(Color.parseColor("#999999"));
            tv.setPadding(0, 16, 0, 16);
            wrongContainer.addView(tv);
            wrongOverview.setText("累计错题：" + totalWrong + " 道。");
        }
    }

    // ================= 题库联动与预览逻辑 =================
    private void setupFilters() {
        gridSubjects = findViewById(R.id.gridSubjects);
        cbLifeSafety = findViewById(R.id.cbLifeSafety);
        spinnerSemester = findViewById(R.id.spinnerSemester);
        spinnerDifficulty = findViewById(R.id.spinnerDifficulty);

        ArrayAdapter<String> semAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, sems) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView v = (TextView) super.getView(position, convertView, parent);
                v.setTextColor(Color.parseColor("#333333"));
                return v;
            }
        };
        ArrayAdapter<String> diffAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, diffs) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView v = (TextView) super.getView(position, convertView, parent);
                v.setTextColor(Color.parseColor("#333333"));
                return v;
            }
        };
        spinnerSemester.setAdapter(semAdapter);
        spinnerDifficulty.setAdapter(diffAdapter);

        int[] gradeIds = {R.id.cbG1, R.id.cbG2, R.id.cbG3, R.id.cbG4, R.id.cbG5, R.id.cbG6, R.id.cbG7, R.id.cbG8, R.id.cbG9};

        for (int i = 0; i < gradeIds.length; i++) {
            final int grade = i + 1;
            CheckBox cb = findViewById(gradeIds[i]);
            cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    for (int id : gradeIds) {
                        if (id != gradeIds[grade - 1]) {
                            ((CheckBox) findViewById(id)).setChecked(false);
                        }
                    }
                    currentGrade = grade;
                    updateSubjectsForGrade(grade);
                    updateBankPreview(); 
                    pref.setGrade(currentGrade);
                }
            });
        }

        cbLifeSafety.setOnCheckedChangeListener((buttonView, isChecked) -> updateBankPreview());
        
        spinnerSemester.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { updateBankPreview(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        spinnerDifficulty.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { updateBankPreview(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        int savedGrade = pref.getGrade();
        if (savedGrade >= 1 && savedGrade <= 9) {
            currentGrade = savedGrade;
            ((CheckBox) findViewById(gradeIds[currentGrade - 1])).setChecked(true);
            updateSubjectsForGrade(currentGrade);
        } else {
            ((CheckBox) findViewById(R.id.cbG1)).setChecked(true);
            updateSubjectsForGrade(1);
        }
        
        updateBankPreview(); 
    }

    private void updateSubjectsForGrade(int grade) {
        gridSubjects.removeAllViews();
        String[] subjects;

        if (grade >= 1 && grade <= 6) {
            subjects = new String[]{"语文", "数学", "英语", "科学"};
        } else if (grade == 7) {
            subjects = new String[]{"语文", "数学", "英语", "历史", "地理", "生物", "道法"};
        } else if (grade == 8) {
            subjects = new String[]{"语文", "数学", "英语", "历史", "地理", "生物", "物理", "道法"};
        } else {
            subjects = new String[]{"语文", "数学", "英语", "历史", "物理", "化学", "道法"};
        }

        String savedSubjectsStr = pref.getFilterSubjects();
        
        for (String subject : subjects) {
            CheckBox cb = new CheckBox(this);
            cb.setText(subject);
            cb.setTextColor(Color.parseColor("#333333"));
            
            if (savedSubjectsStr == null || savedSubjectsStr.isEmpty()) {
                cb.setChecked(true);
            } else {
                cb.setChecked(savedSubjectsStr.contains(subject));
            }
            
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            params.setMargins(0, 0, 0, 16);
            cb.setLayoutParams(params);
            
            cb.setOnCheckedChangeListener((buttonView, isChecked) -> updateBankPreview());
            
            gridSubjects.addView(cb);
        }
    }

    private void updateBankPreview() {
        TextView tvPreview = findViewById(R.id.tvBankPreview);
        if (tvPreview == null) return;

        StringBuilder sb = new StringBuilder("当前配置：");
        
        sb.append(gradeStrings[currentGrade]).append(" / ");

        List<String> selectedSubjects = new ArrayList<>();
        for (int i = 0; i < gridSubjects.getChildCount(); i++) {
            CheckBox cb = (CheckBox) gridSubjects.getChildAt(i);
            if (cb.isChecked()) {
                selectedSubjects.add(cb.getText().toString());
            }
        }
        if (selectedSubjects.isEmpty()) {
            sb.append("未选学科");
        } else {
            sb.append(String.join("、", selectedSubjects));
        }
        sb.append(" / ");

        sb.append(sems[spinnerSemester.getSelectedItemPosition()]).append(" / ");
        sb.append(diffs[spinnerDifficulty.getSelectedItemPosition()]);

        if (cbLifeSafety.isChecked()) {
            sb.append(" / 生活安全");
        }

        tvPreview.setText(sb.toString());
        tvPreview.setTextColor(Color.parseColor("#1E5A46"));
    }

    private void syncBankFromCloud() {
        List<String> selectedGrades = new ArrayList<>();
        
        String uiGradeStr = gradeStrings[currentGrade]; 
        String dbGradeStr = uiGradeStr;
        
        if (currentGrade >= 1 && currentGrade <= 6) {
            dbGradeStr = "小学" + uiGradeStr; 
        } else if (currentGrade == 7) {
            dbGradeStr = "初中一年级";
        } else if (currentGrade == 8) {
            dbGradeStr = "初中二年级";
        } else if (currentGrade == 9) {
            dbGradeStr = "初中三年级";
        }
        
        selectedGrades.add(dbGradeStr); 

        List<String> selectedSubjects = new ArrayList<>();
        for (int i = 0; i < gridSubjects.getChildCount(); i++) {
            CheckBox cb = (CheckBox) gridSubjects.getChildAt(i);
            if (cb.isChecked()) {
                selectedSubjects.add(cb.getText().toString());
            }
        }
        
        boolean includeLifeSafety = cbLifeSafety.isChecked();

        if (selectedSubjects.isEmpty() && !includeLifeSafety) {
            toast("请至少选择一个学科或生活安全");
            return;
        }

        if (includeLifeSafety) {
            selectedSubjects.add("生活安全");
        }

        String selectedSemester = "0";
        int semPos = spinnerSemester.getSelectedItemPosition();
        if (semPos == 0) {
            selectedSemester = "1"; 
        } else if (semPos == 1) {
            selectedSemester = "2"; 
        } else if (semPos == 2) {
            selectedSemester = "0"; 
        }

        String selectedDiff = "all";
        int diffPos = spinnerDifficulty.getSelectedItemPosition();
        if (diffPos == 0) selectedDiff = "easy";
        else if (diffPos == 1) selectedDiff = "medium";
        else if (diffPos == 2) selectedDiff = "hard";
        else if (diffPos == 3) selectedDiff = "all";

        pref.saveFilterSettings(
            dbGradeStr, 
            selectedDiff, 
            String.join(",", selectedSubjects)
        );
        
        pref.setGrade(currentGrade);

        toast("正在从云端同步题库...");
        final String finalSemester = selectedSemester;
        final String finalDiff = selectedDiff;

        new Thread(() -> {
            try {
                String url = "https://biduncle.com/wp-json/quizlock/v1/bank/fetch";
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

                JSONObject postData = new JSONObject();
                postData.put("grades", new JSONArray(selectedGrades));
                postData.put("subjects", new JSONArray(selectedSubjects));
                postData.put("semester", finalSemester);
                postData.put("difficulties", new JSONArray().put(finalDiff));
                postData.put("include_life", includeLifeSafety);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(postData.toString().getBytes("UTF-8"));
                }

                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    InputStream is = conn.getInputStream();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    reader.close();

                    String jsonStr = response.toString();
                    boolean isValidBank = false;
                    try {
                        JSONObject json = new JSONObject(jsonStr);
                        if (json.has("items")) {
                            JSONArray items = json.getJSONArray("items");
                            if (items.length() > 0) {
                                isValidBank = true;
                            }
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析云端返回的 JSON 失败", e);
                    }

                    if (!isValidBank) {
                        final String debugMsg = jsonStr.length() > 100 ? jsonStr.substring(0, 100) + "..." : jsonStr;
                        runOnUiThread(() -> toast("同步失败，返回内容：" + debugMsg));
                        Log.e("SERVER_DEBUG", "服务器返回了: " + jsonStr);
                        conn.disconnect();
                        return; 
                    }

                    try (java.io.FileOutputStream fos = openFileOutput("questions_cache.json", MODE_PRIVATE)) {
                        fos.write(jsonStr.getBytes());
                    }

                    runOnUiThread(() -> {
                        try {
                            bank = QuestionBank.loadFromAssets(this);
                            toast("题库同步成功！锁屏将使用最新题库。");
                            
                            TextView tvPreview = findViewById(R.id.tvBankPreview);
                            if (tvPreview != null) {
                                tvPreview.setText("✅ 已同步 -> " + tvPreview.getText().toString().replace("当前配置：", ""));
                            }
                        } catch (Exception e) {
                            Log.e(TAG, "刷新题库失败", e);
                            toast("题库已下载，但解析失败");
                        }
                    });
                } else {
                    runOnUiThread(() -> toast("同步失败，服务器错误码：" + responseCode));
                }
                conn.disconnect();
            } catch (Exception e) {
                runOnUiThread(() -> toast("网络错误，同步失败，请检查网络或服务器地址"));
            }
        }).start();
    }

    // ================= 剩余代码（VIP、权限、PIN、设备管理器、UI更新） =================
    
    private void showVipInputDialog() {
        if (vipDialog != null && vipDialog.isShowing()) return;
        
        EditText input = new EditText(this);
        input.setHint("请输入激活码 (例如 VIP1-XXXX-XXXX)");
        input.setSingleLine(true);
        
        vipDialog = new AlertDialog.Builder(this)
                .setTitle("激活 VIP")
                .setView(input)
                .setPositiveButton("激活", (dialog, which) -> {
                    String code = input.getText().toString().trim();
                    if (code.isEmpty()) {
                        toast("激活码不能为空");
                        return;
                    }
                    verifyVipCode(code);
                })
                .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                .setCancelable(true)
                .create();
                
        vipDialog.setOnDismissListener(dialog -> refreshMainUI());
        vipDialog.show();
    }

    private void verifyVipCode(String code) {
        new Thread(() -> {
            try {
                String url = "https://biduncle.com/wp-json/quizlock/v1/vip/verify";
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                String postData = "code=" + URLEncoder.encode(code, "UTF-8");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(postData.getBytes("UTF-8"));
                }
                int responseCode = conn.getResponseCode();
                if (responseCode == 200) {
                    InputStream is = conn.getInputStream();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    reader.close();
                    int validDays = 30;
                    try {
                        JSONObject jsonObject = new JSONObject(response.toString());
                        if (jsonObject.has("valid_days")) {
                            validDays = jsonObject.getInt("valid_days");
                        }
                    } catch (Exception e) {
                        Log.e("VIP", "解析天数失败", e);
                    }
                    final int finalValidDays = validDays;
                    runOnUiThread(() -> {
                        pref.setVipExpireTime(finalValidDays);
                        toast("激活成功！有效期已增加 " + finalValidDays + " 天");
                        recreate();
                    });
                } else {
                    runOnUiThread(() -> toast("激活失败，激活码无效或已被使用"));
                }
                conn.disconnect();
            } catch (Exception e) {
                runOnUiThread(() -> toast("网络错误，请稍后再试"));
            }
        }).start();
    }

    private void enterParentMode() {
        pref.setMode(PrefManager.MODE_PARENT);
        pref.setLocked(false);
        pref.setHomeAliasEnabled(this, false);
        pref.stopTimer();
        stopService(new Intent(this, LockService.class));
        toast("已切换到家长模式，锁屏已解除，不再弹题");
        updateStatus();
    }

    private void enterChildModeAndLock() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("建议开启「悬浮窗」权限")
                    .setMessage("从 Android 10 开始，系统会拦截后台自动弹出答题界面。\n"
                            + "开启「悬浮窗/显示在其他应用上层」后，到点会用全屏悬浮窗挡住屏幕，点击即可答题；"
                            + "不开启时，按 HOME 也可能绕过锁屏。")
                    .setPositiveButton("去开启", (d, w) -> openOverlaySettings())
                    .setNegativeButton("仍要锁屏", (d, w) -> doEnterChildModeAndLock())
                    .show();
            return;
        }
        doEnterChildModeAndLock();
    }

    private void openOverlaySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e2) {
                toast("请在系统设置 → 应用权限中开启「悬浮窗/显示在其他应用上层」");
            }
        }
    }

    private boolean needsOverlayPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this);
    }

    private void promptPermissionsIfNeeded() {
        if (permissionPromptShown) return;
        boolean needOverlay = needsOverlayPermission();
        boolean needBattery = !isIgnoringBatteryOptimizations();
        boolean autoStartGuideSeen = getSharedPreferences("kids_lock_ui", MODE_PRIVATE)
                .getBoolean("autostart_guide_seen", false);
        if (!needOverlay && !needBattery && autoStartGuideSeen) return;
        permissionPromptShown = true;
        getSharedPreferences("kids_lock_ui", MODE_PRIVATE)
                .edit().putBoolean("autostart_guide_seen", true).apply();
        showPermissionGuideDialog(needOverlay, needBattery);
    }

    private void showPermissionGuideDialog(boolean needOverlay, boolean needBattery) {
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(28), dp(20), dp(28), dp(20));
        box.setMinimumWidth(dp(520));
        box.setBackgroundColor(getResources().getColor(R.color.settings_bg));
        
        TextView title = new TextView(this);
        title.setText("开机自动锁屏还需要以下设置");
        title.setTextColor(getResources().getColor(R.color.accent));
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        
        TextView desc = new TextView(this);
        desc.setText("建议全部开启，否则关机重启或到点后可能无法自动弹题：");
        desc.setTextColor(getResources().getColor(R.color.text_secondary));
        desc.setTextSize(16);
        desc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.setMargins(dp(0), dp(8), dp(0), dp(12));
        box.addView(desc, descLp);
        
        if (needOverlay) {
            box.addView(guideButton("① 开启「悬浮窗」权限", v -> openOverlaySettings()));
        }
        if (needBattery) {
            box.addView(guideButton("② 加入电池省电白名单", v -> requestIgnoreBatteryOptimizations()));
        }
        box.addView(guideButton("③ 允许「开机自启动」", v -> openAutoStartSettings()));
        
        Button close = guideButton("确定", v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        closeLp.setMargins(dp(4), dp(12), dp(4), dp(4));
        box.addView(close, closeLp);
        
        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;

        if (dialog.getWindow() != null) {
        dialog.getWindow().setDimAmount(0.6f);
        }

        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
        }

    private Button guideButton(String text, android.view.View.OnClickListener listener) {
        Button b = new Button(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        b.setText(text);
        b.setTextSize(18);
        b.setTextColor(getResources().getColor(R.color.btn_text));
        b.setBackgroundResource(R.drawable.btn_settings_bg);
        b.setFocusable(true);
        b.setClickable(true);
        b.setAllCaps(false);
        b.setOnClickListener(listener);
        return b;
    }

    private boolean isIgnoringBatteryOptimizations() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void requestIgnoreBatteryOptimizations() {
        if (isIgnoringBatteryOptimizations()) {
            toast("本应用已在省电白名单中，无需设置");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("加入电池省电白名单")
                .setMessage("为避免锁屏服务被系统清理，请允许本应用后台运行。\n\n"
                        + "一般路径：设置 → 应用 → 呵护锁 → 电池/省电 → 允许后台运行（或“不限制”）。\n\n"
                        + "系统如果不支持自动跳转，可点“打开应用详情”手动设置。")
                .setPositiveButton("尝试打开系统设置", (d, w) -> openBatterySettings())
                .setNeutralButton("打开应用详情", (d, w) -> openAppDetailsSettings())
                .setNegativeButton("取消", null)
                .show();
    }

    private void openBatterySettings() {
        try {
            batterySettingsAttempted = true;
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
            return;
        } catch (Exception e) {
            batterySettingsAttempted = false;
            Log.w(TAG, "battery request page unavailable", e);
        }
        try {
            batterySettingsAttempted = true;
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            return;
        } catch (Exception e) {
            batterySettingsAttempted = false;
            Log.w(TAG, "battery settings list unavailable", e);
        }
        toast("系统没有电池设置页，已打开应用详情，请手动允许后台运行");
        openAppDetailsSettings();
    }

    private void openAppDetailsSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            toast("请到系统「设置 → 应用」中找到本应用，手动允许后台运行");
        }
    }

    private void openAutoStartSettings() {
        try {
            Intent miui = new Intent();
            miui.setComponent(new ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"));
            startActivity(miui);
            return;
        } catch (Exception ignored) {
        }
        toast("若没有自启动选项，请到系统「安全中心 → 自启动管理」中允许本应用");
        openAppDetailsSettings();
    }

    private void doEnterChildModeAndLock() {
        pref.setMode(PrefManager.MODE_CHILD);
        pref.setLocked(true);
        pref.setHomeAliasEnabled(this, true);
        pref.stopTimer();
        startLockService();
        Intent lockIntent = new Intent(this, LockScreenActivity.class);
        lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(lockIntent);
    }

    private ComponentName adminComponent() {
        return new ComponentName(this, KidsLockDeviceAdminReceiver.class);
    }

    private boolean isAdminActive() {
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isAdminActive(adminComponent());
    }

    private void toggleAdminProtection() {
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = adminComponent();
        if (dpm == null) {
            toast("当前系统不支持设备管理器");
            return;
        }
        if (dpm.isAdminActive(admin)) {
            new AlertDialog.Builder(this)
                    .setTitle("关闭防卸载保护？")
                    .setMessage("关闭后，本应用会像普通应用一样可以被直接卸载。")
                    .setPositiveButton("关闭", (d, w) -> {
                        try {
                            dpm.removeActiveAdmin(admin);
                            ownerUninstallBlocked = false;
                            toast("已关闭防卸载保护");
                        } catch (Exception e) {
                            toast("取消失败，请到系统设置 → 设备管理器中停用");
                        }
                        updateStatus();
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin);
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "开启后，卸载本应用前必须先停用设备管理器，用于防止孩子误卸载。");
        try {
            startActivity(intent);
        } catch (Exception e) {
            toast("系统没有设备管理器页面，无法开启防卸载保护");
        }
    }

    private void showPinDialog() {
        final StringBuilder pin = new StringBuilder();
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(32), dp(20), dp(32), dp(20));
        box.setMinimumWidth(dp(380));
        
        TextView title = new TextView(this);
        title.setText("设置家长PIN码（4位数字）");
        title.setTextColor(getResources().getColor(R.color.accent));
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        
        final TextView display = new TextView(this);
        display.setText("○  ○  ○  ○");
        display.setTextColor(getResources().getColor(R.color.text_primary));
        display.setTextSize(28);
        display.setLetterSpacing(0.3f);
        display.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams displayLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        displayLp.setMargins(dp(0), dp(16), dp(0), dp(16));
        box.addView(display, displayLp);
        
        final Button save = pinPadButton("保存");
        save.setEnabled(false);
        save.setAlpha(0.5f);
        save.setOnClickListener(v -> {
            if (pin.length() != 4) return;
            pref.setParentPin(pin.toString());
            toast("PIN码已设置");
            if (holder[0] != null) holder[0].dismiss();
        });
        
        for (int row = 0; row < 3; row++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER);
            for (int col = 0; col < 3; col++) {
                final int digit = row * 3 + col + 1;
                Button b = pinPadButton(String.valueOf(digit));
                b.setOnClickListener(v -> appendPinDigit(pin, digit, display, save));
                line.addView(b);
            }
            box.addView(line);
        }
        
        LinearLayout lastRow = new LinearLayout(this);
        lastRow.setOrientation(LinearLayout.HORIZONTAL);
        lastRow.setGravity(Gravity.CENTER);
        
        Button clear = pinPadButton("清除");
        clear.setOnClickListener(v -> {
            pin.setLength(0);
            updatePinDots(display, 0);
            save.setEnabled(false);
            save.setAlpha(0.5f);
        });
        lastRow.addView(clear);
        
        Button zero = pinPadButton("0");
        zero.setOnClickListener(v -> appendPinDigit(pin, 0, display, save));
        lastRow.addView(zero);
        
        Button cancel = pinPadButton("取消");
        cancel.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        lastRow.addView(cancel);
        box.addView(lastRow);
        
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        saveLp.setMargins(dp(4), dp(12), dp(4), dp(4));
        box.addView(save, saveLp);
        
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .create();
        holder[0] = dialog;
        
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

    private Button pinPadButton(String text) {
        Button b = new Button(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), dp(56));
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        b.setText(text);
        b.setTextSize(20);
        b.setTextColor(getResources().getColor(R.color.btn_text));
        b.setBackgroundResource(R.drawable.btn_pin_bg);
        b.setFocusable(true);
        b.setClickable(true);
        b.setAllCaps(false);
        return b;
    }

    private void appendPinDigit(StringBuilder pin, int digit, TextView display, Button save) {
        if (pin.length() >= 4) return;
        pin.append(digit);
        updatePinDots(display, pin.length());
        if (pin.length() == 4) {
            save.setEnabled(true);
            save.setAlpha(1f);
            save.post(() -> save.requestFocus());
        }
    }

    private void updatePinDots(TextView display, int filled) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append("  ");
            sb.append(i < filled ? "●" : "○");
        }
        display.setText(sb.toString());
    }

    private interface YearCallback {
        void onYearEntered(int year);
    }

    private void showSecurityQuestionsDialog() {
        showYearEntryDialog("解锁问题 1/2：母亲的出生年份", "下一步", motherYear ->
                showYearEntryDialog("解锁问题 2/2：父亲的出生年份", "保存", fatherYear -> {
                    pref.setSecurityAnswers(String.valueOf(motherYear), String.valueOf(fatherYear));
                    toast("解锁问题已设置：母亲 " + motherYear + " 年，父亲 " + fatherYear + " 年");
                }));
    }

    private void showYearEntryDialog(String titleText, String actionText, YearCallback callback) {
        final StringBuilder year = new StringBuilder();
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(32), dp(20), dp(32), dp(20));
        box.setMinimumWidth(dp(380));
        
        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(getResources().getColor(R.color.accent));
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        
        TextView hint = new TextView(this);
        hint.setText("请输入 4 位出生年份，例如 1975");
        hint.setTextColor(getResources().getColor(R.color.text_secondary));
        hint.setTextSize(16);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hintLp.setMargins(dp(0), dp(8), dp(0), dp(8));
        box.addView(hint, hintLp);
        
        final TextView display = new TextView(this);
        display.setTextColor(getResources().getColor(R.color.text_primary));
        display.setTextSize(28);
        display.setLetterSpacing(0.3f);
        display.setGravity(Gravity.CENTER);
        updatePinDots(display, 0);
        LinearLayout.LayoutParams displayLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        displayLp.setMargins(dp(0), dp(8), dp(0), dp(12));
        box.addView(display, displayLp);
        
        final Button action = pinPadButton(actionText);
        action.setEnabled(false);
        action.setAlpha(0.5f);
        action.setOnClickListener(v -> {
            if (year.length() != 4) return;
            int value = Integer.parseInt(year.toString());
            if (value < 1900 || value > 2099) {
                toast("年份需在 1900–2099 之间");
                year.setLength(0);
                updatePinDots(display, 0);
                action.setEnabled(false);
                action.setAlpha(0.5f);
                return;
            }
            if (holder[0] != null) holder[0].dismiss();
            callback.onYearEntered(value);
        });
        
        for (int row = 0; row < 3; row++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER);
            for (int col = 0; col < 3; col++) {
                final int digit = row * 3 + col + 1;
                Button b = pinPadButton(String.valueOf(digit));
                b.setOnClickListener(v -> appendPinDigit(year, digit, display, action));
                line.addView(b);
            }
            box.addView(line);
        }
        
        LinearLayout lastRow = new LinearLayout(this);
        lastRow.setOrientation(LinearLayout.HORIZONTAL);
        lastRow.setGravity(Gravity.CENTER);
        
        Button clear = pinPadButton("清除");
        clear.setOnClickListener(v -> {
            year.setLength(0);
            updatePinDots(display, 0);
            action.setEnabled(false);
            action.setAlpha(0.5f);
        });
        lastRow.addView(clear);
        
        Button zero = pinPadButton("0");
        zero.setOnClickListener(v -> appendPinDigit(year, 0, display, action));
        lastRow.addView(zero);
        
        Button cancel = pinPadButton("取消");
        cancel.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        lastRow.addView(cancel);
        box.addView(lastRow);
        
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        actionLp.setMargins(dp(4), dp(12), dp(4), dp(4));
        box.addView(action, actionLp);
        
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .create();
        holder[0] = dialog;
        
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

    private void updateStatus() {
        if (tvMode == null || tvStatus == null || tvRemaining == null
                || tvOverlayHint == null || tvInterval == null
                || tvUnlockCount == null || btnAdminProtect == null || tvAdminHint == null) {
            return;
        }

        boolean child = pref.isChildMode();
        tvMode.setText("当前模式：" + (child ? "孩子模式（答题解锁）" : "家长模式（不弹题）"));
        
        boolean canOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || Settings.canDrawOverlays(this);
        boolean canBattery = isIgnoringBatteryOptimizations();

        tvOverlayHint.setGravity(Gravity.START);
        StringBuilder sb = new StringBuilder();
        
        if (canOverlay) {
            sb.append("✅「悬浮窗」权限：已开启\n开启孩子模式后会正常弹出答题面页，答对设定的题数会自动解锁，而且孩子按HOME也不能绕过锁屏。\n\n");
        } else {
            sb.append("❌「悬浮窗」权限：未开启\n从 Android 10 开始，系统会拦截后台自动弹出答题界面。开启后，到点会用全屏悬浮窗挡住屏幕，点击即可答题；不开启时，按 HOME 可能绕过锁屏。\n\n");
        }

        if (canBattery) {
            sb.append("✅「电池白名单」：已开启\n系统不会为了省电而强行杀掉锁屏服务，确保到点能准时弹题。\n\n");
        } else {
            sb.append("❌「电池白名单」：未开启\n系统为了省电可能会在后台杀掉本应用，导致到点不弹题或计时器失效。请加入白名单。\n\n");
        }

        sb.append("💡「开机自启动」：请手动确认\n若未开启，关机重启后可能无法自动恢复锁屏。请去系统安全中心/自启动管理中允许本应用。");

        tvOverlayHint.setText(sb.toString());
        
        if (canOverlay && canBattery) {
            tvOverlayHint.setTextColor(getResources().getColor(R.color.correct_green));
        } else {
            tvOverlayHint.setTextColor(getResources().getColor(R.color.wrong_red));
        }

        tvInterval.setText("出题间隔（自由观看）：" + formatInterval(pref.getIntervalSeconds()));
        tvUnlockCount.setText("解锁题数：" + pref.getUnlockCount() + " 道连续答对");
        
        if (pref.isLocked()) {
            tvStatus.setText("当前状态：已锁屏");
            tvStatus.setTextColor(getResources().getColor(R.color.wrong_red));
            tvRemaining.setText("请答题解锁");
        } else if (pref.isTimerActive()) {
            long remaining = pref.getRemainingMillis();
            if (remaining <= 0) {
                tvStatus.setText("当前状态：时间到");
                tvStatus.setTextColor(getResources().getColor(R.color.wrong_red));
            } else {
                long totalSec = remaining / 1000;
                tvStatus.setText("当前状态：自由观看中");
                tvStatus.setTextColor(getResources().getColor(R.color.correct_green));
                tvRemaining.setText("距下次答题：" + String.format("%02d:%02d", totalSec / 60, totalSec % 60));
            }
        } else {
            tvStatus.setText("当前状态：待命");
            tvStatus.setTextColor(getResources().getColor(R.color.text_secondary));
            tvRemaining.setText("");
        }

        boolean adminActive = isAdminActive();
        btnAdminProtect.setText(adminActive
                ? "关闭防卸载保护（关闭后才能卸载）"
                : "开启防卸载保护（设备管理器）");
        tvAdminHint.setText(adminActive
                ? "防卸载保护：已开启（卸载前需先在系统设置里停用设备管理器）"
                : "防卸载保护：未开启（孩子可以直接卸载本应用）");
        tvAdminHint.setTextColor(getResources().getColor(
                adminActive ? R.color.correct_green : R.color.wrong_red));
                
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        try {
            if (!adminActive) {
                ownerUninstallBlocked = false;
            } else if (!ownerUninstallBlocked && dpm != null
                    && dpm.isDeviceOwnerApp(getPackageName())) {
                dpm.setUninstallBlocked(adminComponent(), getPackageName(), true);
                ownerUninstallBlocked = true;
            }
        } catch (Exception ignored) {
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void startLockService() {
        Intent serviceIntent = new Intent(this, LockService.class);
        serviceIntent.putExtra("action", "start_timer");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
    }

    private static String formatInterval(int seconds) {
        if (seconds < 60) return seconds + " 秒";
        return (seconds / 60) + " 分钟";
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
