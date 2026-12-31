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

        // 🔴 新增：学期、难度
        public int semester;        // 1=上册，2=下册
        public String difficulty;   // easy / medium / hard / 通用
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
                try {
                    JSONObject obj = arr.getJSONObject(i);
                    Question q = parseQuestion(obj);
                    if (q != null && q.options != null && q.options.size() > 0) {
                        all.add(q);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "解析第 " + i + " 题时发生错误，已跳过", e);
                }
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

        String gradeStr = o.optString("grade", "").trim();
        q.grade = 1;

        if (gradeStr.matches("\\d+")) {
            int g = Integer.parseInt(gradeStr);
            q.grade = (g >= 1 && g <= 9) ? g : 0;
        } else if (gradeStr.contains("一年级") || gradeStr.contains("小学一")) q.grade = 1;
        else if (gradeStr.contains("二年级") || gradeStr.contains("小学二")) q.grade = 2;
        else if (gradeStr.contains("三年级") || gradeStr.contains("小学三")) q.grade = 3;
        else if (gradeStr.contains("四年级") || gradeStr.contains("小学四")) q.grade = 4;
        else if (gradeStr.contains("五年级") || gradeStr.contains("小学五")) q.grade = 5;
        else if (gradeStr.contains("六年级") || gradeStr.contains("小学六")) q.grade = 6;
        else if (gradeStr.contains("初一") || gradeStr.contains("七年级") || gradeStr.contains("初中一")) q.grade = 7;
        else if (gradeStr.contains("初二") || gradeStr.contains("八年级") || gradeStr.contains("初中二")) q.grade = 8;
        else if (gradeStr.contains("初三") || gradeStr.contains("九年级") || gradeStr.contains("初中三")) q.grade = 9;
        else if (gradeStr.contains("家长") || gradeStr.contains("通用") || gradeStr.contains("全年级")) q.grade = 0;

        Log.d("QuestionBank", "解析年级字符串: '" + gradeStr + "' -> 最终数字: " + q.grade);

        q.unit = o.optString("scopeTextbook", "通用");

        // 🔴 新增：解析学期（1=上册，2=下册）
        q.semester = o.optInt("scopeSemester", 1);
        if (q.semester != 1 && q.semester != 2) q.semester = 1;

        // 🔴 新增：解析难度
        q.difficulty = o.optString("difficulty", "通用");
        if (q.difficulty.isEmpty()) q.difficulty = "通用";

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
        List<String> normalizedSubjects = new ArrayList<>();
        if (subjects != null) {
            for (String s : subjects) {
                if (s == null) continue;
                String t = s.trim();
                if (t.equals("道法") || t.equals("政治") || t.equals("品德")) {
                    normalizedSubjects.add("道德与法治");
                } else {
                    normalizedSubjects.add(t);
                }
            }
        }

        List<Question> out = new ArrayList<>();
        for (Question q : all) {
            if (grade == -1) {
                boolean isLifeSafety = q.subject.contains("安全") || q.subject.contains("急救") ||
                                       q.subject.contains("饮食") || q.subject.contains("健康") ||
                                       q.subject.contains("睡眠") || q.subject.contains("亲子") ||
                                       q.subject.contains("洗晒") || q.subject.contains("收纳") ||
                                       q.subject.contains("维修") || q.subject.equals("家长趣味");
                if (isLifeSafety) out.add(q);
                continue;
            }

            if (q.grade != 0 && q.grade != grade) {
                continue;
            }

            if (subjects != null && !normalizedSubjects.contains(q.subject)) {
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
        return -1;
    }

    public String getDebugStats() {
        if (all.isEmpty()) return "题库为空(0题)";

        java.util.Map<Integer, Integer> gradeCounts = new java.util.HashMap<>();
        java.util.Map<String, Integer> subjectCounts = new java.util.HashMap<>();

        for (Question q : all) {
            gradeCounts.put(q.grade, gradeCounts.getOrDefault(q.grade, 0) + 1);
            subjectCounts.put(q.subject, subjectCounts.getOrDefault(q.subject, 0) + 1);
        }
        return "真实年级分布: " + gradeCounts.toString() + "\n真实学科分布: " + subjectCounts.toString();
    }
}
