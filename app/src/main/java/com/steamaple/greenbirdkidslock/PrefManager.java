package com.steamaple.greenbirdkidslock;

import android.content.Context;
import android.content.SharedPreferences;

public class PrefManager {
    private final SharedPreferences prefs;
    private final Context context;

    public PrefManager(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("kids_lock_prefs", Context.MODE_PRIVATE);
    }

    // ==========================================
    // 1. 我们新加的方法（用于自定义时间和模式）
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

    public boolean isOnlineEnabled() {
        return prefs.getBoolean("online_enabled", true);
    }

    public void setOnlineEnabled(boolean enabled) {
        prefs.edit().putBoolean("online_enabled", enabled).apply();
    }

    public String getPin() {
        return prefs.getString("parent_pin", "1234");
    }

    public void setPin(String pin) {
        prefs.edit().putString("parent_pin", pin).apply();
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
    // 2. 原版代码里用到的方法（为了通过编译必须保留）
    // ==========================================
    
    // --- 在线题库相关 ---
    public boolean isOnline() {
        return prefs.getBoolean("is_online", true); // 默认开启
    }

    public void setOnline(boolean online) {
        prefs.edit().putBoolean("is_online", online).apply();
    }

    public String getServerUrl() {
        return prefs.getString("server_url", "https://biduncle.com/");
    }

    public void setServerUrl(String url) {
        prefs.edit().putString("server_url", url).apply();
    }

    public String getChildId() {
        return prefs.getString("child_id", "child1");
    }

    public void setChildId(String id) {
        prefs.edit().putString("child_id", id).apply();
    }

    public String getEdition() {
        return prefs.getString("edition", "通用");
    }

    public void setEdition(String edition) {
        prefs.edit().putString("edition", edition).apply();
    }

    // --- 掌握度算法相关 ---
    public String getMasteryJson() {
        return prefs.getString("mastery_json", "{}");
    }

    public void recordAnswer(String knowledge, boolean correct) {
        // 原版用来记录薄弱知识点的，这里为了兼容做个空实现
        // 如果需要真正记录，可以在这里写 JSON 解析和保存
    }

    // --- 锁屏状态与开机自启相关 ---
    public boolean isLocked() {
        return prefs.getBoolean("is_locked", false);
    }

    public void setLocked(boolean locked) {
        prefs.edit().putBoolean("is_locked", locked).apply();
    }

    public boolean isAutoStart() {
        return prefs.getBoolean("auto_start", true);
    }

    public void setAutoStart(boolean autoStart) {
        prefs.edit().putBoolean("auto_start", autoStart).apply();
    }

    public void setHomeAliasEnabled(Context context, boolean enabled) {
        // 原版用来控制桌面别名（可能用来伪装图标），这里留空
    }

    public void stopTimer() {
        // 原版用来停止计时的，现在我们的 LockService 里已经处理了，这里留空
    }

    // --- 解锁问题 ---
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
}
