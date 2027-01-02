package com.steamaple.greenbirdkidslock;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;

public class PrefManager {

    public static final String MODE_CHILD = "CHILD";
    public static final String MODE_PARENT = "PARENT";
    private static final String DEFAULT_MODE = MODE_PARENT;

    private static final String PREF_NAME = "kids_lock_prefs";
    private final SharedPreferences prefs;

    // Keys
    private static final String KEY_AUTO_START = "auto_start";
    private static final String KEY_INTERVAL_MIN = "interval_min";
    private static final String KEY_INTERVAL_SEC = "interval_sec";
    private static final String KEY_UNLOCK_COUNT = "unlock_count";
    private static final String KEY_IS_LOCKED = "is_locked";
    private static final String KEY_TIMER_ACTIVE = "timer_active";
    private static final String KEY_TIMER_END_TIME = "timer_end_time";
    private static final String KEY_PARENT_PIN = "parent_pin";
    private static final String KEY_MOTHER_YEAR = "mother_birth_year";
    private static final String KEY_FATHER_YEAR = "father_birth_year";
    private static final String KEY_PIN_FAIL_COUNT = "pin_fail_count";
    private static final String KEY_PIN_LOCK_UNTIL = "pin_lock_until";
    private static final String KEY_SECURITY_FAIL_COUNT = "security_fail_count";
    private static final String KEY_SECURITY_LOCK_UNTIL = "security_lock_until";
    private static final String KEY_MODE = "mode";
    private static final String KEY_GRADE = "grade";
    private static final String KEY_EDITION = "edition";
    private static final String KEY_MASTERY = "mastery_json";

    private static final String KEY_FILTER_GRADES = "filter_grades";
    private static final String KEY_FILTER_DIFFS = "filter_difficulties";
    private static final String KEY_FILTER_SUBJECTS = "filter_subjects";

    private static final String KEY_TOTAL_ANSWERED = "total_answered";
    private static final String KEY_TOTAL_CORRECT = "total_correct";

    // 病毒营销新增 Keys
    private static final String KEY_INVITE_CODE = "invite_code";
    private static final String KEY_INVITE_COUNT = "invite_count";
    private static final String KEY_HAS_USED_INVITE = "has_used_invite";
    private static final String KEY_DEVICE_ID = "device_id_hash";

    // 🔴 服务端试用期相关
    private static final String KEY_SERVER_TRIAL_END = "server_trial_end";   // 毫秒时间戳
    private static final String KEY_SERVER_TRIAL_DAYS = "server_trial_days"; // 服务端下发的天数
    private static final String KEY_STABLE_DEVICE_ID = "stable_device_id";   // 不随卸载变的设备指纹
    private static final String KEY_TRIAL_SYNCED_AT = "trial_synced_at";     // 上次同步时间

    // 🔴 错题本（新增）
    private static final String KEY_WRONG_QUESTIONS = "wrong_questions_json";

    private static final boolean DEFAULT_AUTO_START = true;
    private static final int DEFAULT_INTERVAL_MIN = 10;
    public static final int DEFAULT_INTERVAL_SECONDS = 10 * 60;
    // 🔴 测试用间隔应为 10 秒，不能等于默认 10 分钟
    public static final int TEST_INTERVAL_SECONDS = 10;
    private static final int DEFAULT_UNLOCK_COUNT = 3;
    private static final String DEFAULT_PARENT_PIN = "1234";
    private static final String DEFAULT_MOTHER_YEAR = "1975";
    private static final String DEFAULT_FATHER_YEAR = "1976";
    private static final int DEFAULT_GRADE = 1;
    private static final String DEFAULT_EDITION = "通用";
    private static final int MAX_PIN_FAILS = 2;
    private static final long PIN_LOCKOUT_MS = 10 * 60 * 1000L;
    private static final int MAX_SECURITY_FAILS = 2;
    private static final long SECURITY_LOCKOUT_MS = 40 * 60 * 1000L;

