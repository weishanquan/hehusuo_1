package com.steamaple.greenbirdkidslock;

import android.Manifest;
import android.app.NotificationManager;
import android.app.admin.DevicePolicyManager;
import android.app.usage.UsageStatsManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "MainActivity";
    public static final String SP_NAME = "hehusuo_sp";
    public static final String KEY_LAST_HEARTBEAT = "last_heartbeat_time";

    private PrefManager pref;
    private QuestionBank bank;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final int REQUEST_MEDIA_PERM = 1002;
    private Bitmap pendingQrBitmap;
    private boolean launchedGate = false;
    private AlertDialog vipDialog;

    // 基础状态控件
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

    // 版本更新
    private View layoutVersionUpdate;
    private TextView tvUpdateDot;

    // 图标隐藏卡片控件
    private Button btn_toggle_icon_hide;
    private ImageView ivRecoverQr;

    // 后台保活卡片控件
    private TextView tvAutoBootStatus;
    private TextView tvBatteryWhiteListStatus;
    private TextView tvGuardHeartbeatStatus;
    private Button btnOneKeyKeepAlive;
    private Button btnAddBatteryWhite;
    private Button btnOpenAutoStart;
    private Button btnLockRecentTask;

    // 使用权限卡片
    private LinearLayout permissionList;
    private TextView tvPermissionSummary;
    private Button btnEnableAllPermissions;
    private final List<PermissionItem> pendingPermissionItems = new ArrayList<>();
    private boolean permissionQueueRunning = false;
    private boolean waitingPermissionReturn = false;
    private boolean permissionDialogShowing = false;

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

    // 错题本分页
    private int wrongPage = 0;
    private static final int WRONG_PAGE_SIZE = 20;
    private JSONArray currentWrongArr = new JSONArray();

    // 深链预填
    private static final String QL_PREF = "kids_lock_prefs";
    private static final String QL_KEY_PENDING_REF = "QL_pending_ref";
    private static final Pattern QL_REF_PATTERN = Pattern.compile("^[A-Z0-9]{6}$");

    private final Runnable updateRunnable = new Runnable() {
        @Override
        public void run() {
            updateStatus();
            handler.postDelayed(this, 1000);
        }
    };

    // ==================== 生命周期 ====================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        try {
            super.onCreate(savedInstanceState);
            onCreateSafe(savedInstanceState);
            // 对齐题了个题：打开App即启动常驻前台服务
            startLockService();
        } catch (Throwable t) {
            writeStartupCrash(t);
            showStartupCrash(t);
        }
    }

    private void onCreateSafe(Bundle savedInstanceState) {
        pref = new PrefManager(this);
        syncTrialFromServerIfNeeded();
        qlCaptureRefFromIntent(getIntent());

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
        refreshKeepAliveStatus();
        promptPermissionsIfNeeded();
        launchedGate = true;
    }

    private void writeStartupCrash(Throwable t) {
        java.io.FileWriter writer = null;
        try {
            java.io.File file = new java.io.File(getFilesDir(), "startup_crash.txt");
            writer = new java.io.FileWriter(file, true);
            writer.write("==== " + new java.util.Date() + " ====\n");
            writer.write(android.util.Log.getStackTraceString(t));
            writer.write("\n");
        } catch (Exception ignored) {
        } finally {
            if (writer != null) {
                try { writer.close(); } catch (Exception ignored) {}
            }
        }
    }

    private void showStartupCrash(Throwable t) {
        try {
            android.widget.ScrollView scrollView = new android.widget.ScrollView(this);
            android.widget.TextView textView = new android.widget.TextView(this);
            textView.setText(android.util.Log.getStackTraceString(t));
            textView.setTextSize(11);
            textView.setPadding(24, 24, 24, 24);
            scrollView.addView(textView);
            setContentView(scrollView);
        } catch (Exception ignored) {
            Toast.makeText(this, "启动异常：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        qlCaptureRefFromIntent(intent);
    }

    @Override
    protected void onResume() {
    try {
        super.onResume();
        resumeSafe();
        checkNoticeOnResume();
        checkUpdateSilentlyForDot();
    } catch (Throwable t) {
        writeStartupCrash(t);
        showStartupCrash(t);
    }
}

    private void checkUpdateSilentlyForDot() {
    fetchLatestVersion((hasNew, serverCode, serverName, downloadUrl, note) ->
            showUpdateDot(hasNew));
}

    private void resumeSafe() {
        if (launchedGate) {
            syncTrialFromServerIfNeeded();
            handler.removeCallbacks(updateRunnable);
            handler.post(updateRunnable);
            refreshMainUI();
            refreshIconHideStatus();
        }
        if (batterySettingsAttempted) {
            batterySettingsAttempted = false;
            if (!isIgnoringBatteryOptimizations()) {
                toast("如系统页面没有反应，请重新点“②”并选择“打开应用详情”手动允许后台运行");
            }
        }
        refreshPermissionCard();
        continuePermissionQueueIfNeeded();
        refreshKeepAliveStatus();
        ensureParentEntryService();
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

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_MEDIA_PERM) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (pendingQrBitmap != null) {
                    saveBitmapToAlbum(pendingQrBitmap);
                    pendingQrBitmap = null;
                }
            } else {
                Toast.makeText(this, "权限被拒绝，无法保存图片", Toast.LENGTH_SHORT).show();
                pendingQrBitmap = null;
            }
        }
    }

    // ==================== 界面初始化 ====================

    private void refreshMainUI() {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                if (isFinishing() || isDestroyed()) return;
                View layoutHome = findViewById(R.id.layoutHomeContainer);
                if (layoutHome != null) {
                    layoutHome.requestLayout();
                    layoutHome.invalidate();
                }
                updateStatus();
                refreshPermissionCard();
                refreshKeepAliveStatus();
            } catch (Throwable t) {
                Log.e(TAG, "延迟刷新主界面失败", t);
            }
        }, 10);
    }
    //公告弹窗
private void checkNoticeOnResume() {
    new Thread(() -> {
        HttpURLConnection conn = null;
        try {
            String url = "https://hehusuo.com/download/notice.json";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            if (conn.getResponseCode() != 200) return;

            InputStream is = conn.getInputStream();
            BufferedReader reader = new BufferedReader(new InputStreamReader(is));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
            reader.close();

            JSONObject json = new JSONObject(sb.toString());
            if (!json.optBoolean("enabled", false)) return;

            String id = json.optString("id", "");
            String title = json.optString("title", "提示");
            String message = json.optString("message", "");
            String button = json.optString("button", "我知道了");
            String link = json.optString("link", "");
            String linkText = json.optString("linkText", "查看详情");

            if (message.isEmpty()) return;

            String lastId = getSharedPreferences("kids_lock_ui", MODE_PRIVATE)
                    .getString("last_notice_id", "");
            if (!id.isEmpty() && id.equals(lastId)) return;

            runOnUiThread(() -> showNoticeDialog(title, message, button, link, linkText, id));
        } catch (Exception e) {
            Log.w(TAG, "获取公告失败（忽略）", e);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }).start();
}

private void showNoticeDialog(String titleText, String messageText, String buttonText,
                              String link, String linkText, String id) {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(dp(24), dp(24), dp(24), dp(20));

    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
    bg.setColor(Color.parseColor("#FCF9F2"));
    bg.setCornerRadius(dp(24));
    box.setBackground(bg);

    TextView title = new TextView(this);
    title.setText(titleText);
    title.setTextColor(Color.parseColor("#1E5A46"));
    title.setTextSize(20);
    title.setTypeface(null, android.graphics.Typeface.BOLD);
    box.addView(title);

    TextView msg = new TextView(this);
    msg.setText(messageText);
    msg.setTextColor(Color.parseColor("#333333"));
    msg.setTextSize(15);
    msg.setLineSpacing(dp(4), 1f);
    LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    msgLp.topMargin = dp(12);
    box.addView(msg, msgLp);

    LinearLayout btnRow = new LinearLayout(this);
    btnRow.setOrientation(LinearLayout.HORIZONTAL);
    btnRow.setGravity(Gravity.END);
    LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    rowLp.topMargin = dp(20);
    box.addView(btnRow, rowLp);

    AlertDialog dialog = new AlertDialog.Builder(this)
            .setView(box)
            .create();

    if (!link.isEmpty()) {
        Button btnLink = new Button(this);
        btnLink.setText(linkText.isEmpty() ? "查看详情" : linkText);
        btnLink.setTextSize(16);
        btnLink.setAllCaps(false);
        btnLink.setTextColor(Color.WHITE);
        try {
            android.graphics.drawable.GradientDrawable b = new android.graphics.drawable.GradientDrawable();
            b.setColor(Color.parseColor("#D97706"));
            b.setCornerRadius(dp(12));
            btnLink.setBackground(b);
        } catch (Exception ignored) {}
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(46));
        lp.rightMargin = dp(10);
        btnLink.setLayoutParams(lp);
        btnLink.setOnClickListener(v -> {
            dialog.dismiss();
            if (link.contains("/download/latest.php")) {
                openDownloadInBrowser(Uri.parse(link));
            } else {
                try {
                    Intent intent = new Intent(MainActivity.this, WebActivity.class);
                    intent.putExtra(WebActivity.EXTRA_URL, link);
                    startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "打开链接失败", Toast.LENGTH_SHORT).show();
                }
            }
        });
        btnRow.addView(btnLink);
    }

    Button btnOk = new Button(this);
    btnOk.setText(buttonText.isEmpty() ? "我知道了" : buttonText);
    btnOk.setTextSize(16);
    btnOk.setAllCaps(false);
    btnOk.setTextColor(Color.WHITE);
    try {
        android.graphics.drawable.GradientDrawable b2 = new android.graphics.drawable.GradientDrawable();
        b2.setColor(Color.parseColor("#D97706"));
        b2.setCornerRadius(dp(12));
        btnOk.setBackground(b2);
    } catch (Exception ignored) {}
    btnOk.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(46)));
    btnOk.setOnClickListener(v -> dialog.dismiss());
    btnRow.addView(btnOk);

    if (dialog.getWindow() != null) {
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
    }
    dialog.show();

    getSharedPreferences("kids_lock_ui", MODE_PRIVATE)
            .edit().putString("last_notice_id", id).apply();
}
    
    private void initViews() {
        // 版本更新
        layoutVersionUpdate = findViewById(R.id.layoutVersionUpdate);
        tvUpdateDot = findViewById(R.id.tvUpdateDot);

        // 图标隐藏卡片
        btn_toggle_icon_hide = findViewById(R.id.btn_toggle_icon_hide);
        ivRecoverQr = findViewById(R.id.iv_recover_qr);
        // 页面加载直接显示二维码，无需点击弹窗
        showRecoverQrDirectly();

        tvStatus = findViewById(R.id.tvStatus);
        tvRemaining = findViewById(R.id.tvRemaining);
        tvMode = findViewById(R.id.tvMode);
        tvOverlayHint = findViewById(R.id.tvOverlayHint);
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

        permissionList = findViewById(R.id.permissionList);
        tvPermissionSummary = findViewById(R.id.tvPermissionSummary);
        btnEnableAllPermissions = findViewById(R.id.btnEnableAllPermissions);

        tvAutoBootStatus = findViewById(R.id.tvAutoBootStatus);
        tvBatteryWhiteListStatus = findViewById(R.id.tvBatteryWhiteListStatus);
        tvGuardHeartbeatStatus = findViewById(R.id.tvGuardHeartbeatStatus);
        btnOneKeyKeepAlive = findViewById(R.id.btnOneKeyKeepAlive);
        btnAddBatteryWhite = findViewById(R.id.btnAddBatteryWhite);
        btnOpenAutoStart = findViewById(R.id.btnOpenAutoStart);
        btnLockRecentTask = findViewById(R.id.btnLockRecentTask);

        updateVipCard();

        btnBuyVip.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, WebActivity.class);
            intent.putExtra(WebActivity.EXTRA_URL, "https://hehusuo.com/hehusuo/goumai.html");
            startActivity(intent);
        });
        btnInputVip.setOnClickListener(v -> showVipInputDialog());
    }

