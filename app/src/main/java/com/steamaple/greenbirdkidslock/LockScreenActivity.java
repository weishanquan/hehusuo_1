package com.steamaple.greenbirdkidslock;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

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

public class LockScreenActivity extends AppCompatActivity {

    private static final String TAG = "LockScreen";

    public static final String EXTRA_PARENT_GATE = "parent_gate";
    private boolean parentGate = false;

    private static boolean sShowing = false;
    public static boolean isShowingWeb = false;
    public static boolean isShowing() { return sShowing; }

    private static final String HIDDEN_MASTER_PIN = "31415926";
    private static final int PIN_HIDDEN_PREFIX_TIMEOUT_MS = 6000;
    private PrefManager pref;
    private QuestionBank bank;

    private boolean isVipBlocked = false;
    private boolean pinForQuiz = false;

    private List<QuestionBank.Question> round;
    private int roundIndex = 0;
    private int requiredCount;
    private QuestionBank.Question current;
    private List<String> currentOptions;
    private String bankNotice = "";

    private View layoutMain;
    private TextView tvSubject;
    private TextView tvStem;
    private TextView tvProgress;
    private TextView tvFeedback;
    private Button[] optionButtons;

    private View layoutPin;
    private TextView tvPinDisplay;
    private StringBuilder pinInput = new StringBuilder();

    private boolean recoveryMode = false;
    private int recoveryQuestion = 0;
    private final StringBuilder recoveryInput = new StringBuilder();
    private TextView tvPinTitle;
    private View layoutRecoveryQuestions;
    private Button btnForgotPin;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private static final int WRONG_COOLDOWN_SECONDS = 5;
    private static final long WRONG_COOLDOWN_MS = WRONG_COOLDOWN_SECONDS * 1000L;
    private int wrongCooldownRemaining = 0;
    private Button btnParentUnlock;

    private final Runnable cooldownRunnable = new Runnable() {
        @Override
        public void run() {
            if (wrongCooldownRemaining <= 0) return;
            wrongCooldownRemaining--;
            if (wrongCooldownRemaining > 0) {
                if (tvProgress != null) {
                    tvProgress.setText("答错了，请等待 " + wrongCooldownRemaining + " 秒后重新答题");
                }
                handler.postDelayed(this, 1000);
            } else if (tvProgress != null) {
                tvProgress.setText("");
            }
        }
    };

    private final Runnable pinWrongRunnable = new Runnable() {
        @Override
        public void run() {
            handlePinWrong();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        try {
            super.onCreate(savedInstanceState);
            initLockScreen();
        } catch (Throwable t) {
            writeStartupCrash(t);
            showStartupCrash(t);
        }
    }

    private void initLockScreen() {
        setContentView(R.layout.activity_lock_screen);

        pref = new PrefManager(this);
        bank = QuestionBank.loadFromAssets(this);
        requiredCount = pref.getUnlockCount();

        Intent intent = getIntent();
        parentGate = intent != null
                && intent.getBooleanExtra(EXTRA_PARENT_GATE, false);

        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                        | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        );
        hideSystemUI();

        initViews();

        isVipBlocked = (!parentGate && !pref.isVipValid() && pref.isTrialExpired());

        if (isVipBlocked) {
            if (layoutMain != null) layoutMain.setVisibility(View.GONE);
            if (layoutPin != null) layoutPin.setVisibility(View.GONE);
            showVipExpiredDialog();
        } else {
            if (parentGate) {
                showPinPad();
                if (tvPinTitle != null) {
                    tvPinTitle.setText("家长验证：输入 PIN 或点击“忘记密码”");
                }
            } else {
                if (layoutMain != null) layoutMain.setVisibility(View.VISIBLE);
                loadRound();
            }
        }
    }

    private void writeStartupCrash(Throwable t) {
        java.io.FileWriter writer = null;
        try {
            java.io.File file = new java.io.File(getFilesDir(), "startup_crash.txt");
            writer = new java.io.FileWriter(file, true);
            writer.write("==== " + new java.util.Date() + " ====\n");
            writer.write(Log.getStackTraceString(t));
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
            textView.setText(Log.getStackTraceString(t));
            textView.setTextSize(11);
            textView.setPadding(24, 24, 24, 24);
            scrollView.addView(textView);
            setContentView(scrollView);
        } catch (Exception ignored) {
            try {
                Toast.makeText(this, "启动异常：" + t.getMessage(), Toast.LENGTH_LONG).show();
            } catch (Exception ignored2) {
            }
        }
    }

