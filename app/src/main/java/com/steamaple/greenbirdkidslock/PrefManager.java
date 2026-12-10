package com.steamaple.greenbirdkidslock;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import org.json.JSONObject;

/**
 * SharedPreferences 封装：管理所有持久化设置和状态。
 * 状态在重启后仍然保留，保证锁屏不会被绕过。
 */
public class PrefManager {

    public static final String MODE_CHILD = "CHILD";
    public static final String MODE_PARENT = "PARENT";
    private static final String DEFAULT_MODE = MODE_PARENT;

    private static final String PREF_NAME = "kids_lock_prefs";
    private final SharedPreferences prefs;

    // Keys
    private static final String KEY_AUTO_START = "auto_start";
    private static final String KEY_WATCH_LIMIT_MIN = "watch_limit_min"; // 兼容保留
    private static final String KEY_INTERVAL_MIN = "interval_min"; // 旧版分钟设置，仅用于迁移
    private static final String KEY_INTERVAL_SEC = "interval_sec"; // 自由观看窗口（秒）
    private static final String KEY_UNLOCK_COUNT = "unlock_count";
    private static final String KEY_IS_LOCKED = "is_locked";
    private static final String KEY_TIMER_ACTIVE = "timer_active";
    private static final String KEY_TIMER_END_TIME = "timer_end_time";
    private static final String KEY_PARENT_PIN = "parent_pin";
    private static final String KEY_MOTHER_YEAR = "mother_birth_year"; // 解锁问题一
    private static final String KEY_FATHER_YEAR = "father_birth_year"; // 解锁问题二
    private static final String KEY_PIN_FAIL_COUNT = "pin_fail_count";
    private static final String KEY_PIN_LOCK_UNTIL = "pin_lock_until";
    private static final String KEY_SECURITY_FAIL_COUNT = "security_fail_count";
    private static final String KEY_SECURITY_LOCK_UNTIL = "security_lock_until";
    private static final String KEY_MODE = "mode";
    private static final String KEY_GRADE = "grade";
    private static final String KEY_EDITION = "edition";
    private static final String KEY_MASTERY = "mastery_json";
    
    // 多选框过滤条件
    private static final String KEY_FILTER_GRADES = "filter_grades";
    private static final String KEY_FILTER_DIFFS = "filter_difficulties";
    private static final String KEY_FILTER_SUBJECTS = "filter_subjects";

    // 统计新增 Keys
    private static final String KEY_TOTAL_ANSWERED = "total_answered";
    private static final String KEY_TOTAL_CORRECT = "total_correct";

    // 🔴 病毒营销新增 Keys
    private static final String KEY_INVITE_CODE = "invite_code"; // 我的邀请码
    private static final String KEY_INVITE_COUNT = "invite_count"; // 已邀请人数
    private static final String KEY_HAS_USED_INVITE = "has_used_invite"; // 是否填过别人的码
    private static final String KEY_DEVICE_ID = "device_id_hash"; // 设备唯一标识

    // Defaults
    private static final boolean DEFAULT_AUTO_START = true;
    private static final int DEFAULT_INTERVAL_MIN = 10;
    private static final int DEFAULT_INTERVAL_SECONDS = 10 * 60;
    private static final int DEFAULT_UNLOCK_COUNT = 3;
    private static final String DEFAULT_PARENT_PIN = "1234";
    private static final String DEFAULT_MOTHER_YEAR = "1975";
    private static final String DEFAULT_FATHER_YEAR = "1976";
    private static final int DEFAULT_GRADE = 5;
    private static final String DEFAULT_EDITION = "通用";
    private static final int MAX_PIN_FAILS = 2;
    private static final long PIN_LOCKOUT_MS = 10 * 60 * 1000L;
    private static final int MAX_SECURITY_FAILS = 2;
    private static final long SECURITY_LOCKOUT_MS = 40 * 60 * 1000L;

    public PrefManager(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // --- Auto Start ---
    public boolean isAutoStart() {
        return prefs.getBoolean(KEY_AUTO_START, DEFAULT_AUTO_START);
    }

    public void setAutoStart(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_START, enabled).apply();
    }

    // --- Mode ---
    public String getMode() {
        return prefs.getString(KEY_MODE, DEFAULT_MODE);
    }

    public void setMode(String mode) {
        prefs.edit().putString(KEY_MODE, mode).apply();
    }

    public boolean isChildMode() {
        return MODE_CHILD.equals(getMode());
    }

    // --- Grade / Edition ---
    public int getGrade() {
        return prefs.getInt(KEY_GRADE, DEFAULT_GRADE);
    }

    public void setGrade(int grade) {
        prefs.edit().putInt(KEY_GRADE, grade).apply();
    }

    public String getEdition() {
        return prefs.getString(KEY_EDITION, DEFAULT_EDITION);
    }

    public void setEdition(String edition) {
        prefs.edit().putString(KEY_EDITION, edition).apply();
    }

