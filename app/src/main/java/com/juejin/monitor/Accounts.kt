package com.juejin.monitor

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Account(val name: String, val cookie: String, val enabled: Boolean = true)

/** 每个账号单独保存自己的 cookie，互不干扰 */
object Accounts {
    private fun sp(c: Context) = c.getSharedPreferences("accounts", Context.MODE_PRIVATE)
    fun all(c: Context): List<Account> {
        val a = JSONArray(sp(c).getString("list", "[]"))
        return (0 until a.length()).map { val o = a.getJSONObject(it)
            Account(o.getString("name"), o.getString("cookie"), o.optBoolean("enabled", true)) }
    }
    private fun save(c: Context, l: List<Account>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("name", it.name).put("cookie", it.cookie).put("enabled", it.enabled)) }
        sp(c).edit().putString("list", a.toString()).apply()
    }
    fun upsert(c: Context, acc: Account) = save(c, all(c).filter { it.name != acc.name } + acc)
    fun remove(c: Context, name: String) = save(c, all(c).filter { it.name != name })
    fun setEnabled(c: Context, name: String, v: Boolean) = save(c, all(c).map { if (it.name == name) it.copy(enabled = v) else it })
}