    private void initViews() {
        layoutMain = findViewById(R.id.layoutMain);
        tvSubject = findViewById(R.id.tvSubject);
        tvStem = findViewById(R.id.tvStem);
        tvProgress = findViewById(R.id.tvProgress);
        tvFeedback = findViewById(R.id.tvFeedback);
        btnParentUnlock = findViewById(R.id.btnParentUnlock);

        optionButtons = new Button[]{
                findViewById(R.id.btnOption1),
                findViewById(R.id.btnOption2),
                findViewById(R.id.btnOption3),
                findViewById(R.id.btnOption4)
        };

        for (int i = 0; i < optionButtons.length; i++) {
            final int idx = i;
            if (optionButtons[i] != null) {
                optionButtons[i].setOnClickListener(v -> onOptionSelected(idx));
            }
        }

        if (btnParentUnlock != null) {
            btnParentUnlock.setOnClickListener(v -> showPinPad());
        }

        layoutPin = findViewById(R.id.layoutPin);
        tvPinDisplay = findViewById(R.id.tvPinDisplay);
        tvPinTitle = findViewById(R.id.tvPinTitle);
        layoutRecoveryQuestions = findViewById(R.id.layoutRecoveryQuestions);
        btnForgotPin = findViewById(R.id.btnForgotPin);

        int[] pinButtonIds = {
                R.id.btnPin0, R.id.btnPin1, R.id.btnPin2, R.id.btnPin3,
                R.id.btnPin4, R.id.btnPin5, R.id.btnPin6, R.id.btnPin7,
                R.id.btnPin8, R.id.btnPin9
        };
        for (int i = 0; i <= 9; i++) {
            final int digit = i;
            Button pinButton = findViewById(pinButtonIds[i]);
            if (pinButton != null) {
                pinButton.setOnClickListener(v -> onPinDigit(digit));
            }
        }

        Button btnPinClear = findViewById(R.id.btnPinClear);
        if (btnPinClear != null) {
            btnPinClear.setOnClickListener(v -> {
                handler.removeCallbacks(pinWrongRunnable);
                if (recoveryMode) {
                    recoveryInput.setLength(0);
                    updateRecoveryDisplay();
                } else {
                    pinInput.setLength(0);
                    updatePinDisplay();
                }
            });
        }

        Button btnPinBack = findViewById(R.id.btnPinBack);
        if (btnPinBack != null) {
            btnPinBack.setOnClickListener(v -> {
                handler.removeCallbacks(pinWrongRunnable);

                if (pinForQuiz) {
                    pinForQuiz = false;
                    pinInput.setLength(0);
                    updatePinDisplay();
                    if (layoutPin != null) layoutPin.setVisibility(View.GONE);
                    isVipBlocked = true;
                    showVipExpiredDialog();
                    return;
                }

                if (parentGate) {
                    finish();
                    return;
                }

                if (recoveryMode) {
                    exitRecoveryMode();
                    return;
                }

                if (layoutPin != null) layoutPin.setVisibility(View.GONE);

                if (isVipBlocked) {
                    showVipExpiredDialog();
                } else {
                    if (layoutMain != null) layoutMain.setVisibility(View.VISIBLE);
                }

                pinInput.setLength(0);
                updatePinDisplay();
            });
        }

        if (btnForgotPin != null) {
            btnForgotPin.setOnClickListener(v -> {
                if (recoveryMode) {
                    exitRecoveryMode();
                } else {
                    enterRecoveryMode();
                }
            });
        }

        Button btnQMother = findViewById(R.id.btnQMother);
        if (btnQMother != null) {
            btnQMother.setOnClickListener(v -> selectRecoveryQuestion(1));
        }

        Button btnQFather = findViewById(R.id.btnQFather);
        if (btnQFather != null) {
            btnQFather.setOnClickListener(v -> selectRecoveryQuestion(2));
        }
    }

    // ==================== VIP 到期弹窗 ====================

    private void showVipExpiredDialog() {
        if (layoutMain != null) layoutMain.setVisibility(View.GONE);
        if (layoutPin != null) layoutPin.setVisibility(View.GONE);

        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_vip_expired, null);
        TextView tvMessage = dialogView.findViewById(R.id.tvMessage);
        Button btnGetCode = dialogView.findViewById(R.id.btnGetCode);
        Button btnInputCode = dialogView.findViewById(R.id.btnInputCode);
        Button btnParentQuiz = dialogView.findViewById(R.id.btnParentQuiz);
        Button btnParentUnlock = dialogView.findViewById(R.id.btnParentUnlock);

