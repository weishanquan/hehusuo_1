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

    private static final List<String> PRIMARY_SUBJECTS = Arrays.asList("语文", "数学", "英语", "科学", "家长趣味");
    private static final List<String> JUNIOR_G7 = Arrays.asList("语文", "数学", "英语", "历史", "地理", "生物", "道德与法治", "家长趣味");
    private static final List<String> JUNIOR_G8 = Arrays.asList("语文", "数学", "英语", "历史", "地理", "生物", "物理", "道德与法治", "家长趣味");
    private static final List<String> JUNIOR_G9 = Arrays.asList("语文", "数学", "英语", "历史", "物理", "化学", "道德与法治", "家长趣味");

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

    public static QuestionBank loadFromAssets(Context context) {
        QuestionBank bank = new QuestionBank();
        try {
            String jsonToLoad = "";
            File cacheFile = new File(context.getFilesDir(), "questions_cache.json");
            if (cacheFile.exists() && cacheFile.length() > 10) {
                try (FileInputStream fis = new FileInputStream(cacheFile)) {
                    byte[] data = new byte[(int) cacheFile.length()];
                    fis.read(data);
                    jsonToLoad = new String(data, StandardCharsets.UTF_8);
                    Log.d(TAG, "Loaded from cache");
                }
            } else {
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
        
        q.id = o.optString("questionId", o.optString("id", String.valueOf(System.currentTimeMillis())));
        q.stem = o.optString("prompt", o.optString("question", o.optString("stem", "")));
        q.explanation = o.optString("explanation", "");
        
        q.subject = o.optString("subject", "语文");
        if (q.subject.isEmpty() || q.subject.equals("综合")) q.subject = "语文";

        // 年级解析：兼容各种中文字段
        // 年级解析：使用正则表达式精准抓取，杜绝“初一”被认成“一年级”
        String gradeStr = o.optString("grade", "");
        q.grade = 1; // 默认一年级

        if (gradeStr.matches(".*(一年级|1年级|小学一).*")) q.grade = 1;
        else if (gradeStr.matches(".*(二年级|2年级|小学二).*")) q.grade = 2;
        else if (gradeStr.matches(".*(三年级|3年级|小学三).*")) q.grade = 3;
        else if (gradeStr.matches(".*(四年级|4年级|小学四).*")) q.grade = 4;
        else if (gradeStr.matches(".*(五年级|5年级|小学五).*")) q.grade = 5;
        else if (gradeStr.matches(".*(六年级|6年级|小学六).*")) q.grade = 6;
        else if (gradeStr.matches(".*(初一|七年级|初中一|7年级).*")) q.grade = 7;
        else if (gradeStr.matches(".*(初二|八年级|初中二|8年级).*")) q.grade = 8;
        else if (gradeStr.matches(".*(初三|九年级|初中三|9年级).*")) q.grade = 9;
        else if (gradeStr.contains("家长") || gradeStr.contains("通用")) q.grade = 0;
        else q.grade = 1;

        q.unit = o.optString("scopeTextbook", "通用");

        // 选项解析：兼容数组和对象格式
        JSONArray optsArray = o.optJSONArray("options");
        if (optsArray != null) {
            for (int j = 0; j < optsArray.length(); j++) {
                q.options.add(optsArray.getString(j));
            }
        } else {
            JSONObject optsObject = o.optJSONObject("options");
            if (optsObject != null) {
                String[] keys = {"A", "B", "C", "D", "E", "F"};
                for (String key : keys) {
                    if (optsObject.has(key)) {
                        q.options.add(optsObject.getString(key));
                    }
                }
            }
        }

        // 答案解析：兼容字母 A/B/C 和索引 0/1/2
        String answerStr = o.optString("answer", ""); 
        int answerIdx = o.optInt("answerIndex", -1);
        
        if (answerStr.length() == 1 && q.options.size() > 0) {
            int index = answerStr.charAt(0) - 'A';
            if (index >= 0 && index < q.options.size()) {
                q.answer = q.options.get(index);
            } else {
                q.answer = answerStr; 
            }
        } else if (answerIdx >= 0 && answerIdx < q.options.size()) {
            q.answer = q.options.get(answerIdx);
        } else if (!answerStr.isEmpty()) {
            q.answer = answerStr;
        } else {
            q.answer = q.options.isEmpty() ? "" : q.options.get(0);
        }

        return q;
    }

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
            // 判断是不是生活安全题
            boolean isLifeSafety = q.subject.contains("安全") || q.subject.contains("急救") || 
                                   q.subject.contains("饮食") || q.subject.contains("健康") || 
                                   q.subject.contains("睡眠") || q.subject.contains("亲子") || 
                                   q.subject.contains("洗晒") || q.subject.contains("收纳") || 
                                   q.subject.contains("维修") || q.subject.equals("家长趣味");
            
            // 独立抽取：如果 grade 传了 -1，无视一切，只抽安全题
            if (grade == -1) { 
                if (isLifeSafety) out.add(q);
                continue;
            }
            
            // 年级过滤（通用题 grade=0 不受限制）
            if (q.grade != 0 && grade != 0 && q.grade != grade) continue;
            
            // 学科过滤
            if (subjects != null && !subjects.contains(q.subject)) {
                if (isLifeSafety) {
                    out.add(q);
                }
                continue;
            }
            out.add(q);
        }
        return out;
    }

    public List<Question> getRound(int grade, List<String> subjects, int count, String masteryJson) {
        List<Question> pool = filter(grade, subjects);
        if (pool.isEmpty()) return new ArrayList<>();

        List<Question> picked = new ArrayList<>();
        List<Question> working = new ArrayList<>(pool);
        
        for (int n = 0; n < count && !working.isEmpty(); n++) {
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
        // 🔴 核心修改：绝不再去借用其他年级的题目，直接返回 -1
        return -1;
    }
}
