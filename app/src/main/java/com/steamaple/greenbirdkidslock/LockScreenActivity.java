package com.steamaple.greenbirdkidslock;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class LockScreenActivity extends Activity {

    private PrefManager pref;
    private QuestionBank bank;
    private List<QuestionBank.Question> round = new ArrayList<>();
    private int currentIndex = 0;
    private int correctCount = 0;
    private String currentSubject = "";

    private TextView tvStem, tvSubject, tvProgress, tvFeedback, tvPinDisplay;
    private LinearLayout layoutMain, layoutPin, layoutRecoveryQuestions;
    private ImageView ivFullScreenGate;
    private Button[] optionButtons = new Button[4];

    // 倒计时相关
    private Handler mainHandler = new Handler(Looper.getMainLooper());
    private Handler countdownHandler = new Handler(Looper.getMainLooper());
    private int countdownSeconds = 10;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lock_screen);

        pref = new PrefManager(this);
        bank = QuestionBank.loadFromAssets(this);

        // 绑定控件
        ivFullScreenGate = findViewById(R.id.ivFullScreenGate);
        layoutMain = findViewById(R.id.layoutMain);
        layoutPin = findViewById(R.id.layoutPin);
        layoutRecoveryQuestions = findViewById(R.id.layoutRecoveryQuestions);
        tvStem = findViewById(R.id.tvStem);
        tvSubject = findViewById(R.id.tvSubject);
        tvProgress = findViewById(R.id.tvProgress);
        tvFeedback = findViewById(R.id.tvFeedback);
        tvPinDisplay = findViewById(R.id.tvPinDisplay);

        optionButtons[0] = findViewById(R.id.btnOption1);
        optionButtons[1] = findViewById(R.id.btnOption2);
        optionButtons[2] = findViewById(R.id.btnOption3);
        optionButtons[3] = findViewById(R.id.btnOption4);

        // ==========================================
        // 核心逻辑：先显示 10 秒图片，再显示答题界面
        // ==========================================
        layoutMain.setVisibility(View.GONE);
        layoutPin.setVisibility(View.GONE);
        ivFullScreenGate.setVisibility(View.VISIBLE);

        countdownHandler.post(new Runnable() {
            @Override
            public void run() {
                if (countdownSeconds > 0) {
                    countdownSeconds--;
                    countdownHandler.postDelayed(this, 1000);
                } else {
                    // 10秒到了，隐藏图片，显示答题界面并加载题目
                    ivFullScreenGate.setVisibility(View.GONE);
                    layoutMain.setVisibility(View.VISIBLE);
                    loadNewRound();
                }
            }
        });

        // 绑定选项点击事件
        for (int i = 0; i < 4; i++) {
            final int index = i;
            optionButtons[i].setOnClickListener(v -> onOptionSelected(index));
        }

        // 绑定家长解锁按钮
        findViewById(R.id.btnParentUnlock).setOnClickListener(v -> {
            layoutMain.setVisibility(View.GONE);
            layoutPin.setVisibility(View.VISIBLE);
            tvPinDisplay.setText("○  ○  ○  ○");
        });

        // 绑定键盘（为了兼容原版逻辑，这里做个简单闭环）
        findViewById(R.id.btnPinBack).setOnClickListener(v -> {
            layoutPin.setVisibility(View.GONE);
            layoutMain.setVisibility(View.VISIBLE);
        });
        
        // 如果你原版还有 PIN 码验证逻辑，请在这里保留，不要删
    }

    // 加载新的一轮题目
    private void loadNewRound() {
        int grade = pref.getGrade();
        int count = pref.getUnlockCount();
        
        // 默认使用语文、数学、英语
        List<String> subjects = new ArrayList<>();
        subjects.add("语文");
        subjects.add("数学");
        subjects.add("英语");

        round = bank.getRound(grade, subjects, count, pref.getMasteryJson());
        
        if (round == null || round.isEmpty()) {
            tvStem.setText("题库加载失败，请检查网络或联系家长");
            return;
        }

        currentIndex = 0;
        correctCount = 0;
        showCurrentQuestion();
    }

    // 显示当前题目
    private void showCurrentQuestion() {
        if (currentIndex >= round.size()) {
            // 这一轮全部答对，解锁！
            Toast.makeText(this, "全部答对，已解锁！", Toast.LENGTH_SHORT).show();
            LockService.requestFreeWindow(this);
            finish();
            return;
        }

        QuestionBank.Question q = round.get(currentIndex);
        tvStem.setText(q.stem);
        tvSubject.setText(q.subject + " · " + (q.unit == null ? "通用" : q.unit));
        tvProgress.setText("第 " + (currentIndex + 1) + "/" + round.size() + " 题 · 本论全部答对即可解锁");
        tvFeedback.setVisibility(View.GONE);

        for (int i = 0; i < 4; i++) {
            if (i < q.options.size()) {
                optionButtons[i].setVisibility(View.VISIBLE);
                optionButtons[i].setText(q.options.get(i));
                optionButtons[i].setEnabled(true);
            } else {
                optionButtons[i].setVisibility(View.GONE);
            }
        }
    }

    // 用户点击选项
    private void onOptionSelected(int index) {
        QuestionBank.Question q = round.get(currentIndex);
        String selectedText = q.options.get(index);
        
        // 本地判分（如果你的 WordPress 不传 answer，这里会永远判错）
        if (selectedText.equals(q.answer)) {
            // 答对了
            tvFeedback.setText("答对了！");
            tvFeedback.setTextColor(getResources().getColor(R.color.correct_green));
            tvFeedback.setVisibility(View.VISIBLE);
            
            for(Button b : optionButtons) b.setEnabled(false);
            
            mainHandler.postDelayed(() -> {
                currentIndex++;
                correctCount++;
                showCurrentQuestion();
            }, 1000);
        } else {
            // 答错了
            tvFeedback.setText("答错了。正确答案：" + q.answer);
            tvFeedback.setTextColor(getResources().getColor(android.R.color.holo_red_dark));
            tvFeedback.setVisibility(View.VISIBLE);
            
            for(Button b : optionButtons) b.setEnabled(false);
            for(Button b : optionButtons) b.setBackground(getResources().getDrawable(R.drawable.btn_option_bg));
            
            mainHandler.postDelayed(() -> {
                // 罚时后重新作答
                tvFeedback.setVisibility(View.GONE);
                for(Button b : optionButtons) b.setEnabled(true);
            }, 3000);
        }
    }
}