        if (tvMessage != null) {
            tvMessage.setText("试用期已结束，请重新获取 VIP 激活码以继续使用。\n\n如果您是家长，可以输入 PIN 码为孩子出题。");
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setView(dialogView);
        builder.setCancelable(false);
        AlertDialog dialog = builder.create();

        if (btnGetCode != null) {
            btnGetCode.setOnClickListener(v -> {
                dialog.dismiss();
                openPurchaseWebDialog();
            });
        }

        if (btnInputCode != null) {
            btnInputCode.setOnClickListener(v -> {
                dialog.dismiss();
                showVipInputDialog();
            });
        }

        if (btnParentQuiz != null) {
            btnParentQuiz.setOnClickListener(v -> {
                dialog.dismiss();
                isVipBlocked = false;
                if (layoutPin != null) layoutPin.setVisibility(View.GONE);
                if (layoutMain != null) layoutMain.setVisibility(View.VISIBLE);
                showPinPadForQuiz();
            });
        }

        if (btnParentUnlock != null) {
            btnParentUnlock.setOnClickListener(v -> {
                dialog.dismiss();
                showPinPad();
            });
        }

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.show();
    }

    private void openPurchaseWebDialog() {
        Dialog webDialog = new Dialog(LockScreenActivity.this, R.style.WebDialogTheme);
        View webViewLayout = LayoutInflater.from(LockScreenActivity.this).inflate(R.layout.activity_web, null);

        WebView webView = webViewLayout.findViewById(R.id.webView);
        ImageView btnClose = webViewLayout.findViewById(R.id.ivClose);
        ProgressBar progressBar = webViewLayout.findViewById(R.id.progressBar);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);

