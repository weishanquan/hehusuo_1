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

import java.io.File;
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
    // 补上MainActivity引用的常量，解决找不到符号
    // 🔴 修复：测试用间隔应为 10 秒，不能等于默认 10 分钟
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
    // 🔴 错题本最大保留数量，防止 SharedPreferences 无限膨胀
    private static final int MAX_WRONG_QUESTIONS = 300;

    private Context mContext;

    public PrefManager(Context context) {
        mContext = context.getApplicationContext();
        prefs = mContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // ==================== 修复邀请码机制 ====================

    // 彻底摒弃 UUID 随机生成，改为根据设备指纹生成绝对不变化的 6 位邀请码
    public String getInviteCode() {
        String saved = prefs.getString(KEY_INVITE_CODE, "");
        if (!saved.isEmpty()) return saved;

        // 如果没有，根据真实设备编号计算出一个永久固定的 6 位字母码
        String deviceId = getDeviceId();
        String hash = sha256(deviceId);
        // 取哈希的字符转换成大写字母
        String code = hash.substring(0, 6).toUpperCase();
        prefs.edit().putString(KEY_INVITE_CODE, code).apply();
        return code;
    }

    public void setInviteCode(String code) {
        // 现在不需要外部设置了，内部自动生成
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

    // 真正的设备指纹（只要你手机没刷机，重装 100 次也是这个）
    public String getDeviceId() {
        String id = prefs.getString(KEY_DEVICE_ID, "");
        if (!id.isEmpty()) return id;

        String androidId = Settings.Secure.getString(mContext.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (androidId == null || androidId.equals("9774d56d682e549c")) {
            androidId = "fallback_" + Build.MODEL;
        }

        id = sha256(androidId).substring(0, 16);
        prefs.edit().putString(KEY_DEVICE_ID, id).apply();
        return id;
    }

    public void setDeviceId(String deviceId) {}

    /**
 * 加一个写文件的小方法
 * 把 androidId/stable 写到 App 私有文件，用手机文件管理器或系统「应用 → 存储」
 */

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

    // ==================== 🔴 服务端试用期（新增） ====================

/**
 * 不随卸载变化的稳定设备指纹：ANDROID_ID + packageName + 盐，SHA-256 前 32 位。
 * 与 getDeviceId() 并存：getDeviceId() 继续用于邀请码/展示，避免影响已有逻辑。
 */
public String getStableDeviceId() {
    String cached = prefs.getString(KEY_STABLE_DEVICE_ID, "");
    if (!cached.isEmpty()) {
        qlLog("stable=cached:" + cached + " pkg=" + mContext.getPackageName());
        return cached;
    }

    String androidId = Settings.Secure.getString(
            mContext.getContentResolver(), Settings.Secure.ANDROID_ID);
    qlLog("androidId(raw)=" + androidId + " pkg=" + mContext.getPackageName());

    if (androidId == null || androidId.isEmpty() || "9774d56d682e549c".equals(androidId)) {
        androidId = "fallback_" + Build.MODEL + "_" + Build.BRAND;
        qlLog("androidId(fallback)=" + androidId);
    }

    String raw = androidId + "|" + mContext.getPackageName() + "|ql_salt_v1";
    String id = sha256(raw).substring(0, 32);
    prefs.edit().putString(KEY_STABLE_DEVICE_ID, id).apply();

    qlLog("stable=new:" + id + " raw=" + raw);
    return id;
}

    public long getServerTrialEnd() {
        return prefs.getLong(KEY_SERVER_TRIAL_END, 0);
    }

    public int getServerTrialDays() {
        return prefs.getInt(KEY_SERVER_TRIAL_DAYS, 0);
    }

    /**
     * 保存服务端下发的试用期。
     * @param trialEndMillis 服务端返回的试用结束时间（毫秒）
     * @param trialDays      试用总天数
     */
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

    // ==================== 🔴 错题本（新增） ====================

    /**
     * 记录一道错题：
     * - 以题干（stem）为唯一键去重；
     * - 重复答错则 count + 1，并更新最近时间、学科、正确答案；
     * - 超过 MAX_WRONG_QUESTIONS 时移除答错次数最少 / 最旧的条目，防止无限膨胀。
     */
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

            // 容量控制：超限时丢弃最不顽固的（count 最小、其次 last_wrong 最旧）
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

    public void setHomeAliasEnabled(Context context, boolean enabled) {
        ComponentName alias = new ComponentName(context, "com.steamaple.greenbirdkidslock.LockScreenHome");
        PackageManager pm = context.getPackageManager();
        int state = enabled ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        pm.setComponentEnabledSetting(alias, state, PackageManager.DONT_KILL_APP);
    }

    public long getFirstLaunchTime() {
        // 🔴 1. 服务端缓存优先（卸载重装后只要重新联网同步就会恢复）
        long serverEnd = prefs.getLong(KEY_SERVER_TRIAL_END, 0);
        int serverDays = prefs.getInt(KEY_SERVER_TRIAL_DAYS, 0);
        if (serverEnd > 0 && serverDays > 0) {
            // 用「试用结束时间 - 天数」反推首次安装时间，保持语义一致
            return serverEnd - serverDays * 24L * 60 * 60 * 1000;
        }

        // 2. 本地缓存兜底
        long time = prefs.getLong("first_launch_time", 0);
        if (time > 0) return time;

        // 3. 如果内部没有，去外部存储找“指纹文件”（防卸载重装，老机器上可能仍有效）
        java.io.File hiddenFile = new java.io.File(android.os.Environment.getExternalStorageDirectory(), ".ql_install_time");
        try {
            if (hiddenFile.exists()) {
                java.io.FileInputStream fis = new java.io.FileInputStream(hiddenFile);
                java.io.InputStreamReader isr = new java.io.InputStreamReader(fis);
                java.io.BufferedReader br = new java.io.BufferedReader(isr);
                String line = br.readLine();
                br.close();
                isr.close();
                fis.close();

                if (line != null && !line.isEmpty()) {
                    time = Long.parseLong(line);
                    // 把外部的时间重新同步到内部
                    prefs.edit().putLong("first_launch_time", time).apply();
                    return time;
                }
            }
        } catch (Exception e) {
            android.util.Log.e("PrefManager", "读取外部安装时间失败", e);
        }

        // 4. 真正的第一次安装
        time = System.currentTimeMillis();
        prefs.edit().putLong("first_launch_time", time).apply();

        try {
            // 写一个外部隐藏文件，重装后读取，防白嫖
            java.io.FileOutputStream fos = new java.io.FileOutputStream(hiddenFile);
            fos.write(String.valueOf(time).getBytes());
            fos.close();
        } catch (Exception e) {
            android.util.Log.e("PrefManager", "写入外部安装时间失败", e);
        }
        return time;
    }

    public boolean isTrialExpired() {
        long now = System.currentTimeMillis();

        // 🔴 1. 服务端试用结束时间优先
        long serverEnd = prefs.getLong(KEY_SERVER_TRIAL_END, 0);
        if (serverEnd > 0) {
            return now >= serverEnd;
        }

        // 2. 本地兜底
        long first = getFirstLaunchTime();
        long diffDays = (now - first) / (1000 * 60 * 60 * 24);
        return diffDays >= 7;
    }

    // ==================== VIP 相关（新增毫秒级覆盖） ====================

    public long getVipExpireTime() { return prefs.getLong("vip_expire_time", 0); }

    public void setVipExpireTime(int days) {
        long currentExpire = getVipExpireTime();
        long baseTime = Math.max(currentExpire, System.currentTimeMillis());
        long expire = baseTime + (days * 24L * 60 * 60 * 1000);
        prefs.edit().putLong("vip_expire_time", expire).apply();
    }

    /**
     * 直接用服务端返回的毫秒到期时间覆盖本地 VIP 到期时间（用于同步邀请奖励等）
     */
    public void setVipExpireTimeMillis(long expireMs) {
        if (expireMs > 0) {
            prefs.edit().putLong("vip_expire_time", expireMs).apply();
        }
    }

    public void addVipExpireTime(int days) { setVipExpireTime(days); }
    public boolean isVipValid() { return System.currentTimeMillis() < getVipExpireTime(); }
}
