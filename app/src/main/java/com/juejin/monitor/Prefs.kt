package com.juejin.monitor
import android.content.Context

object Prefs {
    private fun sp(c: Context, n: String = "cfg") = c.getSharedPreferences(n, Context.MODE_PRIVATE)
    fun interval(c: Context) = sp(c).getInt("interval", 60)
    fun setInterval(c: Context, v: Int) = sp(c).edit().putInt("interval", v.coerceAtLeast(10)).apply()
    fun minCount(c: Context) = sp(c).getInt("min", 1)
    fun setMinCount(c: Context, v: Int) = sp(c).edit().putInt("min", v.coerceAtLeast(1)).apply()
    fun taskMin(c: Context, k: String) = sp(c, "taskmin").getInt(k, minCount(c))
    fun setTaskMin(c: Context, k: String, v: Int?) = sp(c, "taskmin").edit()
        .apply { if (v == null) remove(k) else putInt(k, v.coerceAtLeast(1)) }.apply()
    fun bells(c: Context): Set<String> = sp(c).getStringSet("bells", emptySet())!!
    fun setBells(c: Context, v: Set<String>) = sp(c).edit().putStringSet("bells", HashSet(v)).apply()
    fun expanded(c: Context, a: String) = sp(c).getBoolean("exp|$a", true)
    fun setExpanded(c: Context, a: String, v: Boolean) = sp(c).edit().putBoolean("exp|$a", v).apply()
    fun sound(c: Context) = sp(c).getBoolean("sound", true)
    fun setSound(c: Context, v: Boolean) = sp(c).edit().putBoolean("sound", v).apply()
}