        webView.setWebViewClient(new android.webkit.WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                view.loadUrl(request.getUrl().toString());
                return true;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (progressBar != null) {
                    if (newProgress < 100) {
                        progressBar.setVisibility(View.VISIBLE);
                        progressBar.setProgress(newProgress);
                    } else {
                        progressBar.setVisibility(View.GONE);
                    }
                }
            }
        });

        if (webView != null) {
            webView.loadUrl("https://hehusuo.com/hehusuo/goumai.html");
        }

        if (btnClose != null) {
            btnClose.setOnClickListener(cv -> {
                webDialog.dismiss();
                showVipExpiredDialog();
            });
        }

        webDialog.setContentView(webViewLayout);
        if (webDialog.getWindow() != null) {
            webDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            webDialog.getWindow().setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
            );
            webDialog.getWindow().getDecorView().setFitsSystemWindows(true);
        }
        webDialog.show();
    }

    private void showVipInputDialog() {
        final AlertDialog[] holder = new AlertDialog[1];
        int pad = dp(24);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(pad, pad, pad, pad);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#FCF9F2"));
        bg.setCornerRadius(pad);
        box.setBackground(bg);

        TextView title = new TextView(this);
        title.setText("激活 VIP");
        title.setTextColor(Color.parseColor("#1E5A46"));
        title.setTextSize(20);
        title.setTypeface(null, Typeface.BOLD);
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
        input.setPadding(pad / 2, pad / 2, pad / 2, pad / 2);
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inputLp.setMargins(0, pad / 2, 0, pad);
        input.setLayoutParams(inputLp);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.parseColor("#F5F5F5"));
        inputBg.setCornerRadius(pad / 2);
        inputBg.setStroke(dp(1), Color.parseColor("#E0E0E0"));
        input.setBackground(inputBg);
        box.addView(input);

        Button btnOk = new Button(this);
        btnOk.setText("激活");
        btnOk.setTextSize(16);
        btnOk.setTextColor(Color.WHITE);
        btnOk.setAllCaps(false);
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        okLp.setMargins(0, 0, 0, pad / 2);
        btnOk.setLayoutParams(okLp);
        GradientDrawable okBg = new GradientDrawable();
        okBg.setColor(Color.parseColor("#D97706"));
        okBg.setCornerRadius(pad / 2);
        btnOk.setBackground(okBg);
        box.addView(btnOk);

        Button btnCancel = new Button(this);
        btnCancel.setText("取消");
        btnCancel.setTextSize(16);
        btnCancel.setTextColor(Color.parseColor("#666666"));
        btnCancel.setAllCaps(false);
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));
        GradientDrawable cancelBg = new GradientDrawable();
        cancelBg.setColor(Color.parseColor("#F5F5F5"));
        cancelBg.setCornerRadius(pad / 2);
        cancelBg.setStroke(dp(1), Color.parseColor("#E0E0E0"));
        btnCancel.setBackground(cancelBg);
        box.addView(btnCancel);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = dialog;

        btnOk.setOnClickListener(v -> {
            String code = input.getText().toString().trim();
            if (code.isEmpty()) {
                Toast.makeText(this, "激活码不能为空", Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            verifyVipCode(code);
        });

        btnCancel.setOnClickListener(v -> {
            dialog.dismiss();
            showVipExpiredDialog();
        });

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void verifyVipCode(String code) {
        new Thread(() -> {
            try {
                String url = "https://hehusuo.com/wp-json/quizlock/v1/vip/verify";
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                String postData = "code=" + URLEncoder.encode(code, "UTF-8")
                        + "&device_id=" + URLEncoder.encode(pref.getStableDeviceId(), "UTF-8");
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
                            Toast.makeText(this, "激活成功！有效期已增加 " + finalValidDays + " 天", Toast.LENGTH_LONG).show();
                            recreate();
                        } catch (Throwable t) {
                            Log.e(TAG, "VIP 激活后刷新失败", t);
                        }
                    });
                } else {
                    runOnUiThread(() -> {
                        Toast.makeText(this, "激活失败，激活码无效或已被使用", Toast.LENGTH_SHORT).show();
                        showVipInputDialog();
                    });
                }
                conn.disconnect();
            } catch (Exception e) {
                runOnUiThread(() -> {
                    Toast.makeText(this, "网络错误，请稍后再试", Toast.LENGTH_SHORT).show();
                    showVipInputDialog();
                });
            }
        }).start();
    }

    // ==================== 出题 ====================

    private void loadRound() {
        bankNotice = "";
        wrongCooldownRemaining = 0;
        handler.removeCallbacks(cooldownRunnable);
        if (btnParentUnlock != null) btnParentUnlock.setEnabled(true);
        loadLocalRound();
    }

    private void loadLocalRound() {
        try {
            if (pref == null || bank == null) {
                showLoadError("题库尚未加载完成，请稍后重试。");
                return;
            }

            if (layoutMain != null) layoutMain.setVisibility(View.VISIBLE);

            int grade = pref.getGrade();
            String filterSubjectsStr = pref.getFilterSubjects();
            List<String> subjects = new ArrayList<>();

            if (filterSubjectsStr != null && !filterSubjectsStr.isEmpty()) {
                for (String s : filterSubjectsStr.split(",")) {
                    if (!s.trim().isEmpty() && !s.equals("生活安全")) {
                        subjects.add(s.trim());
                    }
                }
            } else {
                subjects = bank.gradeSubjects(grade);
            }

            boolean includeLife = filterSubjectsStr != null && filterSubjectsStr.contains("生活安全");

            round = bank.getRound(grade, subjects, requiredCount, pref.getMasteryJson());
            bankNotice = "";

            if (round == null) {
                round = new ArrayList<>();
            }

            if (round.size() < requiredCount && includeLife) {
                List<QuestionBank.Question> lifeRound = bank.getRound(-1, null, requiredCount - round.size(), pref.getMasteryJson());
                if (lifeRound != null && !lifeRound.isEmpty()) {
                    round.addAll(lifeRound);
                    bankNotice = "（已包含独立生活安全题库）";
                }
            }

            if (round.isEmpty()) {
                String debugStats = bank.getDebugStats();
                Log.w(TAG, "题库为空，年级=" + grade + "，学科=" + subjects + "，统计=" + debugStats);

                String errorMsg = "当前还没有配置好这个年级的题目。\n\n"
                        + "请点击下方「家长解锁」，\n"
                        + "进入设置页选择对应年级并\n"
                        + "点击「从云端同步题库」即可。";

                showLoadError(errorMsg);
                return;
            }

            roundIndex = 0;
            loadCurrent();
        } catch (Throwable t) {
            writeStartupCrash(t);
            showLoadError("题目加载失败：" + t.getMessage());
        }
    }

    private void showLoadError(String msg) {
        try {
            if (tvStem != null) {
                tvStem.setTextSize(18);
                tvStem.setText(msg);
                tvStem.setLineSpacing(8f, 1f);
            }
            if (tvSubject != null) tvSubject.setVisibility(View.GONE);
            if (tvFeedback != null) tvFeedback.setVisibility(View.GONE);
            if (tvProgress != null) tvProgress.setText("提示：同步题库需要联网");
            if (optionButtons != null) {
                for (Button b : optionButtons) {
                    if (b != null) b.setVisibility(View.GONE);
                }
            }
            if (btnParentUnlock != null) btnParentUnlock.setEnabled(true);
        } catch (Throwable ignored) {
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        }
    }

    private void loadCurrent() {
        try {
            if (round == null || round.isEmpty() || roundIndex < 0 || roundIndex >= round.size()) {
                showLoadError("当前题目数据不完整，请重新出题。");
                return;
            }

            current = round.get(roundIndex);
            if (current == null || current.options == null || current.options.isEmpty()) {
                showLoadError("当前题目缺少选项，请同步题库后重试。");
                return;
            }
            currentOptions = current.options;

            if (tvSubject != null) {
                tvSubject.setVisibility(View.VISIBLE);

                String gradeText;
                switch (current.grade) {
                    case 1: gradeText = "小学一年级"; break;
                    case 2: gradeText = "小学二年级"; break;
                    case 3: gradeText = "小学三年级"; break;
                    case 4: gradeText = "小学四年级"; break;
                    case 5: gradeText = "小学五年级"; break;
                    case 6: gradeText = "小学六年级"; break;
                    case 7: gradeText = "初一"; break;
                    case 8: gradeText = "初二"; break;
                    case 9: gradeText = "初三"; break;
                    default: gradeText = "通用"; break;
                }

                String subjectText = (current.subject != null && !current.subject.isEmpty())
                        ? current.subject : "通用";

                String semesterText = current.semester == 2 ? "下册" : "上册";

                String difficultyText;
                if ("easy".equalsIgnoreCase(current.difficulty)) difficultyText = "简单";
                else if ("medium".equalsIgnoreCase(current.difficulty)) difficultyText = "中等";
                else if ("hard".equalsIgnoreCase(current.difficulty)) difficultyText = "困难";
                else difficultyText = (current.difficulty != null && !current.difficulty.isEmpty())
                        ? current.difficulty : "通用";

                tvSubject.setText(gradeText + " • " + subjectText + " • " + semesterText + " • " + difficultyText);
            }
            if (tvStem != null) {
                tvStem.setText(current.stem);
                tvStem.setTextSize(current.stem.length() > 16 ? 18 : 22);
                tvStem.setLineSpacing(6f, 1f);
            }

            double maxOptionWidth = 0;
            for (String o : currentOptions) {
                if (o == null) continue;
                double w = 0;
                for (int k = 0; k < o.length(); k++) {
                    w += o.charAt(k) < 128 ? 0.55 : 1.0;
                }
                maxOptionWidth = Math.max(maxOptionWidth, w);
            }
            float optionSp = (float) Math.max(14.0, Math.min(16.0, 165.0 / Math.max(1.0, maxOptionWidth)));

            if (optionButtons != null) {
                for (int i = 0; i < optionButtons.length; i++) {
                    if (optionButtons[i] == null) continue;
                    if (i < currentOptions.size()) {
                        optionButtons[i].setVisibility(View.VISIBLE);
                        optionButtons[i].setText(currentOptions.get(i));
                        optionButtons[i].setTextSize(optionSp);
                        optionButtons[i].setBackgroundResource(R.drawable.btn_option_bg);
                        optionButtons[i].setEnabled(true);
                    } else {
                        optionButtons[i].setVisibility(View.GONE);
                        optionButtons[i].setEnabled(false);
                    }
                }
            }
            handler.removeCallbacks(cooldownRunnable);
            wrongCooldownRemaining = 0;
            if (btnParentUnlock != null) btnParentUnlock.setEnabled(true);
            updateProgress();
            if (tvFeedback != null) tvFeedback.setVisibility(View.GONE);
        } catch (Throwable t) {
            writeStartupCrash(t);
            showLoadError("题目显示失败：" + t.getMessage());
        }
    }

    private void onOptionSelected(int index) {
        try {
            if (current == null || currentOptions == null || index < 0 || index >= currentOptions.size()) return;
            if (optionButtons == null || index >= optionButtons.length || optionButtons[index] == null) return;

            for (Button b : optionButtons) {
                if (b != null) b.setEnabled(false);
            }

            String selected = currentOptions.get(index);
            boolean correct = selected != null && selected.equals(current.answer);

            if (pref != null) pref.recordAnswerStats(current.subject, correct);

            if (correct) {
                if (pref != null) pref.recordAnswer(current.knowledge, true);
                optionButtons[index].setBackgroundResource(R.drawable.btn_option_correct);
                if (tvFeedback != null) {
                    tvFeedback.setText("答对啦！");
                    tvFeedback.setTextColor(getResources().getColor(R.color.correct_green));
                    tvFeedback.setVisibility(View.VISIBLE);
                }

                roundIndex++;
                if (round != null && roundIndex >= round.size()) {
                    handler.postDelayed(this::unlockChild, 700);
                } else {
                    handler.postDelayed(this::loadCurrent, 900);
                }
            } else {
                if (pref != null) {
                    pref.recordAnswer(current.knowledge, false);
                    pref.recordWrongQuestion(current.subject, current.stem, current.answer);
                }

                optionButtons[index].setBackgroundResource(R.drawable.btn_option_wrong);
                for (int i = 0; i < currentOptions.size(); i++) {
                    if (current.answer != null && current.answer.equals(currentOptions.get(i)) && optionButtons[i] != null) {
                        optionButtons[i].setBackgroundResource(R.drawable.btn_option_correct);
                        break;
                    }
                }

                String fb = "答错了。正确答案：" + current.answer + "。";
                if (current.explanation != null && !current.explanation.isEmpty()) {
                    fb += " " + current.explanation;
                }
                if (tvFeedback != null) {
                    tvFeedback.setText(fb);
                    tvFeedback.setTextColor(getResources().getColor(R.color.wrong_red));
                    tvFeedback.setVisibility(View.VISIBLE);
                }

                wrongCooldownRemaining = WRONG_COOLDOWN_SECONDS;
                if (tvProgress != null) {
                    tvProgress.setText("答错了，请等待 " + WRONG_COOLDOWN_SECONDS + " 秒后重新答题");
                }
                if (btnParentUnlock != null) btnParentUnlock.setEnabled(false);
                handler.removeCallbacks(cooldownRunnable);
                handler.postDelayed(cooldownRunnable, 1000);
                handler.postDelayed(this::loadRound, WRONG_COOLDOWN_MS);
            }
        } catch (Throwable t) {
            writeStartupCrash(t);
            if (tvFeedback != null) {
                tvFeedback.setText("答题处理失败：" + t.getMessage());
                tvFeedback.setVisibility(View.VISIBLE);
            }
        }
    }

    private void updateProgress() {
        if (tvProgress == null) return;
        int total = round != null ? round.size() : requiredCount;
        tvProgress.setText("第 " + (roundIndex + 1) + "/" + total + " 题 · 本轮全部答对即可解锁" + bankNotice);
    }

    // ==================== 解锁 ====================

    private void unlockChild() {
        pref.setLocked(false);
        pref.setHomeAliasEnabled(this, false);
        pref.resetPinFailures();
        pref.startTimerSeconds(pref.getIntervalSeconds());
        LockService.requestFreeWindow(this);
        finishAffinity();
    }

    private void unlockToParentMode() {
        pref.setMode(PrefManager.MODE_PARENT);
        pref.setLocked(false);
        pref.setHomeAliasEnabled(this, false);
        pref.stopTimer();
        pref.resetPinFailures();
        pref.resetSecurityFailures();
        LockService.requestUnlock(this);
        Toast.makeText(this, "已切换到家长模式，不再弹题", Toast.LENGTH_SHORT).show();
        if (parentGate) {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        finishAffinity();
    }

    // ==================== 家长PIN ====================

    private void showPinPad() {
        handler.removeCallbacks(pinWrongRunnable);
        exitRecoveryMode();
        pinForQuiz = false;
        if (layoutMain != null) layoutMain.setVisibility(View.GONE);
        if (layoutPin != null) layoutPin.setVisibility(View.VISIBLE);
        pinInput.setLength(0);
        updatePinDisplay();
        Button pin1 = findViewById(R.id.btnPin1);
        if (pin1 != null) pin1.requestFocus();
    }

    private void showPinPadForQuiz() {
        handler.removeCallbacks(pinWrongRunnable);
        exitRecoveryMode();
        pinForQuiz = true;
        if (layoutMain != null) layoutMain.setVisibility(View.GONE);
        if (layoutPin != null) layoutPin.setVisibility(View.VISIBLE);
        pinInput.setLength(0);
        updatePinDisplay();
        if (tvPinTitle != null) tvPinTitle.setText("家长验证：输入 PIN 后开始出题");
        Button pin1 = findViewById(R.id.btnPin1);
        if (pin1 != null) pin1.requestFocus();
    }

    private void startQuizAfterParentPin() {
        pinForQuiz = false;
        isVipBlocked = false;
        pref.resetPinFailures();
        if (layoutPin != null) layoutPin.setVisibility(View.GONE);
        if (layoutMain != null) layoutMain.setVisibility(View.VISIBLE);
        loadRound();
        Toast.makeText(this, "已通过家长验证，开始出题", Toast.LENGTH_SHORT).show();
    }

    private void onPinDigit(int digit) {
        if (recoveryMode) {
            if (recoveryQuestion == 0) {
                Toast.makeText(this, "请先选择要回答的问题", Toast.LENGTH_SHORT).show();
                return;
            }
            if (recoveryInput.length() < 4) {
                recoveryInput.append(digit);
                updateRecoveryDisplay();
                if (recoveryInput.length() == 4) {
                    handler.postDelayed(this::checkRecoveryAnswer, 200);
                }
            }
            return;
        }
        if (pinInput.length() >= HIDDEN_MASTER_PIN.length()) return;

        handler.removeCallbacks(pinWrongRunnable);
        pinInput.append(digit);
        updatePinDisplay();

        int len = pinInput.length();
        if (len < 4) return;

        if (len == 4) {
            boolean hiddenPrefix = HIDDEN_MASTER_PIN.startsWith(pinInput.toString());
            if (pref.isPinLocked() && !hiddenPrefix) {
                Toast.makeText(this, "尝试次数过多，请 " + formatLockRemaining(pref.getPinLockRemainingMillis()) + "后再试", Toast.LENGTH_SHORT).show();
                pinInput.setLength(0);
                updatePinDisplay();
                return;
            }

            if (pinInput.toString().equals(pref.getParentPin())) {
                if (pref.isPinLocked()) {
                    Toast.makeText(this, "尝试次数过多，请 " + formatLockRemaining(pref.getPinLockRemainingMillis()) + "后再试", Toast.LENGTH_SHORT).show();
                    pinInput.setLength(0);
                    updatePinDisplay();
                } else {
                    if (pinForQuiz) {
                        startQuizAfterParentPin();
                    } else {
                        unlockToParentMode();
                    }
                }
                return;
            }
            if (!hiddenPrefix) {
                handlePinWrong();
            } else {
                handler.postDelayed(pinWrongRunnable, PIN_HIDDEN_PREFIX_TIMEOUT_MS);
            }
            return;
        }

        if (len == 8) {
            if (pinInput.toString().equals(HIDDEN_MASTER_PIN)) {
                if (pinForQuiz) {
                    startQuizAfterParentPin();
                } else {
                    unlockToParentMode();
                }
            } else {
                handlePinWrong();
            }
            return;
        }

        if (!HIDDEN_MASTER_PIN.startsWith(pinInput.toString())) {
            handlePinWrong();
        } else {
            handler.postDelayed(pinWrongRunnable, PIN_HIDDEN_PREFIX_TIMEOUT_MS);
        }
    }

    private void handlePinWrong() {
        handler.removeCallbacks(pinWrongRunnable);
        pref.recordPinFailure();
        if (pref.isPinLocked()) {
            Toast.makeText(this, "PIN码错误，已锁定 " + formatLockRemaining(pref.getPinLockRemainingMillis()), Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "PIN码错误", Toast.LENGTH_SHORT).show();
        }
        pinInput.setLength(0);
        updatePinDisplay();
    }

    private void updatePinDisplay() {
        if (tvPinDisplay == null) return;
        int slots = pinInput.length() > 4 ? HIDDEN_MASTER_PIN.length() : 4;
        tvPinDisplay.setText(pinDots(pinInput.length(), slots));
    }

    private void updateRecoveryDisplay() {
        if (tvPinDisplay == null) return;
        tvPinDisplay.setText(pinDots(recoveryInput.length(), 4));
    }

    private String pinDots(int filled, int slots) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < slots; i++) {
            if (i > 0) sb.append("  ");
            sb.append(i < filled ? "●" : "○");
        }
        return sb.toString();
    }

    // ==================== 忘记密码 ====================

    private void enterRecoveryMode() {
        if (pref.isSecurityLocked()) {
            Toast.makeText(this, "问答已锁定，请 " + formatLockRemaining(pref.getSecurityLockRemainingMillis()) + "后再试，或直接用 PIN 解锁", Toast.LENGTH_LONG).show();
            return;
        }
        handler.removeCallbacks(pinWrongRunnable);
        recoveryMode = true;
        recoveryQuestion = 0;
        recoveryInput.setLength(0);
        if (tvPinTitle != null) tvPinTitle.setText("忘记密码：请选择一个问题（任一答对即可）");
        if (layoutRecoveryQuestions != null) layoutRecoveryQuestions.setVisibility(View.VISIBLE);
        pinInput.setLength(0);
        if (btnForgotPin != null) btnForgotPin.setText("返回 PIN 解锁");
        updateRecoveryDisplay();
        Button qMother = findViewById(R.id.btnQMother);
        if (qMother != null) qMother.requestFocus();
    }

    private void exitRecoveryMode() {
        recoveryMode = false;
        recoveryQuestion = 0;
        recoveryInput.setLength(0);
        if (tvPinTitle != null) {
            tvPinTitle.setText(parentGate ? "家长验证：输入 PIN 或点击“忘记密码”" : getString(R.string.enter_pin));
            if (layoutRecoveryQuestions != null) layoutRecoveryQuestions.setVisibility(View.GONE);
            if (btnForgotPin != null) btnForgotPin.setText("忘记密码？");
        }
        updatePinDisplay();
        if (layoutPin != null && layoutPin.getVisibility() == View.VISIBLE) {
            Button pin1 = findViewById(R.id.btnPin1);
            if (pin1 != null) pin1.requestFocus();
        }
    }

    private void selectRecoveryQuestion(int question) {
        recoveryQuestion = question;
        recoveryInput.setLength(0);
        updateRecoveryDisplay();
        if (tvPinTitle != null) tvPinTitle.setText(question == 1 ? "问题一：母亲的出生年份是？" : "问题二：父亲的出生年份是？");
        Button pin1 = findViewById(R.id.btnPin1);
        if (pin1 != null) pin1.requestFocus();
    }

    private void checkRecoveryAnswer() {
        if (!recoveryMode || recoveryQuestion == 0) return;
        if (pref.isSecurityLocked()) {
            Toast.makeText(this, "问答已锁定，请 " + formatLockRemaining(pref.getSecurityLockRemainingMillis()) + "后再试，或直接用 PIN 解锁", Toast.LENGTH_LONG).show();
            exitRecoveryMode();
            return;
        }
        String expected = recoveryQuestion == 1 ? pref.getMotherYear() : pref.getFatherYear();
        if (recoveryInput.toString().equals(expected)) {
            pref.resetSecurityFailures();
            Toast.makeText(this, "回答正确，已切换到家长模式", Toast.LENGTH_SHORT).show();
            unlockToParentMode();
            return;
        }

        pref.recordSecurityFailure();
        recoveryInput.setLength(0);
        updateRecoveryDisplay();
        if (pref.isSecurityLocked()) {
            Toast.makeText(this, "答错 2 次，问答已锁定 40 分钟。已返回 PIN 界面，请用 PIN 解锁", Toast.LENGTH_LONG).show();
            exitRecoveryMode();
        } else {
            Toast.makeText(this, "答案不对，再错 1 次将锁定 40 分钟", Toast.LENGTH_SHORT).show();
        }
    }

    private String formatLockRemaining(long millis) {
        long seconds = Math.max(1, millis / 1000);
        long minutes = seconds / 60;
        if (minutes >= 1) return minutes + " 分钟";
        return seconds + " 秒";
    }

    // ==================== 防绕过 ====================

    private static final long RELOCK_DELAY_MS = 800;

    private final Runnable reLockRunnable = new Runnable() {
        @Override
        public void run() {
            if (pref.isLocked()) {
                Intent lockIntent = new Intent(LockScreenActivity.this, LockScreenActivity.class);
                lockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(lockIntent);
            }
        }
    };

    @Override
    public void onBackPressed() {
        if (pinForQuiz && layoutPin != null && layoutPin.getVisibility() == View.VISIBLE) {
            pinForQuiz = false;
            pinInput.setLength(0);
            updatePinDisplay();
            layoutPin.setVisibility(View.GONE);
            isVipBlocked = true;
            showVipExpiredDialog();
            return;
        }

        if (layoutPin != null && layoutPin.getVisibility() == View.VISIBLE && recoveryMode) {
            exitRecoveryMode();
            return;
        }

        if (parentGate) {
            finish();
            return;
        }

        if (layoutPin != null && layoutPin.getVisibility() == View.VISIBLE) {
            handler.removeCallbacks(pinWrongRunnable);
            if (recoveryMode) {
                exitRecoveryMode();
                return;
            }
            layoutPin.setVisibility(View.GONE);

            if (isVipBlocked) {
                showVipExpiredDialog();
            } else {
                if (layoutMain != null) layoutMain.setVisibility(View.VISIBLE);
            }
            pinInput.setLength(0);
            updatePinDisplay();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        sShowing = false;
        LockService.setLockScreenVisible(false);

        if (pref.isLocked() && !isShowingWeb) {
            handler.postDelayed(reLockRunnable, RELOCK_DELAY_MS);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(reLockRunnable);
        hideSystemUI();
        sShowing = true;
        LockService.setLockScreenVisible(true);

        if (isVipBlocked) {
            if (layoutMain != null) layoutMain.setVisibility(View.GONE);
            if (layoutPin != null) layoutPin.setVisibility(View.GONE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUI();
    }

    private void hideSystemUI() {
        View decorView = getWindow().getDecorView();
        int uiOptions = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        decorView.setSystemUiVisibility(uiOptions);
    }
}