private void setupListeners() {
    // 版本更新
    layoutVersionUpdate.setOnClickListener(v -> checkUpdate());

    findViewById(R.id.btnSetPin).setOnClickListener(v -> showPinDialog());
    findViewById(R.id.btnSetSecurity).setOnClickListener(v -> showSecurityQuestionsDialog());

    btnEnableChild.setOnClickListener(v -> enterChildModeAndLock());
    btnEnableParent.setOnClickListener(v -> enterParentMode());
    btnAdminProtect.setOnClickListener(v -> toggleAdminProtection());

    btnEnableAllPermissions.setOnClickListener(v -> startPermissionQueue());

    // 一键保活：确保服务运行 + 引导电池白名单
    btnOneKeyKeepAlive.setOnClickListener(v -> {
        startLockService();
        openBatteryOptSetting();
    });
    btnAddBatteryWhite.setOnClickListener(v -> openBatteryOptSetting());
    btnOpenAutoStart.setOnClickListener(v -> openAutoStartSettings());
    btnLockRecentTask.setOnClickListener(v -> showLockTaskTip());

    // 图标隐藏
    btn_toggle_icon_hide.setOnClickListener(v -> toggleDesktopIcon());

    // 出题间隔
    RadioButton rbInt10 = findViewById(R.id.rbInt10);
    RadioButton rbInt15 = findViewById(R.id.rbInt15);
    RadioButton rbInt30 = findViewById(R.id.rbInt30);
    RadioButton rbInt45 = findViewById(R.id.rbInt45);
    RadioButton rbInt60 = findViewById(R.id.rbInt60);
    RadioButton rbInt90 = findViewById(R.id.rbInt90);
    RadioButton rbInt120 = findViewById(R.id.rbInt120);
    RadioButton rbInt10s = findViewById(R.id.rbInt10s);
    RadioButton[] intervalRbs = {rbInt10, rbInt15, rbInt30, rbInt45, rbInt60, rbInt90, rbInt120, rbInt10s};

    int currentSec = pref.getIntervalSeconds();
    for (RadioButton rb : intervalRbs) { rb.setChecked(false); }
    if (currentSec == PrefManager.TEST_INTERVAL_SECONDS) rbInt10s.setChecked(true);
    else if (currentSec == 10 * 60) rbInt10.setChecked(true);
    else if (currentSec == 15 * 60) rbInt15.setChecked(true);
    else if (currentSec == 30 * 60) rbInt30.setChecked(true);
    else if (currentSec == 45 * 60) rbInt45.setChecked(true);
    else if (currentSec == 60 * 60) rbInt60.setChecked(true);
    else if (currentSec == 90 * 60) rbInt90.setChecked(true);
    else if (currentSec == 120 * 60) rbInt120.setChecked(true);

    for (RadioButton rb : intervalRbs) {
        rb.setOnClickListener(v -> {
            for (RadioButton other : intervalRbs) { other.setChecked(false); }
            rb.setChecked(true);
            int seconds = -1;
            if (rb.getId() == R.id.rbInt10) seconds = 10 * 60;
            else if (rb.getId() == R.id.rbInt15) seconds = 15 * 60;
            else if (rb.getId() == R.id.rbInt30) seconds = 30 * 60;
            else if (rb.getId() == R.id.rbInt45) seconds = 45 * 60;
            else if (rb.getId() == R.id.rbInt60) seconds = 60 * 60;
            else if (rb.getId() == R.id.rbInt90) seconds = 90 * 60;
            else if (rb.getId() == R.id.rbInt120) seconds = 120 * 60;
            else if (rb.getId() == R.id.rbInt10s) seconds = PrefManager.TEST_INTERVAL_SECONDS;
            if (seconds != -1) {
                pref.setIntervalSeconds(seconds);
                updateStatus();
                toast("出题间隔设为 " + formatInterval(seconds) + (seconds < 60 ? "（测试用）" : ""));
            }
        });
    }

    // 自定义出题间隔
    EditText etCustomInterval = findViewById(R.id.etCustomInterval);
    Button btnApplyCustomInterval = findViewById(R.id.btnApplyCustomInterval);
    if (btnApplyCustomInterval != null && etCustomInterval != null) {
        btnApplyCustomInterval.setOnClickListener(v -> {
            String input = etCustomInterval.getText().toString().trim();
            if (!input.isEmpty()) {
                try {
                    int mins = Integer.parseInt(input);
                    if (mins > 0 && mins <= 1440) {
                        pref.setIntervalSeconds(mins * 60);
                        updateStatus();
                        toast("已设置为 " + mins + " 分钟");
                        for (RadioButton rb : intervalRbs) { rb.setChecked(false); }
                    } else {
                        toast("请输入1~1440之间的分钟数");
                    }
                } catch (Exception e) {
                    toast("输入格式错误");
                }
            }
        });
    }

    // 解锁题数
    RadioButton rbUnlock1 = findViewById(R.id.rbUnlock1);
    RadioButton rbUnlock3 = findViewById(R.id.rbUnlock3);
    RadioButton rbUnlock5 = findViewById(R.id.rbUnlock5);
    RadioButton rbUnlock10 = findViewById(R.id.rbUnlock10);
    RadioButton[] unlockRbs = {rbUnlock1, rbUnlock3, rbUnlock5, rbUnlock10};
    int currentCount = pref.getUnlockCount();
    for (RadioButton rb : unlockRbs) { rb.setChecked(false); }
    if (currentCount == 1) rbUnlock1.setChecked(true);
    else if (currentCount == 3) rbUnlock3.setChecked(true);
    else if (currentCount == 5) rbUnlock5.setChecked(true);
    else if (currentCount == 10) rbUnlock10.setChecked(true);

    for (RadioButton rb : unlockRbs) {
        rb.setOnClickListener(v -> {
            for (RadioButton other : unlockRbs) { other.setChecked(false); }
            rb.setChecked(true);
            int count = 3;
            if (rb.getId() == R.id.rbUnlock1) count = 1;
            else if (rb.getId() == R.id.rbUnlock3) count = 3;
            else if (rb.getId() == R.id.rbUnlock5) count = 5;
            else if (rb.getId() == R.id.rbUnlock10) count = 10;
            pref.setUnlockCount(count);
            updateStatus();
            toast("解锁题数设为 " + count + " 道题");
        });
    }

    View btnSync = findViewById(R.id.btnSyncBank);
    if (btnSync != null) btnSync.setOnClickListener(v -> syncBankFromCloud());
}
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

    // ==================== 核心业务方法 ====================

    /**
     * 对齐题了个题：家长模式下保持服务常驻，不停止前台通知
     */
    private void enterParentMode() {
        pref.setMode(PrefManager.MODE_PARENT);
        pref.setLocked(false);
        pref.stopTimer();
        // 已移除 stopService：服务全程常驻，通知持续显示
        toast("已切换到家长模式，锁屏已解除，不再弹题");
        updateStatus();
        refreshKeepAliveStatus();
    }

    private void enterChildModeAndLock() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            final AlertDialog[] holder = new AlertDialog[1];
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.setPadding(dp(24), dp(24), dp(24), dp(24));
            try {
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(Color.parseColor("#FCF9F2"));
                bg.setCornerRadius(dp(24));
                box.setBackground(bg);
            } catch (Exception ignored) {}

            TextView title = new TextView(this);
            title.setText("建议开启「悬浮窗」权限");
            title.setTextColor(Color.parseColor("#1E5A46"));
            title.setTextSize(20);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            title.setGravity(Gravity.CENTER);
            box.addView(title);

            TextView desc = new TextView(this);
            desc.setText("从 Android 10 开始，系统会拦截后台自动弹出答题界面。\n\n"
                    + "开启「悬浮窗/显示在其他应用上层」后，到点会用全屏悬浮窗挡住屏幕，点击即可答题；"
                    + "不开启时，按 HOME 也可能绕过锁屏。");
            desc.setTextColor(Color.parseColor("#555555"));
            desc.setTextSize(15);
            desc.setLineSpacing(dp(4), 1f);
            desc.setGravity(Gravity.START);
            LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            descLp.setMargins(dp(0), dp(12), dp(0), dp(20));
            box.addView(desc, descLp);

            Button btnOpen = new Button(this);
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
            btnLp.setMargins(dp(0), dp(0), dp(0), dp(12));
            btnOpen.setLayoutParams(btnLp);
            btnOpen.setText("去开启");
            btnOpen.setTextSize(16);
            btnOpen.setTextColor(Color.WHITE);
            btnOpen.setAllCaps(false);
            try {
                android.graphics.drawable.GradientDrawable b = new android.graphics.drawable.GradientDrawable();
                b.setColor(Color.parseColor("#D97706"));
                b.setCornerRadius(dp(12));
                btnOpen.setBackground(b);
            } catch (Exception ignored) {}
            btnOpen.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                openOverlaySettings();
            });
            box.addView(btnOpen);

            Button btnSkip = new Button(this);
            LinearLayout.LayoutParams btn2Lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
            btn2Lp.setMargins(dp(0), dp(0), dp(0), dp(12));
            btnSkip.setLayoutParams(btn2Lp);
            btnSkip.setText("仍要锁屏");
            btnSkip.setTextSize(16);
            btnSkip.setTextColor(Color.parseColor("#1E5A46"));
            btnSkip.setAllCaps(false);
            try {
                android.graphics.drawable.GradientDrawable b2 = new android.graphics.drawable.GradientDrawable();
                b2.setColor(Color.parseColor("#F5F5F5"));
                b2.setCornerRadius(dp(12));
                b2.setStroke(dp(1), Color.parseColor("#E0E0E0"));
                btnSkip.setBackground(b2);
            } catch (Exception ignored) {}
            btnSkip.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                doEnterChildModeAndLock();
            });
            box.addView(btnSkip);

            Button btnCancel = new Button(this);
            LinearLayout.LayoutParams btn3Lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
            btnCancel.setLayoutParams(btn3Lp);
            btnCancel.setText("取消");
            btnCancel.setTextSize(16);
            btnCancel.setTextColor(Color.parseColor("#666666"));
            btnCancel.setAllCaps(false);
            try {
                android.graphics.drawable.GradientDrawable b3 = new android.graphics.drawable.GradientDrawable();
                b3.setColor(Color.parseColor("#F5F5F5"));
                b3.setCornerRadius(dp(12));
                b3.setStroke(dp(1), Color.parseColor("#E0E0E0"));
                btnCancel.setBackground(b3);
            } catch (Exception ignored) {}
            btnCancel.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
            });
            box.addView(btnCancel);

            AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
            holder[0] = dialog;
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }
            dialog.setOnDismissListener(d -> refreshMainUI());
            dialog.show();
            return;
        }
        doEnterChildModeAndLock();
    }

    private void doEnterChildModeAndLock() {
    pref.setMode(PrefManager.MODE_CHILD);
    pref.setLocked(true);
    pref.stopTimer();
    startLockService();
    updateStatus();
    refreshKeepAliveStatus();
    toast("已开启孩子模式，立即进入答题锁屏");

    Intent lockIntent = new Intent(this, LockScreenActivity.class);
    lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    startActivity(lockIntent);
}

    /**
     * 统一启动常驻前台服务（对齐题了个题启动器逻辑）
     */
    private void startLockService() {
        Intent serviceIntent = new Intent(this, LockService.class);
        serviceIntent.putExtra("action", "start_timer");
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
        } catch (Exception e) {
            Log.e(TAG, "启动锁屏服务失败", e);
        }
    }

    // ==================== 保活与状态检测 ====================

    /**
     * 刷新保活状态卡片（移除Job依赖，改为检测服务真实运行状态）
     */
    private void refreshKeepAliveStatus() {
        if (tvBatteryWhiteListStatus == null || tvAutoBootStatus == null || tvGuardHeartbeatStatus == null) {
            return;
        }

        SharedPreferences sp = getSharedPreferences(SP_NAME, MODE_PRIVATE);
        long lastBeat = sp.getLong(KEY_LAST_HEARTBEAT, 0L);
        long now = System.currentTimeMillis();
        long diffMin = (now - lastBeat) / 1000 / 60;
        boolean serviceRunning = LockService.isServiceRunning(this);
        boolean isIgnoreBattery = isIgnoringBatteryOptimizations();

        // 电池白名单
        if (isIgnoreBattery) {
            tvBatteryWhiteListStatus.setText("电池优化白名单：已加入");
            tvBatteryWhiteListStatus.setTextColor(getResources().getColor(R.color.correct_green));
        } else {
            tvBatteryWhiteListStatus.setText("电池优化白名单：未加入");
            tvBatteryWhiteListStatus.setTextColor(getResources().getColor(R.color.wrong_red));
        }

        // 守护服务运行状态
        if (serviceRunning) {
            tvAutoBootStatus.setText("守护服务：运行中");
            tvAutoBootStatus.setTextColor(getResources().getColor(R.color.correct_green));
        } else {
            tvAutoBootStatus.setText("守护服务：未运行");
            tvAutoBootStatus.setTextColor(getResources().getColor(R.color.wrong_red));
        }

        // 心跳状态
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
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        }
        return true;
    }

    private boolean isAccessibilityEnabled() {
        int enabled = 0;
        try {
            enabled = Settings.Secure.getInt(
                    getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED);
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (enabled != 1) return false;

        String enabledServices = Settings.Secure.getString(
                getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabledServices == null) return false;

        String myService = getPackageName() + "/" + KidsLockAccessibilityService.class.getCanonicalName();
        return enabledServices.toLowerCase().contains(myService.toLowerCase());
    }

    // ==================== 版本更新相关方法（修复缺失） ====================

    /**
     * 控制版本更新红点显示隐藏
     */
    private void showUpdateDot(boolean show) {
        if (tvUpdateDot != null) {
            tvUpdateDot.setVisibility(show ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * 检查版本更新
     */
private void fetchLatestVersion(UpdateCallback callback) {
    new Thread(() -> {
        HttpURLConnection conn = null;
        try {
            String url = "https://hehusuo.com/download/version.json";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);

            if (conn.getResponseCode() != 200) {
                runOnUiThread(() -> callback.onResult(false, 0, "", "", ""));
                return;
            }

            InputStream is = conn.getInputStream();
            BufferedReader reader = new BufferedReader(new InputStreamReader(is));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
            reader.close();

            JSONObject json = new JSONObject(sb.toString());
            int serverCode = json.optInt("versionCode", 0);
            String serverName = json.optString("versionName", "");
            String downloadUrl = json.optString("downloadUrl", "https://hehusuo.com/download/latest.php");
            String note = json.optString("note", "");

            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            int localCode = pInfo.versionCode;

            boolean hasNew = serverCode > localCode;
            runOnUiThread(() -> callback.onResult(hasNew, serverCode, serverName, downloadUrl, note));

        } catch (Exception e) {
            Log.w(TAG, "检查更新失败", e);
            runOnUiThread(() -> callback.onResult(false, 0, "", "", ""));
        } finally {
            if (conn != null) conn.disconnect();
        }
    }).start();
}

private void checkUpdate() {
    fetchLatestVersion((hasNew, serverCode, serverName, downloadUrl, note) -> {
        if (!hasNew) {
            showUpdateDot(false);
            Toast.makeText(MainActivity.this, "当前已是最新版本", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(24), dp(24), dp(20));

        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.parseColor("#FCF9F2"));
        bg.setCornerRadius(dp(24));
        box.setBackground(bg);

        TextView title = new TextView(this);
        title.setText("发现新版本");
        title.setTextColor(Color.parseColor("#1E5A46"));
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(title);

        TextView msg = new TextView(this);
        StringBuilder sb = new StringBuilder();
        if (!serverName.isEmpty()) sb.append("最新版本：").append(serverName).append("\n");
        if (!note.isEmpty()) sb.append(note).append("\n");
        sb.append("是否立即前往下载？");
        msg.setText(sb.toString());
        msg.setTextColor(Color.parseColor("#333333"));
        msg.setTextSize(15);
        msg.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        msgLp.topMargin = dp(12);
        box.addView(msg, msgLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(20);
        box.addView(btnRow, rowLp);

        Button btnLater = new Button(this);
        btnLater.setText("稍后再说");
        btnLater.setTextSize(16);
        btnLater.setAllCaps(false);
        btnLater.setTextColor(Color.parseColor("#666666"));
        try {
            android.graphics.drawable.GradientDrawable b1 = new android.graphics.drawable.GradientDrawable();
            b1.setColor(Color.parseColor("#F5F5F5"));
            b1.setCornerRadius(dp(12));
            b1.setStroke(dp(1), Color.parseColor("#E0E0E0"));
            btnLater.setBackground(b1);
        } catch (Exception ignored) {}
        LinearLayout.LayoutParams laterLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(46));
        laterLp.rightMargin = dp(10);
        btnLater.setLayoutParams(laterLp);
        btnRow.addView(btnLater);

        Button btnNow = new Button(this);
        btnNow.setText("立即更新");
        btnNow.setTextSize(16);
        btnNow.setAllCaps(false);
        btnNow.setTextColor(Color.WHITE);
        try {
            android.graphics.drawable.GradientDrawable b2 = new android.graphics.drawable.GradientDrawable();
            b2.setColor(Color.parseColor("#D97706"));
            b2.setCornerRadius(dp(12));
            btnNow.setBackground(b2);
        } catch (Exception ignored) {}
        btnNow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(46)));
        btnRow.addView(btnNow);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .create();

        btnLater.setOnClickListener(v -> dialog.dismiss());
        btnNow.setOnClickListener(v -> {
            dialog.dismiss();
            openDownloadInBrowser(Uri.parse(downloadUrl));
        });

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.show();
    });
}

    private interface UpdateCallback {
    void onResult(boolean hasNew, int serverCode, String serverName, String downloadUrl, String note);
}

    // ==================== VIP 相关 ====================

    private void updateVipCard() {
        if (tvVipTitle == null || tvVipSubtitle == null || btnBuyVip == null) return;
        if (pref.isVipValid()) {
            long remainDays = (pref.getVipExpireTime() - System.currentTimeMillis()) / (1000 * 60 * 60 * 24);
            tvVipTitle.setText("VIP 会员生效中");
            tvVipTitle.setTextColor(Color.parseColor("#E53935"));
            tvVipSubtitle.setText("剩余有效期：" + Math.max(1, remainDays) + " 天。感谢您的支持！");
            btnBuyVip.setText("续费");
        } else if (!pref.isTrialExpired()) {
            long remainDays = getRemainingTrialDays();
            tvVipTitle.setText("试用期剩余 " + remainDays + " 天");
            tvVipTitle.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
            tvVipSubtitle.setText("试用结束后，需要输入 VIP 激活码才能继续锁屏手机。");
            btnBuyVip.setText("获取激活码");
        } else {
            tvVipTitle.setText("试用已结束");
            tvVipTitle.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
            tvVipSubtitle.setText("锁定功能已受限。请获取 VIP 激活码以继续使用。");
            btnBuyVip.setText("获取激活码");
        }
    }

    private long getRemainingTrialDays() {
        long now = System.currentTimeMillis();
        long trialEnd = pref.getServerTrialEnd();
        if (trialEnd > 0) {
            long diffMs = Math.max(0, trialEnd - now);
            return Math.max(1, (diffMs + 24L * 60 * 60 * 1000 - 1) / (24L * 60 * 60 * 1000));
        }
        long diff = (now - pref.getFirstLaunchTime()) / (1000 * 60 * 60 * 24);
        return Math.max(1, 7 - diff);
    }

private void syncTrialFromServerIfNeeded() {
    if (!pref.needSyncTrial()) return;

    final String stableId = pref.getStableDeviceId();
    if (stableId == null || stableId.isEmpty()) {
        Log.w(TAG, "stable_device_id 暂不可用，跳过本次 device/check");
        return;
    }

    new Thread(() -> {
        HttpURLConnection conn = null;
        try {
            String url = "https://hehusuo.com/wp-json/quizlock/v1/device/check";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            JSONObject postData = new JSONObject();
            postData.put("stable_device_id", stableId);
            postData.put("device_id", pref.getDeviceId());
            postData.put("invite_code", pref.getInviteCode());
            try (OutputStream os = conn.getOutputStream()) {
                os.write(postData.toString().getBytes("UTF-8"));
            }
            int code = conn.getResponseCode();
            if (code == 200) {
                InputStream is = conn.getInputStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                reader.close();
                JSONObject json = new JSONObject(sb.toString());
                String serverDeviceId = json.optString("device_id", "");
                String serverInviteCode = json.optString("invite_code", "");
                if (!serverDeviceId.isEmpty()) {
                    pref.saveDeviceIdFromServer(serverDeviceId);
                }
                if (!serverInviteCode.isEmpty()) {
                    pref.saveInviteCodeFromServer(serverInviteCode);
                }
                long trialEnd = json.optLong("trial_end", 0L);
                int trialDays = json.optInt("trial_days", 7);
                long vipExpireMs = json.optLong("vip_expire_at", 0L);
                if (trialEnd <= 0) {
                    long first = pref.getFirstLaunchTime();
                    trialEnd = first + trialDays * 24L * 60 * 60 * 1000;
                }
                pref.saveServerTrial(trialEnd, trialDays);
                if (vipExpireMs > 0) {
                    pref.setVipExpireTimeMillis(vipExpireMs);
                }
                runOnUiThread(() -> {
                    updateVipCard();
                    updateStatus();
                });
            } else {
                Log.w(TAG, "同步试用期 HTTP " + code + "，沿用本地缓存");
            }
        } catch (Exception e) {
            Log.w(TAG, "同步试用期失败，沿用本地缓存", e);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }).start();
}

    private void showVipInputDialog() {
        if (vipDialog != null && vipDialog.isShowing()) return;
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));
        try {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(Color.parseColor("#FCF9F2"));
            bg.setCornerRadius(dp(24));
            box.setBackground(bg);
        } catch (Exception ignored) {}
        TextView title = new TextView(this);
        title.setText("激活 VIP");
        title.setTextColor(Color.parseColor("#1E5A46"));
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        final EditText input = new EditText(this);
        input.setHint("请输入激活码\n例如：VIP1-XXXX-XXXX");
        input.setHintTextColor(Color.parseColor("#999999"));
        input.setTextColor(Color.parseColor("#333333"));
        input.setTextSize(15);
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inputLp.setMargins(dp(0), dp(16), dp(0), dp(20));
        input.setLayoutParams(inputLp);
        try {
            android.graphics.drawable.GradientDrawable inputBg = new android.graphics.drawable.GradientDrawable();
            inputBg.setColor(Color.parseColor("#F5F5F5"));
            inputBg.setCornerRadius(dp(12));
            inputBg.setStroke(dp(1), Color.parseColor("#E0E0E0"));
            input.setBackground(inputBg);
        } catch (Exception ignored) {}
        box.addView(input);
        Button btnActivate = new Button(this);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        btnLp.setMargins(dp(0), dp(0), dp(0), dp(12));
        btnActivate.setLayoutParams(btnLp);
        btnActivate.setText("激活");
        btnActivate.setTextSize(16);
        btnActivate.setTextColor(Color.WHITE);
        btnActivate.setAllCaps(false);
        try {
            android.graphics.drawable.GradientDrawable b = new android.graphics.drawable.GradientDrawable();
            b.setColor(Color.parseColor("#D97706"));
            b.setCornerRadius(dp(12));
            btnActivate.setBackground(b);
        } catch (Exception ignored) {}
        btnActivate.setOnClickListener(v -> {
            String code = input.getText().toString().trim();
            if (code.isEmpty()) {
                toast("激活码不能为空");
                return;
            }
            if (holder[0] != null) holder[0].dismiss();
            verifyVipCode(code);
        });
        box.addView(btnActivate);
        Button btnCancel = new Button(this);
        LinearLayout.LayoutParams btn2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        btnCancel.setLayoutParams(btn2Lp);
        btnCancel.setText("取消");
        btnCancel.setTextSize(16);
        btnCancel.setTextColor(Color.parseColor("#666666"));
        btnCancel.setAllCaps(false);
        try {
            android.graphics.drawable.GradientDrawable b2 = new android.graphics.drawable.GradientDrawable();
            b2.setColor(Color.parseColor("#F5F5F5"));
            b2.setCornerRadius(dp(12));
            b2.setStroke(dp(1), Color.parseColor("#E0E0E0"));
            btnCancel.setBackground(b2);
        } catch (Exception ignored) {}
        btnCancel.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        box.addView(btnCancel);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;
        vipDialog = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

private void verifyVipCode(String code) {
    final String stableId = pref.getStableDeviceId();
    if (stableId == null || stableId.isEmpty()) {
        toast("设备标识暂未准备好，请稍后再试");
        return;
    }

    new Thread(() -> {
        try {
            String url = "https://hehusuo.com/wp-json/quizlock/v1/vip/verify";
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            String postData = "code=" + URLEncoder.encode(code, "UTF-8")
                    + "&device_id=" + URLEncoder.encode(stableId, "UTF-8");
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
                    try {
                        pref.setVipExpireTime(finalValidDays);
                        toast("激活成功！有效期已增加 " + finalValidDays + " 天");
                        recreate();
                    } catch (Throwable t) {
                        Log.e(TAG, "VIP 激活后刷新失败", t);
                        toast("激活已保存，但页面刷新失败");
                    }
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

    // --- 深链 ref 相关 ---
private void qlCaptureRefFromIntent(Intent intent) {
    if (intent == null || intent.getData() == null) return;

    Uri data = intent.getData();
    String path = data.getPath();
    if (path != null && path.startsWith("/download/latest.php")) {
        openDownloadInBrowser(data);
        return;
    }

    String raw = data.getQueryParameter("ref");
    if (raw == null) return;
    String ref = raw.trim().toUpperCase();
    if (!QL_REF_PATTERN.matcher(ref).matches()) return;

    getSharedPreferences(QL_PREF, MODE_PRIVATE)
            .edit().putString(QL_KEY_PENDING_REF, ref).apply();

    qlReportRefHit(ref);
}
   //从包名判断交给浏览器下载
    private void openDownloadInBrowser(Uri data) {
    try {
        Intent intent = new Intent(Intent.ACTION_VIEW, data);
        intent.addCategory(Intent.CATEGORY_BROWSABLE);

        List<android.content.pm.ResolveInfo> list =
                getPackageManager().queryIntentActivities(intent, 0);

        String targetPkg = null;
        for (android.content.pm.ResolveInfo ri : list) {
            String pkg = ri.activityInfo.packageName;
            if (!getPackageName().equals(pkg)) {
                targetPkg = pkg;
                break;
            }
        }

        if (targetPkg != null) {
            intent.setPackage(targetPkg);
        }

        startActivity(intent);
    } catch (Exception e) {
        Toast.makeText(this,
                "打开下载失败，请复制链接到浏览器下载：\n" + data.toString(),
                Toast.LENGTH_LONG).show();
    }
}

    private String qlGetPendingRef() {
        return getSharedPreferences(QL_PREF, MODE_PRIVATE)
                .getString(QL_KEY_PENDING_REF, null);
    }

    private void qlClearPendingRef() {
        getSharedPreferences(QL_PREF, MODE_PRIVATE)
                .edit().remove(QL_KEY_PENDING_REF).apply();
    }

    private void qlReportRefHit(String ref) {
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                String url = "https://hehusuo.com/wp-json/quizlock/v1/ref/hit";
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                JSONObject body = new JSONObject();
                body.put("ref", ref);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes("UTF-8"));
                }
                conn.getResponseCode();
            } catch (Exception e) {
                Log.w(TAG, "ref hit 上报失败（忽略）", e);
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    // --- 题库筛选与同步 ---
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
        tvPreview.setTextColor(Color.parseColor("#E53935"));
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
                String s = cb.getText().toString().trim();
                if (s.equals("道法")) s = "道德与法治";
                selectedSubjects.add(s);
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
                String url = "https://hehusuo.com/wp-json/quizlock/v1/bank/fetch";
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

    // --- 我的页面与邀请 ---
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
        long remainDays = getRemainingTrialDays();
        tvMineVipStatus.setText("试用期剩余 " + remainDays + " 天");
        tvMineVipStatus.setTextColor(Color.parseColor("#E53935"));
        tvMineVipDesc.setText("试用结束后，需要输入 VIP 激活码才能继续锁定手机。");
    } else {
        tvMineVipStatus.setText("试用已结束");
        tvMineVipStatus.setTextColor(Color.parseColor("#E53935"));
        tvMineVipDesc.setText("降为家长手动出题。邀请 3 位好友可再得 3 个月。");
    }
    final String myCode = pref.getInviteCode();
    tvMineInviteCode.setText(myCode);
    int localCount = pref.getInviteCount();
    tvMineInviteProgress.setText("已邀请 " + localCount + " 人（正在同步最新进度...）");
    String deviceId = pref.getDeviceId();
    tvMineDeviceId.setText((deviceId == null || deviceId.isEmpty()) ? "暂未获取" : deviceId);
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
        sendIntent.putExtra(Intent.EXTRA_TEXT,
                "推荐一个家长管控小工具「呵护锁」，孩子答题解锁才能玩手机，特别好用！填我的邀请码 "
                        + finalInviteCode
                        + " ，咱们俩都能增加 VIP 时长！下载链接：https://hehusuo.com/invite.html?ref="
                        + finalInviteCode);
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
    syncInviteStatus(tvMineInviteProgress);
}

private void syncInviteStatus(TextView tvProgress) {
    final String stableId = pref.getStableDeviceId();
    if (stableId == null || stableId.isEmpty()) {
        Log.w(TAG, "stable_device_id 暂不可用，跳过 invite/status");
        return;
    }

    new Thread(() -> {
        HttpURLConnection conn = null;
        try {
            String url = "https://hehusuo.com/wp-json/quizlock/v1/invite/status";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            JSONObject body = new JSONObject();
            body.put("stable_device_id", stableId);
            body.put("device_id", pref.getDeviceId());
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes("UTF-8"));
            }
            if (conn.getResponseCode() == 200) {
                InputStream is = conn.getInputStream();
                BufferedReader br = new BufferedReader(new InputStreamReader(is));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject json = new JSONObject(sb.toString());
                int count = json.optInt("invite_count", 0);
                int settledBlocks = json.optInt("settled_blocks", 0);
                int remain = json.optInt("remain_to_next", 3);
                int maxBlocks = json.optInt("max_blocks", 4);
                long vipExpireMs = json.optLong("vip_expire_at", 0L);
                if (vipExpireMs > 0) {
                    pref.setVipExpireTimeMillis(vipExpireMs);
                }
                pref.setInviteCount(count);
                String progressText;
                if (settledBlocks >= maxBlocks) {
                    progressText = "已邀请 " + count + " 人，已拿满 " + (maxBlocks * 3) + " 个月（封顶）";
                } else {
                    progressText = "已邀请 " + count + " 人，还差 " + remain + " 人可 +3 个月（已得 " + (settledBlocks * 3) + " 个月）";
                }
                final String finalText = progressText;
                runOnUiThread(() -> {
                    if (tvProgress != null) tvProgress.setText(finalText);
                    updateVipCard();
                    TextView tvMineVipStatus = findViewById(R.id.tvMineVipStatus);
                    if (tvMineVipStatus != null && pref.isVipValid()) {
                        long remainDays = (pref.getVipExpireTime() - System.currentTimeMillis()) / (1000 * 60 * 60 * 24);
                        tvMineVipStatus.setText("VIP 生效中 (剩余 " + Math.max(1, remainDays) + " 天)");
                        tvMineVipStatus.setTextColor(Color.parseColor("#E53935"));
                    }
                });
            }
        } catch (Exception e) {
            Log.w(TAG, "拉取邀请进度失败", e);
            runOnUiThread(() -> {
                if (tvProgress != null) {
                    int c = pref.getInviteCount();
                    tvProgress.setText("已邀请 " + c + " 人（离线缓存，稍后自动同步）");
                }
            });
        } finally {
            if (conn != null) conn.disconnect();
        }
    }).start();
}

    private void showInputInviteDialog() {
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));
        try {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(Color.parseColor("#FCF9F2"));
            bg.setCornerRadius(dp(24));
            box.setBackground(bg);
        } catch (Exception ignored) {}
        TextView title = new TextView(this);
        title.setText("填写邀请码");
        title.setTextColor(Color.parseColor("#1E5A46"));
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        final EditText input = new EditText(this);
        input.setHint("请输入对方给你的 6 位邀请码\n例如：4 7 2 C 0 F 去掉空格");
        input.setHintTextColor(Color.parseColor("#999999"));
        input.setTextColor(Color.parseColor("#333333"));
        input.setTextSize(15);
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inputLp.setMargins(dp(0), dp(16), dp(0), dp(20));
        input.setLayoutParams(inputLp);
        try {
            android.graphics.drawable.GradientDrawable inputBg = new android.graphics.drawable.GradientDrawable();
            inputBg.setColor(Color.parseColor("#F5F5F5"));
            inputBg.setCornerRadius(dp(12));
            inputBg.setStroke(dp(1), Color.parseColor("#E0E0E0"));
            input.setBackground(inputBg);
        } catch (Exception ignored) {}
        box.addView(input);
        String pendingRef = qlGetPendingRef();
        if (pendingRef != null && !pendingRef.isEmpty()) {
            input.setText(pendingRef);
            input.setSelection(pendingRef.length());
        }
        Button btnOk = new Button(this);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        btnLp.setMargins(dp(0), dp(0), dp(0), dp(12));
        btnOk.setLayoutParams(btnLp);
        btnOk.setText("确定");
        btnOk.setTextSize(16);
        btnOk.setTextColor(Color.WHITE);
        btnOk.setAllCaps(false);
        try {
            android.graphics.drawable.GradientDrawable b = new android.graphics.drawable.GradientDrawable();
            b.setColor(Color.parseColor("#D97706"));
            b.setCornerRadius(dp(12));
            btnOk.setBackground(b);
        } catch (Exception ignored) {}
        btnOk.setOnClickListener(v -> {
            String code = input.getText().toString().trim().toUpperCase();
            if (code.length() != 6) {
                toast("邀请码格式错误");
                return;
            }
            if (code.equals(pref.getInviteCode())) {
                toast("不能填写自己的邀请码");
                return;
            }
            if (holder[0] != null) holder[0].dismiss();
            requestBindInviteCode(code);
        });
        box.addView(btnOk);
        Button btnCancel = new Button(this);
        LinearLayout.LayoutParams btn2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        btnCancel.setLayoutParams(btn2Lp);
        btnCancel.setText("取消");
        btnCancel.setTextSize(16);
        btnCancel.setTextColor(Color.parseColor("#666666"));
        btnCancel.setAllCaps(false);
        try {
            android.graphics.drawable.GradientDrawable b2 = new android.graphics.drawable.GradientDrawable();
            b2.setColor(Color.parseColor("#F5F5F5"));
            b2.setCornerRadius(dp(12));
            b2.setStroke(dp(1), Color.parseColor("#E0E0E0"));
            btnCancel.setBackground(b2);
        } catch (Exception ignored) {}
        btnCancel.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        box.addView(btnCancel);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

