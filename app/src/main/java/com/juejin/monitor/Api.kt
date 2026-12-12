package com.juejin.monitor

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** total = task_num（任务剩余数据量）；perPkg = total_task_num（每包题数）；unlocked = if_unlock */
data class Task(val account: String = "", val area: String, val name: String, val type: String, val total: Int,
                val gift: String, val raw: String, val perPkg: Int = 0, val unlocked: Boolean = true)

/**
 * 百度掘金首页 /juejin/indexin 的 HTML 里内嵌 window._smarty_page_data = {...};
 * 里面 locktaskmodel / unlocktaskmodel / tiyantaskmodel / practicetaskmodel / changjingtaskmodel
 * 每项的 total_task_num 就是该任务当前剩余数据量。
 */
object Api {
    const val BASE = "https://juejin.baidu.com"
    private val AREAS = linkedMapOf(
        "locktaskmodel" to "升级任务区", "unlocktaskmodel" to "通用任务",
        "tiyantaskmodel" to "体验任务区", "practicetaskmodel" to "学习任务区", "changjingtaskmodel" to "场景任务")
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36"

    class NotLoggedIn : Exception("未登录或登录已失效")

    fun fetchTasks(account: String, cookie: String): List<Task> {
        if (cookie.isBlank()) throw NotLoggedIn()
        val c = URL("$BASE/juejin/indexin").openConnection() as HttpURLConnection
        c.setRequestProperty("Cookie", cookie)
        c.setRequestProperty("User-Agent", UA)
        c.instanceFollowRedirects = false
        c.connectTimeout = 15000; c.readTimeout = 15000
        if (c.responseCode in 300..399) throw NotLoggedIn()
        val html = c.inputStream.bufferedReader().readText()
        val i = html.indexOf("_smarty_page_data")
        if (i < 0) throw NotLoggedIn()
        val st = html.indexOf('=', i) + 1
        val json = extractObject(html, st) ?: return emptyList()   // 空 = 当前没有任务
        val d = JSONObject(json)
        val out = LinkedHashMap<String, Task>()   // 同一任务会出现在多个任务区，按 task_type 去重
        for ((k, area) in AREAS) {
            val arr = d.optJSONArray(k) ?: continue
            for (j in 0 until arr.length()) {
                val o = arr.getJSONObject(j)
                val type = o.optString("task_type")
                val nm = o.optString("pname", "任务$type").trim()
                if (out.containsKey(nm)) continue
                // task_num 有时是数字有时是字符串，optString 再转最稳
                val remain = o.optString("task_num", "0").toIntOrNull() ?: 0
                out[nm] = Task(account, area, nm, type, remain,
                    String.format("%.2f", (o.optString("gift").toDoubleOrNull() ?: 0.0) / 100), "",
                    o.optString("total_task_num").toIntOrNull() ?: 0, o.optBoolean("if_unlock", false))
            }
        }
        return out.values.toList()
    }

    /** 读取账号真实用户名（POST /juejin/head，返回 data.user_name），失败返回 null */
    fun fetchUserName(cookie: String): String? = try {
        val c = URL("$BASE/juejin/head").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Cookie", cookie); c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.connectTimeout = 15000; c.readTimeout = 15000
        c.outputStream.use { it.write(ByteArray(0)) }
        val j = JSONObject(c.inputStream.bufferedReader().readText())
        if (j.optJSONObject("status")?.optInt("code", -1) == 0)
            j.optJSONObject("data")?.optString("user_name")?.takeIf { it.isNotBlank() } else null
    } catch (e: Exception) { null }

    private const val SALT = "bc54f4d60f1cec0f9a6cb70e13f2127a"

    /** 网站签名：参数按 key 排序拼成 k=v，再拼盐取 md5 */
    private fun sign(p: Map<String, String>): String {
        val s = p.toSortedMap().entries.joinToString("") { "${it.key}=${it.value}" } + SALT
        return java.security.MessageDigest.getInstance("MD5").digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    /** 带签名 POST，返回 (响应 JSON, 合并了 Set-Cookie 的新 cookie) */
    private fun signedPost(path: String, cookie: String, params: Map<String, String> = mapOf("from" to "pc")): Pair<JSONObject, String> {
        val p = params + ("sign" to sign(params))
        val body = p.entries.joinToString("&") { "${it.key}=${java.net.URLEncoder.encode(it.value, "UTF-8")}" }
        val c = URL("$BASE$path").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Cookie", cookie); c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.connectTimeout = 15000; c.readTimeout = 15000
        c.outputStream.use { it.write(body.toByteArray()) }
        val j = JSONObject(c.inputStream.bufferedReader().readText())
        val jar = LinkedHashMap<String, String>()
        cookie.split(";").map { it.trim() }.filter { it.contains("=") }.forEach { jar[it.substringBefore("=")] = it.substringAfter("=") }
        c.headerFields["Set-Cookie"]?.forEach { sc ->
            val kv = sc.substringBefore(";"); if (kv.contains("=")) jar[kv.substringBefore("=").trim()] = kv.substringAfter("=")
        }
        return j to jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /**
     * 检查是否被挤下线（code 20001 = 「您的掘金账号在另一地点登录」），
     * 是的话自动做网页上「确认」按钮做的事：POST /juejin/user/loginauth。
     * 返回 (可能更新过的 cookie, 是否刚重新登录过)
     */
    fun ensureLogin(cookie: String): Pair<String, Boolean> {
        val (j, ck) = signedPost("/juejin/task/gettaskpackagestatus", cookie)
        val code = j.optJSONObject("status")?.optInt("code", 0) ?: 0
        if (code != 20001) return ck to false
        val (r, ck2) = signedPost("/juejin/user/loginauth", ck)
        if (r.optJSONObject("status")?.optInt("code", -1) != 0) throw NotLoggedIn()
        return ck2 to true
    }

    private fun extractObject(s: String, from: Int): String? {
        var p = from
        while (p < s.length && s[p].isWhitespace()) p++
        if (p >= s.length || s[p] != '{') return null
        var depth = 0; var inStr = false; var esc = false
        for (e in p until s.length) {
            val ch = s[e]
            if (inStr) { if (esc) esc = false else if (ch == '\\') esc = true else if (ch == '"') inStr = false; continue }
            when (ch) { '"' -> inStr = true; '{' -> depth++; '}' -> { depth--; if (depth == 0) return s.substring(p, e + 1) } }
        }
        return null
    }
}
