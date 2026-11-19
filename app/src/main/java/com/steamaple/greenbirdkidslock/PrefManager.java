package com.steamaple.greenbirdkidslock;

import android.content.Context;
import android.content.SharedPreferences;

public class PrefManager {
    private final SharedPreferences prefs;

    public PrefManager(Context context) {
        prefs = context.getSharedPreferences("kids_lock_prefs", Context.MODE_PRIVATE);
    }

    // ===== 孩子模式 =====
    public boolean isChildMode() {
        return prefs.getBoolean("child_mode", false);
    }

    public void setChildMode(boolean isChild) {
        prefs.edit().putBoolean("child_mode", isChild).apply();
    }

    // ===== 时间间隔 (分钟) =====
    public int getIntervalMinutes() {
        return prefs.getInt("interval_minutes", 15); // 默认15分钟
    }

    public void setIntervalMinutes(int minutes) {
        prefs.edit().putInt("interval_minutes", minutes).apply();
    }

    // ===== 年级 =====
    public int getGrade() {
        return prefs.getInt("grade", 1);
    }

    public void setGrade(int grade) {
        prefs.edit().putInt("grade", grade).apply();
    }

    // ===== 解锁题数 =====
    public int getUnlockCount() {
        return prefs.getInt("unlock_count", 3);
    }

    public void setUnlockCount(int count) {
        prefs.edit().putInt("unlock_count", count).apply();
    }

    // ===== 家长 PIN =====
    public String getPin() {
        return prefs.getString("parent_pin", "1234");
    }

    public void setPin(String pin) {
        prefs.edit().putString("parent_pin", pin).apply();
    }

    // ===== 解锁问题 =====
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

    // ===== 在线题库 =====
    public boolean isOnlineEnabled() {
        return prefs.getBoolean("online_enabled", true);
    }

    public void setOnlineEnabled(boolean enabled) {
        prefs.edit().putBoolean("online_enabled", enabled).apply();
    }

    public String getOnlineBaseUrl() {
        return prefs.getString("online_base_url", "https://biduncle.com/");
    }

    public void setOnlineBaseUrl(String url) {
        prefs.edit().putString("online_base_url", url).apply();
    }

    public String getChildId() {
        return prefs.getString("child_id", "child1");
    }

    public void setChildId(String id) {
        prefs.edit().putString("child_id", id).apply();
    }
}
