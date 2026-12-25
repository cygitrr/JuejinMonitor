package com.juejin.monitor
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Account(val name: String, val cookie: String, val enabled: Boolean = true)

object Accounts {
    private fun sp(c: Context) = c.getSharedPreferences("accounts", Context.MODE_PRIVATE)
    @Synchronized fun all(c: Context): List<Account> {
        val a = JSONArray(sp(c).getString("list", "[]"))
        return List(a.length()) { a.getJSONObject(it).run { Account(getString("name"), getString("cookie"), optBoolean("enabled", true)) } }
    }
    private fun save(c: Context, l: List<Account>) = sp(c).edit().putString("list", JSONArray(l.map {
        JSONObject().put("name", it.name).put("cookie", it.cookie).put("enabled", it.enabled)
    }).toString()).apply()
    @Synchronized fun upsert(c: Context, a: Account) = save(c, all(c).filter { it.name != a.name } + a)
    @Synchronized fun remove(c: Context, name: String) = save(c, all(c).filter { it.name != name })
    @Synchronized fun setEnabled(c: Context, name: String, v: Boolean) = save(c, all(c).map { if (it.name == name) it.copy(enabled = v) else it })
    @Synchronized fun updateCookie(c: Context, old: Account, ck: String) {
        if (ck != old.cookie) save(c, all(c).map { if (it.name == old.name && it.cookie == old.cookie) it.copy(cookie = ck) else it })
    }
}