private void requestBindInviteCode(String code) {
    final String stableId = pref.getStableDeviceId();
    if (stableId == null || stableId.isEmpty()) {
        toast("设备标识暂未准备好，请稍后再试");
        return;
    }

    new Thread(() -> {
        try {
            String url = "https://hehusuo.com/wp-json/quizlock/v1/invite/bind";
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            JSONObject postData = new JSONObject();
            postData.put("invite_code", code);
            postData.put("invitee_device", stableId);
            postData.put("legacy_device", pref.getDeviceId());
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
                    try {
                        pref.setHasUsedInviteCode(true);
                        pref.addVipExpireTime(rewardDays);
                        qlClearPendingRef();
                        toast(msg);
                        setupMinePage();
                    } catch (Throwable t) {
                        Log.e(TAG, "邀请码绑定后刷新失败", t);
                        toast("已绑定，但页面刷新失败");
                    }
                });
            } else {
                runOnUiThread(() -> toast("邀请码无效、已使用或存在互填限制"));
            }
            conn.disconnect();
        } catch (Exception e) {
            runOnUiThread(() -> toast("网络错误，请稍后再试"));
        }
    }).start();
}

    // --- 统计与错题 ---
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
        wrongPage = 0;
        JSONArray arr = pref.getWrongQuestionsArray();
        int total = arr.length();
        int totalWrongCount = 0;
        for (int i = 0; i < total; i++) {
            try {
                totalWrongCount += arr.getJSONObject(i).optInt("count", 1);
            } catch (Exception ignored) {}
        }
        if (total == 0) {
            TextView tv = new TextView(this);
            tv.setText("暂无数据。");
            tv.setTextColor(Color.parseColor("#999999"));
            tv.setPadding(0, 16, 0, 16);
            wrongContainer.addView(tv);
        } else {
            List<JSONObject> list = new ArrayList<>();
            for (int i = 0; i < total; i++) {
                try { list.add(arr.getJSONObject(i)); } catch (Exception ignored) {}
            }
            Collections.sort(list, (a, b) -> b.optInt("count", 0) - a.optInt("count", 0));
            int topN = Math.min(10, list.size());
            for (int i = 0; i < topN; i++) {
                JSONObject o = list.get(i);
                String stem = o.optString("stem", "");
                String subject = o.optString("subject", "");
                int count = o.optInt("count", 1);
                TextView tv = new TextView(this);
                tv.setText((i + 1) + ". [" + subject + "] " + stem + "（错 " + count + " 次）");
                tv.setTextColor(Color.parseColor("#333333"));
                tv.setTextSize(14);
                tv.setPadding(0, 8, 0, 8);
                wrongContainer.addView(tv);
            }
        }
        wrongOverview.setText("累计错题：" + total + " 道（共答错 " + totalWrongCount + " 次）");
        renderWrongOverviewPaged(arr);
    }

    private void renderWrongOverviewPaged(JSONArray arr) {
        currentWrongArr = arr;
        int total = arr.length();
        int totalPages = Math.max(1, (total + WRONG_PAGE_SIZE - 1) / WRONG_PAGE_SIZE);
        if (wrongPage >= totalPages) wrongPage = totalPages - 1;
        if (wrongPage < 0) wrongPage = 0;
        LinearLayout listBox = findViewById(R.id.llWrongOverviewList);
        TextView tvPage = findViewById(R.id.tvWrongPage);
        Button btnPrev = findViewById(R.id.btnWrongPrev);
        Button btnNext = findViewById(R.id.btnWrongNext);
        if (listBox != null) {
            listBox.removeAllViews();
            if (total == 0) {
                TextView tv = new TextView(this);
                tv.setText("暂无错题记录");
                tv.setTextColor(Color.parseColor("#999999"));
                tv.setPadding(0, 8, 0, 8);
                listBox.addView(tv);
            } else {
                int start = wrongPage * WRONG_PAGE_SIZE;
                int end = Math.min(total, start + WRONG_PAGE_SIZE);
                for (int i = start; i < end; i++) {
                    try {
                        JSONObject o = arr.getJSONObject(i);
                        String subject = o.optString("subject", "");
                        String stem = o.optString("stem", "");
                        String answer = o.optString("answer", "");
                        int count = o.optInt("count", 1);
                        TextView tv = new TextView(this);
                        tv.setText((i + 1) + ". [" + subject + "] " + stem
                                + "\n   正确答案：" + answer + " ｜ 答错 " + count + " 次");
                        tv.setTextColor(Color.parseColor("#333333"));
                        tv.setTextSize(14);
                        tv.setPadding(0, 8, 0, 8);
                        listBox.addView(tv);
                    } catch (Exception ignored) {}
                }
            }
        }
        if (tvPage != null) tvPage.setText((wrongPage + 1) + "/" + totalPages);
        if (btnPrev != null) {
            boolean canPrev = wrongPage > 0;
            btnPrev.setEnabled(canPrev);
            btnPrev.setAlpha(canPrev ? 1f : 0.4f);
            btnPrev.setOnClickListener(v -> {
                if (wrongPage > 0) {
                    wrongPage--;
                    renderWrongOverviewPaged(currentWrongArr);
                }
            });
        }
        if (btnNext != null) {
            boolean canNext = wrongPage < totalPages - 1;
            btnNext.setEnabled(canNext);
            btnNext.setAlpha(canNext ? 1f : 0.4f);
            btnNext.setOnClickListener(v -> {
                if (wrongPage < totalPages - 1) {
                    wrongPage++;
                    renderWrongOverviewPaged(currentWrongArr);
                }
            });
        }
    }

    // --- 权限引导与队列 ---
    private List<PermissionItem> buildPermissionItems() {
        List<PermissionItem> items = new ArrayList<>();
        items.add(new PermissionItem("notification", "通知权限", "用于显示常驻状态和更新提醒"));
        items.add(new PermissionItem("battery", "电池优化白名单", "避免后台被系统清理"));
        items.add(new PermissionItem("admin", "设备管理器", "防止答题锁被直接卸载"));
        items.add(new PermissionItem("accessibility", "无障碍服务", "必须开启，否则锁屏辅助功能可能不生效"));
        items.add(new PermissionItem("usage", "使用情况访问权限", "建议开启：锁屏解锁后判断前台应用更准确，锁不住的问题大多靠它解决"));
        return items;
    }

    private View createPermissionRow(PermissionItem item, boolean granted) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));
        row.setClickable(!granted);
        row.setFocusable(!granted);
        LinearLayout textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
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
        String statusText;
        if (granted) {
            statusText = "已开启";
        } else if ("accessibility".equals(item.key)
        && KidsLockAccessibilityService.isEnabled(this)
        && !KidsLockAccessibilityService.isConnected()) {
             statusText = "未生效";
            } else {
        statusText = "去开启";
           }
        status.setText(statusText);
        status.setTextSize(15);
        status.setTypeface(null, android.graphics.Typeface.BOLD);
        status.setTextColor(getResources().getColor(
        granted ? R.color.correct_green : R.color.wrong_red));
        status.setPadding(dp(12), dp(8), dp(4), dp(8));
        status.setClickable(!granted);
        status.setFocusable(!granted);
        if (!granted) {
            View.OnClickListener openListener = v -> openPermissionSetting(item.key);
            status.setOnClickListener(openListener);
            row.setOnClickListener(openListener);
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
        if (key == null) return false;
        switch (key) {
            case "notification":
                return isNotificationEnabled();
            case "battery":
                return isIgnoringBatteryOptimizations();
            case "admin":
                return isAdminActive();
            case "accessibility":
                return KidsLockAccessibilityService.isEnabled(this)
                && KidsLockAccessibilityService.isConnected();
            case "usage":
                return isUsageAccessGranted();
            default:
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
            toast("所有权限均已开启");
            return;
        }
        permissionQueueRunning = true;
        waitingPermissionReturn = false;
        openNextPermission();
    }

    private void continuePermissionQueueIfNeeded() {
        if (!permissionQueueRunning || !waitingPermissionReturn) return;
        waitingPermissionReturn = false;
        refreshPermissionCard();
        refreshPendingPermissions();
        if (pendingPermissionItems.isEmpty()) {
            permissionQueueRunning = false;
            waitingPermissionReturn = false;
            refreshPermissionCard();
            toast("权限设置流程已完成");
            return;
        }
        PermissionItem current = pendingPermissionItems.get(0);
        if ("accessibility".equals(current.key)
                && !isPermissionGranted(current.key)) {
            showAccessibilityReturnDialog();
            return;
        }
        if ("usage".equals(current.key)
                && !isPermissionGranted(current.key)) {
            showUsageReturnDialog();
            return;
        }
        openNextPermission();
    }

    private void refreshPendingPermissions() {
        List<PermissionItem> stillMissing = new ArrayList<>();
        for (PermissionItem item : buildPermissionItems()) {
            if (!isPermissionGranted(item.key)) {
                stillMissing.add(item);
            }
        }
        pendingPermissionItems.clear();
        pendingPermissionItems.addAll(stillMissing);
    }

    private void openNextPermission() {
        if (pendingPermissionItems.isEmpty()) {
            permissionQueueRunning = false;
            waitingPermissionReturn = false;
            refreshPermissionCard();
            toast("权限设置流程已完成");
            return;
        }
        PermissionItem current = pendingPermissionItems.get(0);
        waitingPermissionReturn = true;
        openPermissionSetting(current.key);
    }

    private void openPermissionSetting(String key) {
        if (key == null) return;
        try {
            switch (key) {
                case "notification": {
                    Intent intent;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                    } else {
                        intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName()));
                    }
                    startActivity(intent);
                    break;
                }
                case "battery":
                    openBatterySettings();
                    break;
                case "admin": {
                    Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                    intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent());
                    intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            "开启后，卸载本应用前必须先停用设备管理器，用于防止孩子误卸载。");
                    startActivity(intent);
                    break;
                }
                case "accessibility":
                    openAccessibilitySettings();
                    break;
                case "usage":
                    startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                    break;
                default:
                    openAppDetailsSettings();
                    break;
            }
        } catch (Exception e) {
            Log.w(TAG, "无法打开权限设置：" + key, e);
            if (!"accessibility".equals(key)) {
                toast("该手机未找到对应设置页，请手动到应用设置中开启");
                openAppDetailsSettings();
            }
        }
    }

    private void openAccessibilitySettings() {
        ComponentName component = new ComponentName(
                this, KidsLockAccessibilityService.class);
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            String componentString = component.flattenToString();
            intent.putExtra(":settings:fragment_args_key", componentString);
            intent.putExtra("settings:fragment_args_key", componentString);
            startActivity(intent);
            return;
        } catch (Exception e) {
            Log.w(TAG, "打开无障碍总列表失败", e);
        }
        try {
            Intent intent = new Intent(
                    "android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
            intent.putExtra(Intent.EXTRA_COMPONENT_NAME, component);
            intent.putExtra(
                    "android.provider.extra.ACCESSIBILITY_COMPONENT", component);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "打开无障碍详情页失败", e);
            toast("未找到无障碍设置页，请在系统设置中搜索“无障碍”");
        }
    }

    private void showAccessibilityReturnDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (permissionDialogShowing) return;
        refreshPendingPermissions();
        if (pendingPermissionItems.isEmpty()) {
            permissionQueueRunning = false;
            waitingPermissionReturn = false;
            refreshPermissionCard();
            return;
        }
        StringBuilder missing = new StringBuilder();
        for (int i = 0; i < pendingPermissionItems.size(); i++) {
            if (i > 0) missing.append("、");
            missing.append(pendingPermissionItems.get(i).title);
        }
        String currentTitle = pendingPermissionItems.get(0).title;
        String message = "还没开的：" + missing
                + "\n\n当前页面如果找不到「" + currentTitle
                + "」，可以在系统设置顶部搜索“无障碍”，进入后找到“呵护锁”并打开。";
        showPermissionQueueDialog(
                "还剩 " + pendingPermissionItems.size() + " 项没开",
                message,
                () -> {
                    permissionQueueRunning = false;
                    waitingPermissionReturn = false;
                    refreshPermissionCard();
                },
                () -> {
                    refreshPendingPermissions();
                    if (pendingPermissionItems.isEmpty()) {
                        permissionQueueRunning = false;
                        waitingPermissionReturn = false;
                        refreshPermissionCard();
                        return;
                    }
                    openNextPermission();
                });
    }

    private void showUsageReturnDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (permissionDialogShowing) return;
        refreshPendingPermissions();
        if (pendingPermissionItems.isEmpty()) {
            permissionQueueRunning = false;
            waitingPermissionReturn = false;
            refreshPermissionCard();
            return;
        }
        StringBuilder missing = new StringBuilder();
        for (int i = 0; i < pendingPermissionItems.size(); i++) {
            if (i > 0) missing.append("、");
            missing.append(pendingPermissionItems.get(i).title);
        }
        String message = "还没开的：" + missing
                + "\n\n当前页面如果找不到「使用情况访问权限」，可以在系统设置顶部搜索“使用情况访问”，进入后找到“呵护锁”并允许。";
        showPermissionQueueDialog(
                "还剩 " + pendingPermissionItems.size() + " 项没开",
                message,
                () -> {
                    permissionQueueRunning = false;
                    waitingPermissionReturn = false;
                    refreshPermissionCard();
                },
                () -> {
                    refreshPendingPermissions();
                    if (pendingPermissionItems.isEmpty()) {
                        permissionQueueRunning = false;
                        waitingPermissionReturn = false;
                        refreshPermissionCard();
                        return;
                    }
                    openNextPermission();
                });
    }

    private void showPermissionQueueDialog(
            String titleText,
            String messageText,
            Runnable onCancel,
            Runnable onContinue) {
        if (isFinishing() || isDestroyed()) return;
        if (permissionDialogShowing) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(24), dp(24), dp(18));
        android.graphics.drawable.GradientDrawable background =
                new android.graphics.drawable.GradientDrawable();
        background.setColor(Color.parseColor("#FFF8EE"));
        background.setCornerRadius(dp(22));
        box.setBackground(background);
        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(Color.parseColor("#6B3D18"));
        title.setTextSize(21);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(title);
        TextView message = new TextView(this);
        message.setText(messageText);
        message.setTextColor(Color.parseColor("#4B3A2B"));
        message.setTextSize(15);
        message.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams messageLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        messageLp.topMargin = dp(14);
        box.addView(message, messageLp);
        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rowLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(18);
        box.addView(buttonRow, rowLp);
        Button cancelButton = createPermissionDialogButton("取消", false);
        Button continueButton = createPermissionDialogButton("继续", true);
        buttonRow.addView(cancelButton);
        buttonRow.addView(continueButton);
        permissionDialogShowing = true;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .setCancelable(false)
                .create();
        cancelButton.setOnClickListener(v -> {
            permissionDialogShowing = false;
            dialog.dismiss();
            if (onCancel != null) onCancel.run();
        });
        continueButton.setOnClickListener(v -> {
            permissionDialogShowing = false;
            dialog.dismiss();
            if (onContinue != null) onContinue.run();
        });
        dialog.setOnDismissListener(d -> permissionDialogShowing = false);
        dialog.setCanceledOnTouchOutside(false);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(
                    android.R.color.transparent);
        }
        dialog.show();
    }

    private Button createPermissionDialogButton(String text, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(16);
        button.setAllCaps(false);
        button.setMinWidth(dp(88));
        button.setMinimumHeight(dp(44));
        button.setPadding(dp(18), dp(8), dp(18), dp(8));
        android.graphics.drawable.GradientDrawable drawable =
                new android.graphics.drawable.GradientDrawable();
        drawable.setCornerRadius(dp(14));
        if (primary) {
            drawable.setColor(Color.parseColor("#B96A22"));
            button.setTextColor(Color.WHITE);
        } else {
            drawable.setColor(Color.parseColor("#F3E4D1"));
            button.setTextColor(Color.parseColor("#7A4B25"));
        }
        button.setBackground(drawable);
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        if (!primary) params.rightMargin = dp(10);
        button.setLayoutParams(params);
        return button;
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
        box.setPadding(dp(24), dp(24), dp(24), dp(24));
        try {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(android.graphics.Color.parseColor("#FCF9F2"));
            bg.setCornerRadius(dp(24));
            box.setBackground(bg);
        } catch (Exception ignored) {}
        TextView title = new TextView(this);
        title.setText("开机自动锁屏还需要以下设置");
        title.setTextColor(android.graphics.Color.parseColor("#1E5A46"));
        title.setTextSize(22);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        TextView desc = new TextView(this);
        desc.setText("建议全部开启，否则关机重启或到点后可能无法自动弹题：");
        desc.setTextColor(android.graphics.Color.parseColor("#666666"));
        desc.setTextSize(15);
        desc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.setMargins(dp(0), dp(12), dp(0), dp(20));
        box.addView(desc, descLp);
        if (needOverlay) {
            box.addView(guideButton("① 开启「悬浮窗」权限", v -> openOverlaySettings()));
        }
        if (needBattery) {
            box.addView(guideButton("② 加入电池省电白名单", v -> requestIgnoreBatteryOptimizations()));
        }
        box.addView(guideButton("③ 允许「开机自启动」", v -> openAutoStartSettings()));
        box.addView(guideButton("④ 修改默认密码：1234", v -> {
            if (holder[0] != null) holder[0].dismiss();
            showPinDialog();
        }));
        Button close = new Button(this);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        closeLp.setMargins(dp(0), dp(24), dp(0), dp(0));
        close.setLayoutParams(closeLp);
        close.setText("确定");
        close.setTextSize(18);
        close.setTextColor(android.graphics.Color.WHITE);
        close.setAllCaps(false);
        try {
            android.graphics.drawable.GradientDrawable closeBg = new android.graphics.drawable.GradientDrawable();
            closeBg.setColor(android.graphics.Color.parseColor("#D97706"));
            closeBg.setCornerRadius(dp(12));
            close.setBackground(closeBg);
        } catch (Exception ignored) {}
        close.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        box.addView(close);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

    private Button guideButton(String text, android.view.View.OnClickListener listener) {
        Button b = new Button(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        lp.setMargins(dp(0), dp(0), dp(0), dp(12));
        b.setLayoutParams(lp);
        b.setText(text);
        b.setTextSize(16);
        b.setTextColor(android.graphics.Color.parseColor("#1E5A46"));
        b.setAllCaps(false);
        try {
            android.graphics.drawable.GradientDrawable btnBg = new android.graphics.drawable.GradientDrawable();
            btnBg.setColor(android.graphics.Color.parseColor("#F5F5F5"));
            btnBg.setCornerRadius(dp(12));
            btnBg.setStroke(dp(1), android.graphics.Color.parseColor("#E0E0E0"));
            b.setBackground(btnBg);
        } catch (Exception ignored) {}
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(listener);
        return b;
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

    private void requestIgnoreBatteryOptimizations() {
        if (isIgnoringBatteryOptimizations()) {
            toast("本应用已在省电白名单中，无需设置");
            return;
        }
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));
        try {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(Color.parseColor("#FCF9F2"));
            bg.setCornerRadius(dp(24));
            box.setBackground(bg);
        } catch (Exception ignored) {}
        TextView title = new TextView(this);
        title.setText("加入电池省电白名单");
        title.setTextColor(Color.parseColor("#1E5A46"));
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        TextView desc = new TextView(this);
        desc.setText("为避免锁屏服务被系统清理，请允许本应用后台运行。\n\n"
                + "一般路径：设置 → 应用 → 呵护锁 → 电池/省电 → 允许后台运行（或“不限制”）。\n\n"
                + "系统如果不支持自动跳转，可点“打开应用详情”手动设置。");
        desc.setTextColor(Color.parseColor("#555555"));
        desc.setTextSize(15);
        desc.setLineSpacing(dp(4), 1f);
        desc.setGravity(Gravity.START);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.setMargins(dp(0), dp(12), dp(0), dp(20));
        box.addView(desc, descLp);
        Button btnTry = new Button(this);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        btnLp.setMargins(dp(0), dp(0), dp(0), dp(12));
        btnTry.setLayoutParams(btnLp);
        btnTry.setText("尝试打开系统设置");
        btnTry.setTextSize(16);
        btnTry.setTextColor(Color.WHITE);
        btnTry.setAllCaps(false);
        try {
            android.graphics.drawable.GradientDrawable b = new android.graphics.drawable.GradientDrawable();
            b.setColor(Color.parseColor("#D97706"));
            b.setCornerRadius(dp(12));
            btnTry.setBackground(b);
        } catch (Exception ignored) {}
        btnTry.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            openBatterySettings();
        });
        box.addView(btnTry);
        Button btnDetails = new Button(this);
        LinearLayout.LayoutParams btn2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        btn2Lp.setMargins(dp(0), dp(0), dp(0), dp(12));
        btnDetails.setLayoutParams(btn2Lp);
        btnDetails.setText("打开应用详情");
        btnDetails.setTextSize(16);
        btnDetails.setTextColor(Color.parseColor("#1E5A46"));
        btnDetails.setAllCaps(false);
        try {
            android.graphics.drawable.GradientDrawable b2 = new android.graphics.drawable.GradientDrawable();
            b2.setColor(Color.parseColor("#F5F5F5"));
            b2.setCornerRadius(dp(12));
            b2.setStroke(dp(1), Color.parseColor("#E0E0E0"));
            btnDetails.setBackground(b2);
        } catch (Exception ignored) {}
        btnDetails.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            openAppDetailsSettings();
        });
        box.addView(btnDetails);
        Button btnCancel = new Button(this);
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));
        btnCancel.setText("取消");
        btnCancel.setTextSize(16);
        btnCancel.setTextColor(Color.parseColor("#666666"));
        btnCancel.setAllCaps(false);
        try {
            android.graphics.drawable.GradientDrawable b3 = new android.graphics.drawable.GradientDrawable();
            b3.setColor(Color.parseColor("#F5F5F5"));
            b3.setCornerRadius(dp(12));
            b3.setStroke(dp(1), Color.parseColor("#E0E0E0"));
            btnCancel.setBackground(b3);
        } catch (Exception ignored) {}
        btnCancel.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        box.addView(btnCancel);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

    private boolean isNotificationEnabled() {
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.N;
        }
        return manager.areNotificationsEnabled();
    }

    private boolean isUsageAccessGranted() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return true;
        }
        try {
            UsageStatsManager manager =
                    (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
            if (manager == null) return false;
            long now = System.currentTimeMillis();
            List<android.app.usage.UsageStats> stats =
                    manager.queryUsageStats(
                            UsageStatsManager.INTERVAL_BEST,
                            now - 7L * 24 * 60 * 60 * 1000,
                            now);
            if (stats == null || stats.isEmpty()) return false;
            int otherPackages = 0;
            for (android.app.usage.UsageStats stat : stats) {
                if (stat == null || TextUtils.isEmpty(stat.getPackageName())) continue;
                if (!getPackageName().equals(stat.getPackageName())) {
                    otherPackages++;
                    if (otherPackages >= 3) return true;
                }
            }
            return false;
        } catch (Exception e) {
            Log.w(TAG, "检测使用情况访问权限失败", e);
            return false;
        }
    }

    private void refreshPermissionCard() {
        if (permissionList == null
                || tvPermissionSummary == null
                || btnEnableAllPermissions == null) {
            return;
        }
        List<PermissionItem> allItems = buildPermissionItems();
        List<PermissionItem> missingItems = new ArrayList<>();
        for (PermissionItem item : allItems) {
            if (!isPermissionGranted(item.key)) {
                missingItems.add(item);
            }
        }
        permissionList.removeAllViews();
        if (missingItems.isEmpty()) {
            tvPermissionSummary.setText("五项必要权限均已开启。");
            tvPermissionSummary.setTextColor(
                    getResources().getColor(R.color.correct_green));
            btnEnableAllPermissions.setText("已全部开启");
            btnEnableAllPermissions.setEnabled(false);
            btnEnableAllPermissions.setAlpha(0.55f);
        } else {
            tvPermissionSummary.setText(
                    "还差 " + missingItems.size()
                            + " 项没开。点下面的按钮，App 会自己跳到对应的系统页面。");
            tvPermissionSummary.setTextColor(
                    getResources().getColor(R.color.wrong_red));
            btnEnableAllPermissions.setText(
                    "一键开启剩余 " + missingItems.size() + " 项");
            btnEnableAllPermissions.setEnabled(true);
            btnEnableAllPermissions.setAlpha(1f);
        }
        for (PermissionItem item : allItems) {
            boolean granted = isPermissionGranted(item.key);
            permissionList.addView(createPermissionRow(item, granted));
        }
    }

    // --- 电池与自启动 ---
    private void openBatteryOptSetting() {
        Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
        intent.setData(Uri.parse("package:" + getPackageName()));
        try {
            startActivity(intent);
        } catch (Exception e) {
            Intent fallback = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            startActivity(fallback);
        }
    }

    private void showLockTaskTip() {
        new AlertDialog.Builder(this)
                .setTitle("锁定后台")
                .setMessage("请打开最近任务列表，找到「呵护锁」，向下滑动卡片完成加锁，防止系统清理后台！")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void openAutoStartSettings() {
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity")))) {
            return;
        }
        if (tryStartAutoStart(new Intent("miui.intent.action.APP_MANAGER"))) {
            return;
        }
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")))) {
            return;
        }
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.optimize.process.ProtectActivity")))) {
            return;
        }
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity")))) {
            return;
        }
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.startupapp.StartupAppListActivity")))) {
            return;
        }
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.oppo.safe",
                "com.oppo.safe.permission.startup.StartupAppListActivity")))) {
            return;
        }
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.vivo.permissionmanager",
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")))) {
            return;
        }
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")))) {
            return;
        }
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.ui.battery.BatteryActivity")))) {
            return;
        }
        if (tryStartAutoStart(new Intent().setComponent(new ComponentName(
                "com.meizu.safe",
                "com.meizu.safe.permission.SmartBGActivity")))) {
            return;
        }
        toast("当前系统未提供自启动设置页，请在应用信息里找到“自启动/后台运行/省电管理”手动允许");
        openAppDetailsSettings();
    }

    private boolean tryStartAutoStart(Intent intent) {
        try {
            if (intent == null) return false;
            if (intent.resolveActivity(getPackageManager()) == null) return false;
            startActivity(intent);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "尝试打开自启动页失败", e);
            return false;
        }
    }

    // --- 设备管理器 ---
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
            final AlertDialog[] holder = new AlertDialog[1];
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.setPadding(dp(24), dp(24), dp(24), dp(24));
            try {
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(Color.parseColor("#FCF9F2"));
                bg.setCornerRadius(dp(24));
                box.setBackground(bg);
            } catch (Exception ignored) {}
            TextView title = new TextView(this);
            title.setText("关闭防卸载保护？");
            title.setTextColor(Color.parseColor("#1E5A46"));
            title.setTextSize(20);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            title.setGravity(Gravity.CENTER);
            box.addView(title);
            TextView desc = new TextView(this);
            desc.setText("关闭后，本应用会像普通应用一样可以被直接卸载。\n\n"
                    + "如只是想临时卸载，可关闭后再重新开启。");
            desc.setTextColor(Color.parseColor("#555555"));
            desc.setTextSize(15);
            desc.setLineSpacing(dp(4), 1f);
            desc.setGravity(Gravity.START);
            LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            descLp.setMargins(dp(0), dp(12), dp(0), dp(20));
            box.addView(desc, descLp);
            Button btnClose = new Button(this);
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
            btnLp.setMargins(dp(0), dp(0), dp(0), dp(12));
            btnClose.setLayoutParams(btnLp);
            btnClose.setText("关闭");
            btnClose.setTextSize(16);
            btnClose.setTextColor(Color.WHITE);
            btnClose.setAllCaps(false);
            try {
                android.graphics.drawable.GradientDrawable b = new android.graphics.drawable.GradientDrawable();
                b.setColor(Color.parseColor("#D97706"));
                b.setCornerRadius(dp(12));
                btnClose.setBackground(b);
            } catch (Exception ignored) {}
            btnClose.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                try {
                    dpm.removeActiveAdmin(admin);
                    ownerUninstallBlocked = false;
                    toast("已关闭防卸载保护");
                } catch (Exception e) {
                    toast("取消失败，请到系统设置 → 设备管理器中停用");
                }
                updateStatus();
            });
            box.addView(btnClose);
            Button btnCancel = new Button(this);
            btnCancel.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));
            btnCancel.setText("取消");
            btnCancel.setTextSize(16);
            btnCancel.setTextColor(Color.parseColor("#666666"));
            btnCancel.setAllCaps(false);
            try {
                android.graphics.drawable.GradientDrawable b2 = new android.graphics.drawable.GradientDrawable();
                b2.setColor(Color.parseColor("#F5F5F5"));
                b2.setCornerRadius(dp(12));
                b2.setStroke(dp(1), Color.parseColor("#E0E0E0"));
                btnCancel.setBackground(b2);
            } catch (Exception ignored) {}
            btnCancel.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
            });
            box.addView(btnCancel);
            AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
            holder[0] = dialog;
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }
            dialog.setOnDismissListener(d -> refreshMainUI());
            dialog.show();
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

    // --- PIN码与安全问题 ---
    private void showPinDialog() {
        final StringBuilder pin = new StringBuilder();
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));
        box.setMinimumWidth(dp(340));
        try {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(Color.parseColor("#FCF9F2"));
            bg.setCornerRadius(dp(24));
            box.setBackground(bg);
        } catch (Exception ignored) {}
        TextView title = new TextView(this);
        title.setText("设置家长PIN码（4位数字）");
        title.setTextColor(Color.parseColor("#1E5A46"));
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        final TextView display = new TextView(this);
        display.setText("○  ○  ○  ○");
        display.setTextColor(Color.parseColor("#333333"));
        display.setTextSize(28);
        display.setLetterSpacing(0.15f);
        display.setSingleLine(true);
        display.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams displayLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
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
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        saveLp.setMargins(dp(4), dp(12), dp(4), dp(4));
        box.addView(save, saveLp);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

    private Button pinPadButton(String text) {
        Button b = new Button(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), dp(52));
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        b.setText(text);
        b.setTextSize(18);
        b.setAllCaps(false);
        b.setFocusable(true);
        b.setClickable(true);
        boolean isAction = "保存".equals(text) || "下一步".equals(text);
        boolean isCancel = "取消".equals(text) || "清除".equals(text);
        if (isAction) {
            b.setTextColor(Color.WHITE);
            try {
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(Color.parseColor("#D97706"));
                bg.setCornerRadius(dp(10));
                b.setBackground(bg);
            } catch (Exception ignored) {}
        } else {
            b.setTextColor(isCancel ? Color.parseColor("#666666") : Color.parseColor("#1E5A46"));
            try {
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(Color.parseColor("#F5F5F5"));
                bg.setCornerRadius(dp(10));
                bg.setStroke(dp(1), Color.parseColor("#E0E0E0"));
                b.setBackground(bg);
            } catch (Exception ignored) {}
        }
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
        box.setPadding(dp(24), dp(24), dp(24), dp(24));
        box.setMinimumWidth(dp(340));
        try {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(Color.parseColor("#FCF9F2"));
            bg.setCornerRadius(dp(24));
            box.setBackground(bg);
        } catch (Exception ignored) {}
        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(Color.parseColor("#1E5A46"));
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        TextView hint = new TextView(this);
        hint.setText("请输入 4 位出生年份，例如 1975");
        hint.setTextColor(Color.parseColor("#666666"));
        hint.setTextSize(15);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hintLp.setMargins(dp(0), dp(8), dp(0), dp(8));
        box.addView(hint, hintLp);
        final TextView display = new TextView(this);
        display.setTextColor(Color.parseColor("#333333"));
        display.setTextSize(28);
        display.setLetterSpacing(0.15f);
        display.setSingleLine(true);
        display.setGravity(Gravity.CENTER);
        updatePinDots(display, 0);
        LinearLayout.LayoutParams displayLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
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
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        actionLp.setMargins(dp(4), dp(12), dp(4), dp(4));
        box.addView(action, actionLp);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();
    }

    private interface YearCallback {
        void onYearEntered(int year);
    }

    // --- 图标隐藏 ---
    private void refreshIconHideStatus() {
        if(btn_toggle_icon_hide == null) return;
        ComponentName aliasComponent = new ComponentName(this, "com.steamaple.greenbirdkidslock.MainLauncherAlias");
        int state = getPackageManager().getComponentEnabledSetting(aliasComponent);
        boolean iconVisible = state != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        if (iconVisible) {
            btn_toggle_icon_hide.setText("隐藏桌面图标");
        } else {
            btn_toggle_icon_hide.setText("显示桌面图标");
        }
    }

    /**
 * 直接在卡片内展示找回二维码，点击可保存到相册
 */
