package com.juejin.monitor
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Task(val account: String, val area: String, val name: String, val type: String, val total: Int,
                val gift: String, val raw: String, val perPkg: Int = 0, val unlocked: Boolean = true) {
    val key get() = "$account|$type"
    val enough get() = total >= maxOf(perPkg, 1)
}

object Api {
    const val BASE = "https://juejin.baidu.com"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36"
    private val AREAS = mapOf("locktaskmodel" to "升级任务区", "unlocktaskmodel" to "通用任务",
        "tiyantaskmodel" to "体验任务区", "practicetaskmodel" to "学习任务区", "changjingtaskmodel" to "场景任务")
    class NotLoggedIn : Exception("登录已退出")
    private class Page(val tasks: List<Task>?, val cookie: String, val toLogin: Boolean = false)

    private fun open(path: String, cookie: String) = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
        setRequestProperty("Cookie", cookie); setRequestProperty("User-Agent", UA)
        instanceFollowRedirects = false; connectTimeout = 10000; readTimeout = 10000
    }

    /** 没数据先刷新一次；只有明确跳登录页才判定退出 */
    fun fetch(account: String, cookie: String): Pair<List<Task>, String> {
        if ("BDUSS" !in cookie) throw NotLoggedIn()
        var p = get(account, cookie)
        if (p.tasks.isNullOrEmpty()) { Thread.sleep(1000); p = get(account, p.cookie) }
        if (p.toLogin) throw NotLoggedIn()
        return (p.tasks ?: throw IOException("暂未获取到数据")) to p.cookie
    }

    private fun get(account: String, cookie: String): Page {
        val c = open("/juejin/indexin", cookie)
        val code = c.responseCode
        if (code in 300..399) return Page(null, cookie, "passport" in c.getHeaderField("Location").orEmpty())
        if (code != 200) return Page(null, cookie)
        val html = c.inputStream.bufferedReader().use { it.readText() }
        val i = html.indexOf("_smarty_page_data")
        if (i < 0) return Page(null, cookie)
        // JSONTokener 只读取第一个完整的值，后面的脚本会忽略
        val d = JSONTokener(html.substring(html.indexOf('=', i) + 1)).nextValue() as? JSONObject
        return Page(d?.let { parse(account, it) } ?: emptyList(), merge(cookie, c))
    }

    private fun parse(account: String, d: JSONObject) = AREAS.flatMap { (key, area) ->
        val a = d.optJSONArray(key)
        List(a?.length() ?: 0) { i ->
            val o = a!!.getJSONObject(i)
            val type = o.optString("task_type")
            Task(account, area, o.optString("pname", "任务$type").trim(), type, o.optString("task_num").toIntOrNull() ?: 0,
                "%.2f".format(o.optString("gift").toDoubleOrNull()?.div(100) ?: 0.0), "",
                o.optString("total_task_num").toIntOrNull() ?: 0, o.optBoolean("if_unlock", false))
        }
    }.distinctBy { it.name }

    private fun merge(cookie: String, c: HttpURLConnection): String {
        val jar = LinkedHashMap<String, String>()
        fun put(s: String) {
            val k = s.substringBefore("=").trim(); val v = s.substringAfter("=", "").trim()
            if (k.isNotEmpty() && v.isNotEmpty() && v != "deleted") jar[k] = v
        }
        cookie.split(";").forEach(::put)
        c.headerFields.filterKeys { it.equals("Set-Cookie", true) }.values.flatten().forEach { put(it.substringBefore(";")) }
        return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun fetchUserName(cookie: String): String? = runCatching {
        val c = open("/juejin/head", cookie).apply { requestMethod = "POST"; doOutput = true }
        c.outputStream.close()
        JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            .optJSONObject("data")?.optString("user_name")?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