    // --- 多选框过滤条件 ---
    public void saveFilterSettings(String grades, String difficulties, String subjects) {
        prefs.edit()
            .putString(KEY_FILTER_GRADES, grades)
            .putString(KEY_FILTER_DIFFS, difficulties)
            .putString(KEY_FILTER_SUBJECTS, subjects)
            .apply();
    }

    public String getFilterGrades() { 
        return prefs.getString(KEY_FILTER_GRADES, "1,2,3"); 
    }
    public String getFilterDifficulties() { 
        return prefs.getString(KEY_FILTER_DIFFS, "easy,medium"); 
    }
    public String getFilterSubjects() { 
        return prefs.getString(KEY_FILTER_SUBJECTS, "语文,数学"); 
    }

    // ==================== 统计真实数据 ====================
    public int getTotalAnswered() {
        return prefs.getInt(KEY_TOTAL_ANSWERED, 0);
    }

    public int getTotalCorrect() {
        return prefs.getInt(KEY_TOTAL_CORRECT, 0);
    }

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

    public int getSubCount(String subject) {
        return prefs.getInt("sub_" + subject + "_count", 0);
    }
    
    public int getSubCorrect(String subject) {
        return prefs.getInt("sub_" + subject + "_correct", 0);
    }

    // ==================== 🔴 病毒营销相关 ====================
    
    // 获取专属邀请码（如果没有则返回空，由 Activity 生成后调用 setInviteCode 保存）
    public String getInviteCode() {
        return prefs.getString(KEY_INVITE_CODE, "");
    }

    public void setInviteCode(String code) {
        prefs.edit().putString(KEY_INVITE_CODE, code).apply();
    }

    // 获取已邀请人数
    public int getInviteCount() {
        return prefs.getInt(KEY_INVITE_COUNT, 0);
    }

    public void addInviteCount() {
        int count = getInviteCount() + 1;
        prefs.edit().putInt(KEY_INVITE_COUNT, count).apply();
    }

    // 判断是否已经填过别人的邀请码（防刷）
    public boolean hasUsedInviteCode() {
        return prefs.getBoolean(KEY_HAS_USED_INVITE, false);
    }

    public void setHasUsedInviteCode(boolean used) {
        prefs.edit().putBoolean(KEY_HAS_USED_INVITE, used).apply();
    }

    // 获取设备唯一标识（用于后台防作弊或售后查授权）
    public String getDeviceId() {
        return prefs.getString(KEY_DEVICE_ID, "");
    }

    public void setDeviceId(String deviceId) {
        prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply();
    }

    // --- Interval (自由观看窗口：秒) ---
    public static final int TEST_INTERVAL_SECONDS = 10;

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

    public void setIntervalSeconds(int seconds) {
        prefs.edit().putInt(KEY_INTERVAL_SEC, seconds).apply();
    }

    // --- Unlock Question Count ---
    public int getUnlockCount() {
        int v = prefs.getInt(KEY_UNLOCK_COUNT, DEFAULT_UNLOCK_COUNT);
        return v > 0 ? v : DEFAULT_UNLOCK_COUNT;
    }

    public void setUnlockCount(int count) {
        prefs.edit().putInt(KEY_UNLOCK_COUNT, count).apply();
    }

    // --- Lock State ---
    public boolean isLocked() {
        return prefs.getBoolean(KEY_IS_LOCKED, false);
    }

    public void setLocked(boolean locked) {
        prefs.edit().putBoolean(KEY_IS_LOCKED, locked).apply();
    }

    // --- Timer (复用为"自由观看窗口") ---
    public boolean isTimerActive() {
        return prefs.getBoolean(KEY_TIMER_ACTIVE, false);
    }

    public void setTimerActive(boolean active) {
        prefs.edit().putBoolean(KEY_TIMER_ACTIVE, active).apply();
    }

    public long getTimerEndTime() {
        return prefs.getLong(KEY_TIMER_END_TIME, 0);
    }

    public void setTimerEndTime(long endTime) {
        prefs.edit().putLong(KEY_TIMER_END_TIME, endTime).apply();
    }

    public long getRemainingMillis() {
        long end = getTimerEndTime();
        long now = System.currentTimeMillis();
        return Math.max(0, end - now);
    }

    // --- Parent PIN ---
    public String getParentPin() {
        return prefs.getString(KEY_PARENT_PIN, DEFAULT_PARENT_PIN);
    }

    public void setParentPin(String pin) {
        prefs.edit().putString(KEY_PARENT_PIN, pin).apply();
    }

    // --- 忘记 PIN 的解锁问题 ---
    public String getMotherYear() {
        return prefs.getString(KEY_MOTHER_YEAR, DEFAULT_MOTHER_YEAR);
    }

    public String getFatherYear() {
        return prefs.getString(KEY_FATHER_YEAR, DEFAULT_FATHER_YEAR);
    }

    public void setSecurityAnswers(String motherYear, String fatherYear) {
        prefs.edit()
                .putString(KEY_MOTHER_YEAR, motherYear)
                .putString(KEY_FATHER_YEAR, fatherYear)
                .apply();
    }

    // --- PIN 防暴力尝试 ---
    public boolean isPinLocked() {
        return System.currentTimeMillis() < prefs.getLong(KEY_PIN_LOCK_UNTIL, 0);
    }