private void showRecoverQrDirectly() {
    final String qrUrl = "https://hehusuo.com/hehusuo/open.html";
    final Bitmap qrBmp = buildQrBitmap(qrUrl, 400, 400);
    if (qrBmp == null) return;
    ivRecoverQr.setImageBitmap(qrBmp);

    // 点击保存到相册
    ivRecoverQr.setOnClickListener(v -> {
        pendingQrBitmap = qrBmp;
        if (hasMediaSavePermission()) {
            saveBitmapToAlbum(qrBmp);
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityCompat.requestPermissions(MainActivity.this,
                        new String[]{Manifest.permission.READ_MEDIA_IMAGES}, REQUEST_MEDIA_PERM);
            } else {
                ActivityCompat.requestPermissions(MainActivity.this,
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_MEDIA_PERM);
            }
        }
    });
}


private void toggleDesktopIcon() {
    ComponentName aliasComponent = new ComponentName(this, "com.steamaple.greenbirdkidslock.MainLauncherAlias");
    PackageManager pm = getPackageManager();
    int current = pm.getComponentEnabledSetting(aliasComponent);
    boolean nowShow = current != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;

    if (nowShow) {
        // ========== 弹窗样式统一为和二维码弹窗一致的浅米色圆角风格 ==========
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));

        try {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(Color.parseColor("#FCF9F2"));
            bg.setCornerRadius(dp(24));
            box.setBackground(bg);
        } catch (Exception ignored) {}

        TextView title = new TextView(this);
        title.setText("确认隐藏图标？");
        title.setTextColor(Color.parseColor("#1E5A46"));
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.START);
        box.addView(title);

        TextView desc = new TextView(this);
        desc.setText("隐藏后桌面看不到应用图标，请确认三种找回方式可用！\n1.通知栏入口\n2.扫码深链");
        desc.setTextColor(Color.parseColor("#555555"));
        desc.setTextSize(15);
        desc.setLineSpacing(dp(4), 1f);
        desc.setGravity(Gravity.START);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.setMargins(0, dp(12), 0, dp(20));
        box.addView(desc, descLp);

        // 按钮行
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnRow.setLayoutParams(rowLp);

        Button btnCancel = new Button(this);
        btnCancel.setText("取消");
        btnCancel.setTextSize(16);
        btnCancel.setAllCaps(false);
        btnCancel.setTextColor(Color.parseColor("#666666"));
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44));
        cancelLp.rightMargin = dp(12);
        btnCancel.setLayoutParams(cancelLp);
        try {
            android.graphics.drawable.GradientDrawable btnBg = new android.graphics.drawable.GradientDrawable();
            btnBg.setColor(Color.parseColor("#F5F5F5"));
            btnBg.setCornerRadius(dp(12));
            btnBg.setStroke(dp(1), Color.parseColor("#E0E0E0"));
            btnCancel.setBackground(btnBg);
        } catch (Exception ignored) {}
        btnCancel.setOnClickListener(v -> holder[0].dismiss());
        btnRow.addView(btnCancel);

        Button btnConfirm = new Button(this);
        btnConfirm.setText("确认隐藏");
        btnConfirm.setTextSize(16);
        btnConfirm.setAllCaps(false);
        btnConfirm.setTextColor(Color.WHITE);
        btnConfirm.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44)));
        try {
            android.graphics.drawable.GradientDrawable btnBg = new android.graphics.drawable.GradientDrawable();
            btnBg.setColor(Color.parseColor("#D97706"));
            btnBg.setCornerRadius(dp(12));
            btnConfirm.setBackground(btnBg);
        } catch (Exception ignored) {}
        btnConfirm.setOnClickListener(v -> {
            pm.setComponentEnabledSetting(aliasComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
            refreshIconHideStatus();
            Toast.makeText(MainActivity.this, "桌面图标已隐藏", Toast.LENGTH_SHORT).show();
            holder[0].dismiss();
        });
        btnRow.addView(btnConfirm);
        box.addView(btnRow);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.setOnDismissListener(d -> refreshMainUI());
        dialog.show();

    } else {
        pm.setComponentEnabledSetting(aliasComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP);
        refreshIconHideStatus();
        Toast.makeText(MainActivity.this, "桌面图标已恢复", Toast.LENGTH_SHORT).show();
    }
}


