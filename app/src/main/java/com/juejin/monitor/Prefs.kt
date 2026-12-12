package com.juejin.monitor

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    fun interval(c: Context) = sp(c).getInt("interval", 60)
    fun setInterval(c: Context, v: Int) = sp(c).edit().putInt("interval", v.coerceAtLeast(10)).apply()
    /** 需要提醒的任务 task_type 集合；空 = 全部任务都提醒 */
    fun watched(c: Context): Set<String> = sp(c).getStringSet("watched", emptySet())!!
    fun setWatched(c: Context, v: Set<String>) = sp(c).edit().putStringSet("watched", v).apply()
    /** 剩余数据 ≥ 该值才提醒，默认 1 */
    fun minCount(c: Context) = sp(c).getInt("min", 1)
    fun setMinCount(c: Context, v: Int) = sp(c).edit().putInt("min", v.coerceAtLeast(1)).apply()
    /** 单个任务门槛（key = 账号|task_type），没设过就用全局门槛 */
    fun taskMin(c: Context, key: String) = c.getSharedPreferences("taskmin", Context.MODE_PRIVATE).getInt(key, minCount(c))
    fun hasTaskMin(c: Context, key: String) = c.getSharedPreferences("taskmin", Context.MODE_PRIVATE).contains(key)
    fun setTaskMin(c: Context, key: String, v: Int?) = c.getSharedPreferences("taskmin", Context.MODE_PRIVATE).edit()
        .apply { if (v == null) remove(key) else putInt(key, v.coerceAtLeast(1)) }.apply()
    /** 静音的任务（key = 账号|task_type）。默认全部提醒，点成 🔕 才不提醒，每个账号独立 */
    fun muted(c: Context): Set<String> = sp(c).getStringSet("muted", emptySet())!!
    fun setMuted(c: Context, v: Set<String>) = sp(c).edit().putStringSet("muted", HashSet(v)).apply()
    /** 开了 🔔 的任务（key = 账号|task_type）。默认都不提醒，点成 🔔 才提醒 */
    fun bells(c: Context): Set<String> = sp(c).getStringSet("bells", emptySet())!!
    fun setBells(c: Context, v: Set<String>) = sp(c).edit().putStringSet("bells", HashSet(v)).apply()
    /** 每个账号的任务列表是否展开 */
    fun expanded(c: Context, acc: String) = sp(c).getBoolean("exp|$acc", true)
    fun setExpanded(c: Context, acc: String, v: Boolean) = sp(c).edit().putBoolean("exp|$acc", v).apply()
    fun sound(c: Context) = sp(c).getBoolean("sound", true)
    fun setSound(c: Context, v: Boolean) = sp(c).edit().putBoolean("sound", v).apply()
}