    public long getPinLockRemainingMillis() {
        long until = prefs.getLong(KEY_PIN_LOCK_UNTIL, 0);
        return Math.max(0, until - System.currentTimeMillis());
    }

    public void recordPinFailure() {
        int fails = prefs.getInt(KEY_PIN_FAIL_COUNT, 0) + 1;
        if (fails >= MAX_PIN_FAILS) {
            prefs.edit()
                    .putInt(KEY_PIN_FAIL_COUNT, 0)
                    .putLong(KEY_PIN_LOCK_UNTIL, System.currentTimeMillis() + PIN_LOCKOUT_MS)
                    .apply();
        } else {
            prefs.edit().putInt(KEY_PIN_FAIL_COUNT, fails).apply();
        }
    }

    public void resetPinFailures() {
        prefs.edit().putInt(KEY_PIN_FAIL_COUNT, 0).putLong(KEY_PIN_LOCK_UNTIL, 0).apply();
    }

    // --- 解锁问题防暴力 ---
    public boolean isSecurityLocked() {
        return System.currentTimeMillis() < prefs.getLong(KEY_SECURITY_LOCK_UNTIL, 0);
    }

    public long getSecurityLockRemainingMillis() {
        long until = prefs.getLong(KEY_SECURITY_LOCK_UNTIL, 0);
        return Math.max(0, until - System.currentTimeMillis());
    }

    public void recordSecurityFailure() {
        int fails = prefs.getInt(KEY_SECURITY_FAIL_COUNT, 0) + 1;
        if (fails >= MAX_SECURITY_FAILS) {
            prefs.edit()
                    .putInt(KEY_SECURITY_FAIL_COUNT, 0)
                    .putLong(KEY_SECURITY_LOCK_UNTIL, System.currentTimeMillis() + SECURITY_LOCKOUT_MS)
                    .apply();
        } else {
            prefs.edit().putInt(KEY_SECURITY_FAIL_COUNT, fails).apply();
        }
    }

    public void resetSecurityFailures() {
        prefs.edit().putInt(KEY_SECURITY_FAIL_COUNT, 0).putLong(KEY_SECURITY_LOCK_UNTIL, 0).apply();
    }

    // --- 自由窗口计时 ---
    public void startTimerSeconds(int seconds) {
        long endTime = System.currentTimeMillis() + (long) seconds * 1000;
        setTimerActive(true);
        setTimerEndTime(endTime);
        setLocked(false);
    }

    public void stopTimer() {
        setTimerActive(false);
        setTimerEndTime(0);
    }

    public boolean isTimerExpired() {
        return isTimerActive() && System.currentTimeMillis() >= getTimerEndTime();
    }

    // --- 知识点掌握度 ---
    public String getMasteryJson() {
        return prefs.getString(KEY_MASTERY, "{}");
    }

    public void recordAnswer(String knowledge, boolean correct) {
        if (knowledge == null || knowledge.isEmpty()) return;
        JSONObject m;
        try {
            m = new JSONObject(prefs.getString(KEY_MASTERY, "{}"));
        } catch (Exception e) {
            m = new JSONObject();
        }
        double v = m.optDouble(knowledge, 0.5);
        v = correct ? Math.min(1.0, v + 0.15) : Math.max(0.0, v - 0.2);
        try {
            m.put(knowledge, v);
        } catch (Exception ignore) {
        }
        prefs.edit().putString(KEY_MASTERY, m.toString()).apply();
    }

    public void setHomeAliasEnabled(Context context, boolean enabled) {
        ComponentName alias = new ComponentName(context, "com.steamaple.greenbirdkidslock.LockScreenHome");
        PackageManager pm = context.getPackageManager();
        int state = enabled
                ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        pm.setComponentEnabledSetting(alias, state, PackageManager.DONT_KILL_APP);
    }

    // ==================== VIP 和试用期相关 ====================
    public long getFirstLaunchTime() {
        long time = prefs.getLong("first_launch_time", 0);
        if (time == 0) {
            time = System.currentTimeMillis();
            prefs.edit().putLong("first_launch_time", time).apply();
        }
        return time;
    }

    public boolean isTrialExpired() {
        long first = getFirstLaunchTime();
        long now = System.currentTimeMillis();
        long diffDays = (now - first) / (1000 * 60 * 60 * 24);
        // 正常试用期是7天，如果超过7天则过期
        return diffDays >= 7; 
    }

    public long getVipExpireTime() {
        return prefs.getLong("vip_expire_time", 0);
    }

    public void setVipExpireTime(int days) {
        long currentExpire = getVipExpireTime();
        long baseTime = Math.max(currentExpire, System.currentTimeMillis());
        long expire = baseTime + (days * 24L * 60 * 60 * 1000);
        prefs.edit().putLong("vip_expire_time", expire).apply();
    }

    // 🔴 供营销功能调用的增加时长方法
    public void addVipExpireTime(int days) {
        setVipExpireTime(days);
    }

    public boolean isVipValid() {
        return System.currentTimeMillis() < getVipExpireTime();
    }
}
