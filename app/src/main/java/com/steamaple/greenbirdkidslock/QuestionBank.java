package com.steamaple.greenbirdkidslock;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class QuestionBank {

    private static final String TAG = "QuestionBank";

    private static final List<String> PRIMARY_SUBJECTS = Arrays.asList("语文", "数学", "英语", "家长趣味");
    private static final List<String> JUNIOR_G7 = Arrays.asList(
            "语文", "数学", "英语", "历史", "地理", "生物", "道德与法治", "家长趣味");
    private static final List<String> JUNIOR_G8 = Arrays.asList(
            "语文", "数学", "英语", "历史", "地理", "生物", "物理", "道德与法治", "家长趣味");
    private static final List<String> JUNIOR_G9 = Arrays.asList(
            "语文", "数学", "英语", "历史", "物理", "化学", "道德与法治", "家长趣味");

    public static class Question {
        public String id;
        public String subject;
        public int grade;
        public String edition;
        public String unit;
        public String knowledge;
        public String type;
        public String stem;
        public List<String> options = new ArrayList<>();
        public String answer;
        public String explanation;
    }

    private final List<Question> all = new ArrayList<>();
    private final Random random = new Random();

    // ==================== 离线：优先读取缓存 ====================
    public static QuestionBank loadFromAssets(Context context) {
        QuestionBank bank = new QuestionBank();
        try {
            String jsonToLoad = "";
            // 1. 优先尝试读取家长从云端同步下来的缓存题库
            File cacheFile = new File(context.getFilesDir(), "questions_cache.json");
            if (cacheFile.exists() && cacheFile.length() > 10) {
                try (FileInputStream fis = new FileInputStream(cacheFile)) {
                    byte[] data = new byte[(int) cacheFile.length()];
                    fis.read(data);
                    jsonToLoad = new String(data, StandardCharsets.UTF_8);
                    Log.d(TAG, "Loaded from cache");
                }
            } else {
                // 2. 没有缓存，读取 Apk 内置的 assets/questions.json
                try (InputStream is = context.getAssets().open("questions.json")) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) sb.append(line);
                    }
                    jsonToLoad = sb.toString();
                    Log.d(TAG, "Loaded from assets");
                }
            }
            bank.parse(jsonToLoad);
        } catch (Exception e) {
            Log.e(TAG, "load questions failed", e);
        }
        return bank;
    }

    private void parse(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        // 兼容不同格式的数组名：items（新） 或 questions（旧）
        JSONArray arr = root.optJSONArray("items");
        if (arr == null) {
            arr = root.optJSONArray("questions");
        }
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                all.add(parseQuestion(arr.getJSONObject(i)));
            }
        }
    }

    private static Question parseQuestion(JSONObject o) throws Exception {
        Question q = new Question();
        
        // 兼容字段名
        q.id = o.optString("questionId", o.optString("id", String.valueOf(System.currentTimeMillis())));
        q.stem = o.optString("prompt", o.optString("stem", ""));
        q.explanation = o.optString("explanation", "");
        
        // 科目解析
        q.subject = o.optString("subject", "综合");
        if (q.subject.isEmpty()) q.subject = "综合";

        // 年级解析（PlanYourTV 是 "小学一年级" 这种中文字符串）
        String gradeStr = o.optString("grade", "");
        if (gradeStr.contains("一")) q.grade = 1;
        else if (gradeStr.contains("二")) q.grade = 2;
        else if (gradeStr.contains("三")) q.grade = 3;
        else if (gradeStr.contains("四")) q.grade = 4;
        else if (gradeStr.contains("五")) q.grade = 5;
        else if (gradeStr.contains("六")) q.grade = 6;
        else if (gradeStr.contains("七") || gradeStr.contains("初一")) q.grade = 7;
        else if (gradeStr.contains("八") || gradeStr.contains("初二")) q.grade = 8;
        else if (gradeStr.contains("九") || gradeStr.contains("初三")) q.grade = 9;
        // 家长题/通用题（包括你数据库里的"家长"和"通用"）统一设为 0，代表不绑定年级
        else if (gradeStr.equals("家长") || gradeStr.equals("通用")) q.grade = 0; 
        else q.grade = 1; // 默认

        q.unit = o.optString("scopeTextbook", "通用");

        // 选项解析
        JSONArray opts = o.optJSONArray("options");
        if (opts != null) {
            for (int j = 0; j < opts.length(); j++) {
                q.options.add(opts.getString(j));
            }
        }

        // 答案解析（根据 index 获取对应的选项文本）
        int answerIdx = o.optInt("answerIndex", 0);
        if (q.options.size() > answerIdx && answerIdx >= 0) {
            q.answer = q.options.get(answerIdx);
        } else {
            q.answer = o.optString("answer", ""); // 兜底兼容旧版
        }

        return q;
    }

    // ==================== 选题（离线用） ====================

    public List<String> gradeSubjects(int grade) {
        switch (grade) {
            case 7: return new ArrayList<>(JUNIOR_G7);
            case 8: return new ArrayList<>(JUNIOR_G8);
            case 9: return new ArrayList<>(JUNIOR_G9);
            default: return new ArrayList<>(PRIMARY_SUBJECTS);
        }
    }

    private List<Question> filter(int grade, List<String> subjects) {
        List<Question> out = new ArrayList<>();
        for (Question q : all) {
            // 1. 年级过滤：通用题(grade=0)不受年级限制
            if (q.grade != 0 && grade != 0 && q.grade != grade) continue;
            
            // 2. 学科过滤
            boolean matchSubject = false;
            if (subjects != null) {
                for (String s : subjects) {
                    if (q.subject.contains(s) || s.contains(q.subject)) {
                        matchSubject = true;
                        break;
                    }
                }
            } else {
                matchSubject = true;
            }

            // 如果是找通用题（grade=0），并且科目是安全类的，也算匹配
            if (!matchSubject && grade == 0) {
                if (q.subject.contains("安全") || q.subject.contains("急救") || 
                    q.subject.contains("饮食") || q.subject.contains("健康") || 
                    q.subject.contains("睡眠") || q.subject.contains("亲子") || 
                    q.subject.contains("洗晒") || q.subject.contains("收纳") || 
                    q.subject.contains("维修")) {
                    matchSubject = true;
                }
            }

            if (matchSubject) {
                out.add(q);
            }
        }
        return out;
    }

    public List<Question> getRound(int grade, List<String> subjects, int count, String masteryJson) {
        List<Question> pool = filter(grade, subjects);
        if (pool.isEmpty()) return new ArrayList<>();

        List<Question> picked = new ArrayList<>();
        List<Question> working = new ArrayList<>(pool);
        
        for (int n = 0; n < count && !working.isEmpty(); n++) {
            // 随机抽题
            int idx = random.nextInt(working.size());
            Question chosen = working.remove(idx);
            Collections.shuffle(chosen.options, random);
            picked.add(chosen);
        }
        return picked;
    }

    public int size() { return all.size(); }

    public boolean hasQuestionsForGrade(int grade) {
        return !filter(grade, null).isEmpty();
    }

    public int nearestGradeWithQuestions(int grade) {
        int best = -1;
        int bestDiff = Integer.MAX_VALUE;
        for (Question q : all) {
            if (q.grade == 0) continue; // 跳过家长题
            int diff = Math.abs(q.grade - grade);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = q.grade;
            }
        }
        return best;
    }
}