    // 🔴 试用期同步间隔：24 小时
    private static final long TRIAL_SYNC_INTERVAL_MS = 24L * 60 * 60 * 1000;
    // 🔴 错题本最大保留数量
    private static final int MAX_WRONG_QUESTIONS = 300;

    private Context mContext;

    public PrefManager(Context context) {
        mContext = context.getApplicationContext();
        prefs = mContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // ==================== 邀请码 / 设备编号 ====================

    public String getInviteCode() {
        String saved = prefs.getString(KEY_INVITE_CODE, "");
        if (!saved.isEmpty()) return saved;

        String deviceId = getDeviceId();
        String hash = sha256(deviceId);
        String code = hash.substring(0, 6).toUpperCase();
        prefs.edit().putString(KEY_INVITE_CODE, code).apply();
        return code;
    }

    public void setInviteCode(String code) {
    }

    public int getInviteCount() {
        return prefs.getInt(KEY_INVITE_COUNT, 0);
    }

    public void setInviteCount(int count) {
        prefs.edit().putInt(KEY_INVITE_COUNT, count).apply();
    }

    public void addInviteCount() {
        int count = getInviteCount() + 1;
        prefs.edit().putInt(KEY_INVITE_COUNT, count).apply();
    }

    public boolean hasUsedInviteCode() {
        return prefs.getBoolean(KEY_HAS_USED_INVITE, false);
    }

    public void setHasUsedInviteCode(boolean used) {
        prefs.edit().putBoolean(KEY_HAS_USED_INVITE, used).apply();
    }

    public void saveDeviceIdFromServer(String deviceId) {
    if (deviceId != null && !deviceId.isEmpty()) {
        prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply();
    }
}

public void saveInviteCodeFromServer(String inviteCode) {
    if (inviteCode != null && !inviteCode.isEmpty()) {
        prefs.edit().putString(KEY_INVITE_CODE, inviteCode).apply();
    }
}

public String getDeviceId() {
    // 旧用户：已有缓存值则继续使用，保证旧 device_id / 邀请码不变
    String id = prefs.getString(KEY_DEVICE_ID, "");
    if (!id.isEmpty()) return id;

    // 新用户：device_id 取 stable_device_id 前 16 位
    String stable = getStableDeviceId();
    id = stable.substring(0, 16);
    prefs.edit().putString(KEY_DEVICE_ID, id).apply();
    return id;
}

    public void setDeviceId(String deviceId) {}

    private void qlLog(String msg) {
        Log.d("QL_DEV", msg);
        try {
            java.io.File dir = mContext.getExternalFilesDir(null);
            if (dir == null) return;
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "ql_dev_log.txt");
            java.io.FileWriter w = new java.io.FileWriter(f, true);
            w.write(new java.util.Date() + " " + msg + "\n");
            w.close();
        } catch (Exception ignored) {}
    }

    // ==================== 稳定设备指纹 ====================

public synchronized String getStableDeviceId() {
    String cached = prefs.getString(KEY_STABLE_DEVICE_ID, "");
    if (!cached.isEmpty()) {
        qlLog("stable=cached:" + cached + " pkg=" + mContext.getPackageName());
        return cached;
    }

    String androidId = "";
    for (int i = 0; i < 3; i++) {
        androidId = Settings.Secure.getString(
                mContext.getContentResolver(), Settings.Secure.ANDROID_ID);
        qlLog("androidId(raw)=" + androidId + " try=" + (i + 1));

        if (androidId != null && !androidId.isEmpty()
                && !"9774d56d682e549c".equals(androidId)) {
            break;
        }
        try {
            Thread.sleep(200);
        } catch (InterruptedException ignored) {
        }
    }

    if (androidId == null || androidId.isEmpty()
            || "9774d56d682e549c".equals(androidId)) {
        qlLog("androidId 无法读取，暂不生成 stable_device_id");
        return "";
    }

    String raw = androidId + "|" + mContext.getPackageName() + "|ql_salt_v1";
    String id = sha256(raw).substring(0, 32);
    prefs.edit().putString(KEY_STABLE_DEVICE_ID, id).commit();

    qlLog("stable=new:" + id + " raw=" + raw);
    return id;
}

