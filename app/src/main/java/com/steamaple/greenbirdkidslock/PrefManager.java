package com.steamaple.greenbirdkidslock;

import android.content.Context;
import android.content.SharedPreferences;

public class PrefManager {
    private final SharedPreferences prefs;
    private final Context context;

    // 模式常量
    public static final int MODE_PARENT = 0;
    public static final int MODE_CHILD = 1;

    public PrefManager(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("kids_lock_prefs", Context.MODE_PRIVATE);
    }

    // ==========================================
    // 1. 新加的方法（用于自定义时间和模式）
    // ==========================================
    public boolean isChildMode() {
        return prefs.getBoolean("child_mode", false);
    }

    public void setChildMode(boolean isChild) {
        prefs.edit().putBoolean("child_mode", isChild).apply();
    }

    public int getIntervalMinutes() {
        return prefs.getInt("interval_minutes", 15);
    }

    public void setIntervalMinutes(int minutes) {
        prefs.edit().putInt("interval_minutes", minutes).apply();
    }

    public int getIntervalSeconds() {
        int mins = getIntervalMinutes();
        return mins == 0 ? 10 : mins * 60;
    }

    public boolean isOnlineEnabled() {
        return prefs.getBoolean("online_enabled", true);
    }

    public void setOnlineEnabled(boolean enabled) {
        prefs.edit().putBoolean("online_enabled", enabled).apply();
    }

    public int getGrade() {
        return prefs.getInt("grade", 1);
    }

    public void setGrade(int grade) {
        prefs.edit().putInt("grade", grade).apply();
    }

    public int getUnlockCount() {
        return prefs.getInt("unlock_count", 3);
    }

    public void setUnlockCount(int count) {
        prefs.edit().putInt("unlock_count", count).apply();
    }

    // ==========================================
    // 2. 在线题库
    // ==========================================
    public boolean isOnline() {
        return prefs.getBoolean("is_online", true);
    }

    public String getServerUrl() {
        return prefs.getString("server_url", "https://biduncle.com/");
    }

    public String getChildId() {
        return prefs.getString("child_id", "child1");
    }

    public String getEdition() {
        return prefs.getString("edition", "通用");
    }

    public String getMasteryJson() {
        return prefs.getString("mastery_json", "{}");
    }

    public void recordAnswer(String knowledge, boolean correct) {
        // 空实现
    }

    // ==========================================
    // 3. 开机与锁屏状态
    // ==========================================
    public boolean isLocked() {
        return prefs.getBoolean("is_locked", false);
    }

    public void setLocked(boolean locked) {
        prefs.edit().putBoolean("is_locked", locked).apply();
    }

    public boolean isAutoStart() {
        return prefs.getBoolean("auto_start", true);
    }

    public void setHomeAliasEnabled(Context context, boolean enabled) {
    }

    public void stopTimer() {
    }

    public void setMode(int mode) {
        prefs.edit().putInt("app_mode", mode).apply();
    }

    public void startTimerSeconds(int seconds) {
        // 留空
    }

    // ==========================================
    // 4. 家长 PIN 相关 (包含防乱按锁定逻辑)
    // ==========================================
    public String getParentPin() {
        return prefs.getString("parent_pin", "1234");
    }

    public String getPin() {
        return getParentPin();
    }

    public void setPin(String pin) {
        prefs.edit().putString("parent_pin", pin).apply();
    }

    public void recordPinFailure() {
        int count = prefs.getInt("pin_fail_count", 0) + 1;
        if (count >= 2) {
            prefs.edit().putInt("pin_fail_count", 0)
                    .putLong("pin_lock_until", System.currentTimeMillis() + 10 * 60 * 1000L) // 锁10分钟
                    .apply();
        } else {
            prefs.edit().putInt("pin_fail_count", count).apply();
        }
    }

    public boolean isPinLocked() {
        long until = prefs.getLong("pin_lock_until", 0);
        return System.currentTimeMillis() < until;
    }

    public long getPinLockRemainingMillis() {
        long until = prefs.getLong("pin_lock_until", 0);
        long remain = until - System.currentTimeMillis();
        return remain > 0 ? remain : 0;
    }

    public void resetPinFailures() {
        prefs.edit().putInt("pin_fail_count", 0).putLong("pin_lock_until", 0).apply();
    }

    // ==========================================
    // 5. 解锁问题相关 (包含防乱按锁定逻辑)
    // ==========================================
    public String getMotherYear() {
        return prefs.getString("mother_year", "1975");
    }

    public void setMotherYear(String year) {
        prefs.edit().putString("mother_year", year).apply();
    }

    public String getFatherYear() {
        return prefs.getString("father_year", "1976");
    }

    public void setFatherYear(String year) {
        prefs.edit().putString("father_year", year).apply();
    }

    public void recordSecurityFailure() {
        int count = prefs.getInt("security_fail_count", 0) + 1;
        if (count >= 2) {
            prefs.edit().putInt("security_fail_count", 0)
                    .putLong("security_lock_until", System.currentTimeMillis() + 40 * 60 * 1000L) // 锁40分钟
                    .apply();
        } else {
            prefs.edit().putInt("security_fail_count", count).apply();
        }
    }

    public boolean isSecurityLocked() {
        long until = prefs.getLong("security_lock_until", 0);
        return System.currentTimeMillis() < until;
    }

    public long getSecurityLockRemainingMillis() {
        long until = prefs.getLong("security_lock_until", 0);
        long remain = until - System.currentTimeMillis();
        return remain > 0 ? remain : 0;
    }

    public void resetSecurityFailures() {
        prefs.edit().putInt("security_fail_count", 0).putLong("security_lock_until", 0).apply();
    }
}