private void openNotifySetting() {
    // 先确保家长入口前台服务在运行，避免返回后通知消失
    ensureParentEntryService();

    try {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        startActivity(intent);
    } catch (Exception e) {
        toast("请在系统设置 → 应用 → 呵护锁 → 通知 中查看");
    }
}

private void ensureParentEntryService() {
    try {
        Intent serviceIntent = new Intent(this, ParentEntryService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
    } catch (Exception e) {
        Log.w(TAG, "启动 ParentEntryService 失败", e);
    }
}

    // --- 二维码 ---
    private Bitmap buildQrBitmap(String content, int w, int h) {
        Map<EncodeHintType, Object> hints = new HashMap<>();
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        try {
            BitMatrix bitMatrix = new MultiFormatWriter()
                    .encode(content, BarcodeFormat.QR_CODE, w, h, hints);
            Bitmap qrBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            for (int x = 0; x < w; x++) {
                for (int y = 0; y < h; y++) {
                    qrBmp.setPixel(x, y, bitMatrix.get(x, y) ? Color.BLACK : Color.WHITE);
                }
            }
            int textHeight = 80;
            Bitmap result = Bitmap.createBitmap(w, h + textHeight, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(result);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(qrBmp, 0, 0, null);
            Paint paint = new Paint();
            paint.setColor(Color.parseColor("#333333"));
            paint.setTextSize(24);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setAntiAlias(true);
            String tip = "微信或浏览器扫描打开呵护锁";
            canvas.drawText(tip, w / 2, h + 50, paint);
            qrBmp.recycle();
            return result;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private void saveBitmapToAlbum(Bitmap bitmap) {
        if (bitmap == null) {
            Toast.makeText(this, "二维码为空", Toast.LENGTH_SHORT).show();
            return;
        }
        String displayName = "hehusuo_recover_qr_" + System.currentTimeMillis() + ".png";
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                values.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/hehusuo");
                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (uri == null) {
                    Toast.makeText(this, "创建图片记录失败", Toast.LENGTH_SHORT).show();
                    return;
                }
                OutputStream out = getContentResolver().openOutputStream(uri);
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out);
                out.close();
            } else {
                File picDir = Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_PICTURES);
                File targetDir = new File(picDir, "hehusuo");
                if (!targetDir.exists()) {
                    targetDir.mkdirs();
                }
                File targetFile = new File(targetDir, displayName);
                FileOutputStream fos = new FileOutputStream(targetFile);
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, fos);
                fos.flush();
                fos.close();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                values.put(MediaStore.Images.Media.DATA, targetFile.getAbsolutePath());
                getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                sendBroadcast(new Intent(
                        Intent.ACTION_MEDIA_SCANNER_SCAN_FILE,
                        Uri.fromFile(targetFile)));
            }
            Toast.makeText(this, "✅ 已保存到相册", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(this, "保存失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showQrRecoverDialog() {
        try {
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER_HORIZONTAL);
            int pad = (int) (20 * getResources().getDisplayMetrics().density);
            root.setPadding(pad, pad, pad, pad);
            AlertDialog.Builder builder = new AlertDialog.Builder(this, androidx.appcompat.R.style.Theme_AppCompat_Light_Dialog);
            builder.setTitle("扫码找回入口");
            ImageView ivQr = new ImageView(this);
            int size = (int) (240 * getResources().getDisplayMetrics().density);
            ivQr.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            ivQr.setScaleType(ImageView.ScaleType.FIT_CENTER);
            TextView tvSaveTip = new TextView(this);
            tvSaveTip.setText("点击保存到相册");
            tvSaveTip.setTextColor(Color.parseColor("#D2691E"));
            tvSaveTip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            LinearLayout.LayoutParams lpSave = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpSave.topMargin = (int)(12 * getResources().getDisplayMetrics().density);
            tvSaveTip.setLayoutParams(lpSave);
            TextView tvDesc = new TextView(this);
            tvDesc.setText("微信/浏览器扫描二维码即可打开App");
            tvDesc.setTextColor(Color.parseColor("#333333"));
            tvDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            LinearLayout.LayoutParams lpDesc = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpDesc.topMargin = (int)(8 * getResources().getDisplayMetrics().density);
            tvDesc.setLayoutParams(lpDesc);
            root.addView(ivQr);
            root.addView(tvSaveTip);
            root.addView(tvDesc);
            String qrUrl = "https://hehusuo.com/hehusuo/open.html";
            Bitmap qrBmp = buildQrBitmap(qrUrl, 480, 480);
            if (qrBmp == null) {
                Toast.makeText(this, "二维码生成失败，请检查 zxing 依赖", Toast.LENGTH_SHORT).show();
                return;
            }
            ivQr.setImageBitmap(qrBmp);
            View.OnClickListener saveClick = v -> {
                pendingQrBitmap = qrBmp;
                if (hasMediaSavePermission()) {
                    saveBitmapToAlbum(qrBmp);
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ActivityCompat.requestPermissions(MainActivity.this, new String[]{Manifest.permission.READ_MEDIA_IMAGES}, REQUEST_MEDIA_PERM);
                    } else {
                        ActivityCompat.requestPermissions(MainActivity.this, new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_MEDIA_PERM);
                    }
                }
            };
            ivQr.setOnClickListener(saveClick);
            tvSaveTip.setOnClickListener(saveClick);
            builder.setView(root);
            builder.setPositiveButton("确定", (dialog, which) -> dialog.dismiss());
            AlertDialog dialog = builder.create();
            dialog.show();
            TextView titleText = dialog.findViewById(android.R.id.title);
            if (titleText != null) {
                titleText.setTextSize(20);
                titleText.setTextColor(Color.parseColor("#D2691E"));
            }
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(this, "打开二维码弹窗异常：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private boolean hasMediaSavePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return true;
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
    }

    // --- 状态更新 ---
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
        tvInterval.setTextColor(Color.parseColor("#E53935"));
        tvUnlockCount.setText("解锁题数：" + pref.getUnlockCount() + " 道连续答对");
        tvUnlockCount.setTextColor(Color.parseColor("#E53935"));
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
            tvStatus.setTextColor(Color.parseColor("#E53935"));
            tvRemaining.setText("");
        }
        boolean adminActive = isAdminActive();
        btnAdminProtect.setText(adminActive
                ? "关闭防卸载保护"
                : "开启防卸载保护");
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

    private static String formatInterval(int seconds) {
        if (seconds < 60) return seconds + " 秒";
        return (seconds / 60) + " 分钟";
    }

    // --- 工具方法 ---
    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
