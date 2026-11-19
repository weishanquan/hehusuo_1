package com.steamaple.greenbirdkidslock;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class QuestionBank {

    private static final String TAG = "QuestionBank";
    private static final int CONNECT_TIMEOUT_MS = 4000;
    private static final int READ_TIMEOUT_MS = 6000;

    // ================= 配置你的 WordPress 地址 =================
    // 注意：如果你传的不是 https，如果是局域网，请确认 usesCleartextTraffic 开启
    private static final String WP_BASE_URL = "https://biduncle.com/";
    // 如果你不需要 Token 鉴权，传空字符串即可；如果需要，请在这里填 "Bearer xxxx"
    private static final String WP_TOKEN = ""; 
    // ==========================================================

    private static final List<String> PRIMARY_SUBJECTS = Arrays.asList("语文", "数学", "英语");
    private static final List<String> JUNIOR_G7 = Arrays.asList(
            "语文", "数学", "英语", "历史", "地理", "生物", "道德与法治");
    private static final List<String> JUNIOR_G8 = Arrays.asList(
            "语文", "数学", "英语", "历史", "地理", "生物", "物理", "道德与法治");
    private static final List<String> JUNIOR_G9 = Arrays.asList(
            "语文", "数学", "英语", "历史", "物理", "化学", "道德与法治");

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

    // ==================== 离线：assets ====================
    public static QuestionBank loadFromAssets(Context context) {
        QuestionBank bank = new QuestionBank();
        try {
            InputStream is = context.getAssets().open("questions.json");
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            bank.parse(sb.toString());
        } catch (Exception e) {
            Log.e(TAG, "load assets failed", e);
        }
        return bank;
    }

    private void parse(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONArray arr = root.getJSONArray("questions");
        for (int i = 0; i < arr.length(); i++) {
            all.add(parseQuestion(arr.getJSONObject(i)));
        }
    }

    // 从 WordPress 的 JSON 解析单道题目
    private static Question parseWpQuestion(JSONObject o) throws Exception {
        Question q = new Question();
        q.id = o.optString("id");
        q.subject = o.optString("category", "综合");
        q.grade = 0; // WordPress 题目可能没有年级，设为0
        q.stem = o.optString("question");
        
        JSONArray opts = o.optJSONArray("options");
        if (opts != null) {
            for (int j = 0; j < opts.length(); j++) q.options.add(opts.getString(j));
        }
        // WordPress 接口默认不下发 answer，因为它是通过提交接口来判分的
        // 但 kidslock 需要本地判断对错，所以我们在本地 Mock 一下答案，或者把判断逻辑交给服务器
        // 这里的妥协：我们直接把这个题目返回，并在 LockScreenActivity 里做特殊处理
        q.answer = ""; 
        return q;
    }

    private static Question parseQuestion(JSONObject o) throws Exception {
        Question q = new Question();
        q.id = o.optString("id");
        q.subject = o.optString("subject");
        q.grade = o.optInt("grade");
        q.edition = o.optString("edition");
        q.unit = o.optString("unit");
        q.knowledge = o.optString("knowledge");
        q.type = o.optString("type");
        q.stem = o.optString("stem");
        q.answer = o.optString("answer");
        q.explanation = o.optString("explanation");
        JSONArray opts = o.optJSONArray("options");
        if (opts != null) {
            for (int j = 0; j < opts.length(); j++) q.options.add(opts.getString(j));
        }
        return q;
    }

    // ==================== 在线：WordPress ====================
    
    // 从 WordPress 拉取一道随机题目
    private static Question fetchSingleFromWp() {
        HttpURLConnection conn = null;
        try {
            String url = WP_BASE_URL + "wp-json/quizlock/v1/questions/random";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            if (!WP_TOKEN.isEmpty()) {
                conn.setRequestProperty("Authorization", WP_TOKEN);
            }
            int code = conn.getResponseCode();
            if (code != 200) {
                Log.w(TAG, "fetchWp HTTP " + code);
                return null;
            }
            String body = readAll(conn.getInputStream());
            JSONObject root = new JSONObject(body);
            return parseWpQuestion(root);
        } catch (Exception e) {
            Log.w(TAG, "fetchSingleFromWp failed: " + e.getMessage());
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    // 拉取一轮题目：如果在线可用，循环请求 count 次；失败则返回 null
    public static List<Question> fetchRoundFromServer(String baseUrl, String childId,
                                                      int grade, String edition, int count) {
        List<Question> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Question q = fetchSingleFromWp();
            if (q == null || q.options.isEmpty()) {
                return null; // 只要有一道拉取失败，直接回退离线题库
            }
            out.add(q);
        }
        return out;
    }

    /**
     * 回传答题结果到 WordPress。
     * 由于我们的题库没有做掌握度算法，这里只需把答对的题目 ID 发过去。
     * resultsJson 形如 [{"id":"1","correct":true}]
     */
    public static void submitResults(String baseUrl, String childId, String resultsJson) {
        HttpURLConnection conn = null;
        try {
            // 此处调用我们之前写的提交答案接口
            String url = WP_BASE_URL + "wp-json/quizlock/v1/questions/submit";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            if (!WP_TOKEN.isEmpty()) {
                conn.setRequestProperty("Authorization", WP_TOKEN);
            }

            // 解析 kidslock 传过来的结果
            JSONArray arr = new JSONArray(resultsJson);
            if (arr.length() > 0) {
                JSONObject first = arr.getJSONObject(0);
                String qId = first.optString("id");
                boolean correct = first.optBoolean("correct");
                String userAnswer = first.optString("user_answer", "");

                JSONObject body = new JSONObject();
                body.put("question_id", qId);
                body.put("answer", userAnswer); // 注意：WordPress 是根据文本匹配的
                
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = conn.getResponseCode();
                Log.d(TAG, "submit Wp code: " + code);
            }
        } catch (Exception e) {
            Log.w(TAG, "submitResults failed: " + e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readAll(InputStream is) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        return sb.toString();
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
            if (q.grade != grade) continue;
            if (subjects != null && !subjects.contains(q.subject)) continue;
            out.add(q);
        }
        return out;
    }

    public List<Question> getRound(int grade, List<String> subjects, int count, String masteryJson) {
        List<Question> pool = filter(grade, subjects);
        if (pool.isEmpty()) return new ArrayList<>();
        JSONObject mastery = new JSONObject();
        try {
            if (masteryJson != null) mastery = new JSONObject(masteryJson);
        } catch (Exception ignore) {}

        List<Question> picked = new ArrayList<>();
        List<Question> working = new ArrayList<>(pool);
        for (int n = 0; n < count && !working.isEmpty(); n++) {
            double totalW = 0;
            double[] weights = new double[working.size()];
            for (int i = 0; i < working.size(); i++) {
                Question q = working.get(i);
                double m = mastery.optDouble(q.knowledge, 0.5);
                double w = Math.max(0.05, 1.0 - m);
                weights[i] = w;
                totalW += w;
            }
            double r = random.nextDouble() * totalW;
            int idx = working.size() - 1;
            for (int i = 0; i < weights.length; i++) {
                r -= weights[i];
                if (r <= 0) { idx = i; break; }
            }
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
            int diff = Math.abs(q.grade - grade);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = q.grade;
            }
        }
        return best;
    }
}