    // ==================== 服务端试用期 ====================

    public long getServerTrialEnd() {
        return prefs.getLong(KEY_SERVER_TRIAL_END, 0);
    }

    public int getServerTrialDays() {
        return prefs.getInt(KEY_SERVER_TRIAL_DAYS, 0);
    }

    public void saveServerTrial(long trialEndMillis, int trialDays) {
        prefs.edit()
                .putLong(KEY_SERVER_TRIAL_END, trialEndMillis)
                .putInt(KEY_SERVER_TRIAL_DAYS, trialDays)
                .putLong(KEY_TRIAL_SYNCED_AT, System.currentTimeMillis())
                .apply();
    }

    public boolean needSyncTrial() {
        long last = prefs.getLong(KEY_TRIAL_SYNCED_AT, 0);
        return last == 0 || (System.currentTimeMillis() - last) > TRIAL_SYNC_INTERVAL_MS;
    }

    private String sha256(final String base) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] hash = digest.digest(base.getBytes("UTF-8"));
            final StringBuilder hexString = new StringBuilder();
            for (int i = 0; i < hash.length; i++) {
                final String hex = Integer.toHexString(0xff & hash[i]);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    // ==================== 其他原有方法 ====================

    public boolean isAutoStart() { return prefs.getBoolean(KEY_AUTO_START, DEFAULT_AUTO_START); }
    public void setAutoStart(boolean enabled) { prefs.edit().putBoolean(KEY_AUTO_START, enabled).apply(); }
    public String getMode() { return prefs.getString(KEY_MODE, DEFAULT_MODE); }
    public void setMode(String mode) { prefs.edit().putString(KEY_MODE, mode).apply(); }
    public boolean isChildMode() { return MODE_CHILD.equals(getMode()); }
    public int getGrade() { return prefs.getInt(KEY_GRADE, DEFAULT_GRADE); }
    public void setGrade(int grade) { prefs.edit().putInt(KEY_GRADE, grade).apply(); }
    public String getEdition() { return prefs.getString(KEY_EDITION, DEFAULT_EDITION); }
    public void setEdition(String edition) { prefs.edit().putString(KEY_EDITION, edition).apply(); }

    public void saveFilterSettings(String grades, String difficulties, String subjects) {
        prefs.edit().putString(KEY_FILTER_GRADES, grades).putString(KEY_FILTER_DIFFS, difficulties).putString(KEY_FILTER_SUBJECTS, subjects).apply();
    }
    public String getFilterGrades() { return prefs.getString(KEY_FILTER_GRADES, "1,2,3"); }
    public String getFilterDifficulties() { return prefs.getString(KEY_FILTER_DIFFS, "easy,medium"); }
    public String getFilterSubjects() { return prefs.getString(KEY_FILTER_SUBJECTS, "语文,数学"); }

    public int getTotalAnswered() { return prefs.getInt(KEY_TOTAL_ANSWERED, 0); }
    public int getTotalCorrect() { return prefs.getInt(KEY_TOTAL_CORRECT, 0); }
    public void recordAnswerStats(String subject, boolean isCorrect) {
        int total = prefs.getInt(KEY_TOTAL_ANSWERED, 0) + 1;
        prefs.edit().putInt(KEY_TOTAL_ANSWERED, total).apply();
        if (isCorrect) {
            int correct = prefs.getInt(KEY_TOTAL_CORRECT, 0) + 1;
            prefs.edit().putInt(KEY_TOTAL_CORRECT, correct).apply();
        }
        if (subject != null && !subject.isEmpty()) {
            String keyCount = "sub_" + subject + "_count";
            String keyCorrect = "sub_" + subject + "_correct";
            int subCount = prefs.getInt(keyCount, 0) + 1;
            prefs.edit().putInt(keyCount, subCount).apply();
            if (isCorrect) {
                int subCorrect = prefs.getInt(keyCorrect, 0) + 1;
                prefs.edit().putInt(keyCorrect, subCorrect).apply();
            }
        }
    }
    public int getSubCount(String subject) { return prefs.getInt("sub_" + subject + "_count", 0); }
    public int getSubCorrect(String subject) { return prefs.getInt("sub_" + subject + "_correct", 0); }

    // ==================== 错题本 ====================

    public synchronized void recordWrongQuestion(String subject, String stem, String answer) {
        if (stem == null || stem.trim().isEmpty()) return;

        JSONArray arr = getWrongQuestionsArray();
        long now = System.currentTimeMillis();
        boolean found = false;

        try {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (stem.equals(o.optString("stem", ""))) {
                    int count = o.optInt("count", 0) + 1;
                    o.put("count", count);
                    o.put("last_wrong", now);
                    o.put("answer", answer == null ? "" : answer);
                    o.put("subject", subject == null ? "" : subject);
                    arr.put(i, o);
                    found = true;
                    break;
                }
            }

            if (!found) {
                JSONObject o = new JSONObject();
                o.put("subject", subject == null ? "" : subject);
                o.put("stem", stem);
                o.put("answer", answer == null ? "" : answer);
                o.put("count", 1);
                o.put("last_wrong", now);
                arr.put(o);
            }

            if (arr.length() > MAX_WRONG_QUESTIONS) {
                java.util.List<JSONObject> list = new java.util.ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) list.add(o);
                }
                java.util.Collections.sort(list, (a, b) -> {
                    int c = a.optInt("count", 0) - b.optInt("count", 0);
                    if (c != 0) return c;
                    return Long.compare(a.optLong("last_wrong", 0), b.optLong("last_wrong", 0));
                });
                int drop = list.size() - MAX_WRONG_QUESTIONS;
                JSONArray trimmed = new JSONArray();
                for (int i = drop; i < list.size(); i++) {
                    trimmed.put(list.get(i));
                }
                arr = trimmed;
            }
        } catch (Exception ignored) {
        }

        prefs.edit().putString(KEY_WRONG_QUESTIONS, arr.toString()).apply();
    }

    public JSONArray getWrongQuestionsArray() {
        String raw = prefs.getString(KEY_WRONG_QUESTIONS, "[]");
        try {
            return new JSONArray(raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public int getWrongQuestionDistinctCount() {
        return getWrongQuestionsArray().length();
    }

    public void clearWrongQuestions() {
        prefs.edit().putString(KEY_WRONG_QUESTIONS, "[]").apply();
    }

    public int getIntervalSeconds() {
        if (!prefs.contains(KEY_INTERVAL_SEC) && prefs.contains(KEY_INTERVAL_MIN)) {
            int oldMinutes = prefs.getInt(KEY_INTERVAL_MIN, DEFAULT_INTERVAL_MIN);
            int migrated = oldMinutes > 0 ? oldMinutes * 60 : DEFAULT_INTERVAL_SECONDS;
            prefs.edit().putInt(KEY_INTERVAL_SEC, migrated).apply();
            return migrated;
        }
        int v = prefs.getInt(KEY_INTERVAL_SEC, DEFAULT_INTERVAL_SECONDS);
        return v > 0 ? v : DEFAULT_INTERVAL_SECONDS;
    }
    public void setIntervalSeconds(int seconds) { prefs.edit().putInt(KEY_INTERVAL_SEC, seconds).apply(); }
    public int getUnlockCount() { int v = prefs.getInt(KEY_UNLOCK_COUNT, DEFAULT_UNLOCK_COUNT); return v > 0 ? v : DEFAULT_UNLOCK_COUNT; }
    public void setUnlockCount(int count) { prefs.edit().putInt(KEY_UNLOCK_COUNT, count).apply(); }
    public boolean isLocked() { return prefs.getBoolean(KEY_IS_LOCKED, false); }
    public void setLocked(boolean locked) { prefs.edit().putBoolean(KEY_IS_LOCKED, locked).apply(); }
    public boolean isTimerActive() { return prefs.getBoolean(KEY_TIMER_ACTIVE, false); }
    public void setTimerActive(boolean active) { prefs.edit().putBoolean(KEY_TIMER_ACTIVE, active).apply(); }
    public long getTimerEndTime() { return prefs.getLong(KEY_TIMER_END_TIME, 0); }
    public void setTimerEndTime(long endTime) { prefs.edit().putLong(KEY_TIMER_END_TIME, endTime).apply(); }
    public long getRemainingMillis() { long end = getTimerEndTime(); long now = System.currentTimeMillis(); return Math.max(0, end - now); }
    public String getParentPin() { return prefs.getString(KEY_PARENT_PIN, DEFAULT_PARENT_PIN); }
    public void setParentPin(String pin) { prefs.edit().putString(KEY_PARENT_PIN, pin).apply(); }
    public String getMotherYear() { return prefs.getString(KEY_MOTHER_YEAR, DEFAULT_MOTHER_YEAR); }
    public String getFatherYear() { return prefs.getString(KEY_FATHER_YEAR, DEFAULT_FATHER_YEAR); }
    public void setSecurityAnswers(String motherYear, String fatherYear) { prefs.edit().putString(KEY_MOTHER_YEAR, motherYear).putString(KEY_FATHER_YEAR, fatherYear).apply(); }
    public boolean isPinLocked() { return System.currentTimeMillis() < prefs.getLong(KEY_PIN_LOCK_UNTIL, 0); }
    public long getPinLockRemainingMillis() { long until = prefs.getLong(KEY_PIN_LOCK_UNTIL, 0); return Math.max(0, until - System.currentTimeMillis()); }
    public void recordPinFailure() {
        int fails = prefs.getInt(KEY_PIN_FAIL_COUNT, 0) + 1;
        if (fails >= MAX_PIN_FAILS) { prefs.edit().putInt(KEY_PIN_FAIL_COUNT, 0).putLong(KEY_PIN_LOCK_UNTIL, System.currentTimeMillis() + PIN_LOCKOUT_MS).apply(); } else { prefs.edit().putInt(KEY_PIN_FAIL_COUNT, fails).apply(); }
    }
    public void resetPinFailures() { prefs.edit().putInt(KEY_PIN_FAIL_COUNT, 0).putLong(KEY_PIN_LOCK_UNTIL, 0).apply(); }
    public boolean isSecurityLocked() { return System.currentTimeMillis() < prefs.getLong(KEY_SECURITY_LOCK_UNTIL, 0); }
    public long getSecurityLockRemainingMillis() { long until = prefs.getLong(KEY_SECURITY_LOCK_UNTIL, 0); return Math.max(0, until - System.currentTimeMillis()); }
    public void recordSecurityFailure() {
        int fails = prefs.getInt(KEY_SECURITY_FAIL_COUNT, 0) + 1;
        if (fails >= MAX_SECURITY_FAILS) { prefs.edit().putInt(KEY_SECURITY_FAIL_COUNT, 0).putLong(KEY_SECURITY_LOCK_UNTIL, System.currentTimeMillis() + SECURITY_LOCKOUT_MS).apply(); } else { prefs.edit().putInt(KEY_SECURITY_FAIL_COUNT, fails).apply(); }
    }
    public void resetSecurityFailures() { prefs.edit().putInt(KEY_SECURITY_FAIL_COUNT, 0).putLong(KEY_SECURITY_LOCK_UNTIL, 0).apply(); }
    public void startTimerSeconds(int seconds) { long endTime = System.currentTimeMillis() + (long) seconds * 1000; setTimerActive(true); setTimerEndTime(endTime); setLocked(false); }
    public void stopTimer() { setTimerActive(false); setTimerEndTime(0); }
    public boolean isTimerExpired() { return isTimerActive() && System.currentTimeMillis() >= getTimerEndTime(); }
    public String getMasteryJson() { return prefs.getString(KEY_MASTERY, "{}"); }

    public void recordAnswer(String knowledge, boolean correct) {
        if (knowledge == null || knowledge.isEmpty()) return;
        JSONObject m;
        try { m = new JSONObject(prefs.getString(KEY_MASTERY, "{}")); } catch (Exception e) { m = new JSONObject(); }
        double v = m.optDouble(knowledge, 0.5);
        v = correct ? Math.min(1.0, v + 0.15) : Math.max(0.0, v - 0.2);
        try { m.put(knowledge, v); } catch (Exception ignore) {}
        prefs.edit().putString(KEY_MASTERY, m.toString()).apply();
    }

/**
 * 控制桌面图标显示/隐藏
 * @param context 上下文
 * @param show true=显示桌面图标，false=隐藏桌面图标
 */
public void setHomeAliasEnabled(Context context, boolean show) {
    PackageManager pm = context.getPackageManager();
    // 只操作桌面启动别名组件，不要碰主Activity、服务、广播
    ComponentName alias = new ComponentName(
            context,
            context.getPackageName() + ".MainLauncherAlias"
    );

    int state = show
            ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;

    try {
        // 关键：加上 DONT_KILL_APP，切换图标时不杀死应用进程
        pm.setComponentEnabledSetting(alias, state, PackageManager.DONT_KILL_APP);
    } catch (Exception e) {
        e.printStackTrace();
    }
}


    // ==================== 试用期：服务端优先 + 本地兜底（已删除外部隐藏文件读写） ====================

    public long getFirstLaunchTime() {
        // 1. 服务端缓存优先（卸载重装后只要重新联网同步就会恢复）
        long serverEnd = prefs.getLong(KEY_SERVER_TRIAL_END, 0);
        int serverDays = prefs.getInt(KEY_SERVER_TRIAL_DAYS, 0);
        if (serverEnd > 0 && serverDays > 0) {
            return serverEnd - serverDays * 24L * 60 * 60 * 1000;
        }

        // 2. 本地缓存兜底
        long time = prefs.getLong("first_launch_time", 0);
        if (time > 0) return time;

        // 3. 真正的第一次安装
        time = System.currentTimeMillis();
        prefs.edit().putLong("first_launch_time", time).apply();
        return time;
    }

    public boolean isTrialExpired() {
        long now = System.currentTimeMillis();

        // 1. 服务端试用结束时间优先
        long serverEnd = prefs.getLong(KEY_SERVER_TRIAL_END, 0);
        if (serverEnd > 0) {
            return now >= serverEnd;
        }

        // 2. 本地兜底
        long first = getFirstLaunchTime();
        long diffDays = (now - first) / (1000 * 60 * 60 * 24);
        return diffDays >= 7;
    }

    // ==================== VIP 相关 ====================

    public long getVipExpireTime() { return prefs.getLong("vip_expire_time", 0); }

    public void setVipExpireTime(int days) {
        long currentExpire = getVipExpireTime();
        long baseTime = Math.max(currentExpire, System.currentTimeMillis());
        long expire = baseTime + (days * 24L * 60 * 60 * 1000);
        prefs.edit().putLong("vip_expire_time", expire).apply();
    }

    public void setVipExpireTimeMillis(long expireMs) {
        if (expireMs > 0) {
            prefs.edit().putLong("vip_expire_time", expireMs).apply();
        }
    }

    public void addVipExpireTime(int days) { setVipExpireTime(days); }
    public boolean isVipValid() { return System.currentTimeMillis() < getVipExpireTime(); }
}
