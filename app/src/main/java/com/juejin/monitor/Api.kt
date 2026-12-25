package com.juejin.monitor
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Task(val account: String, val name: String, val type: String, val total: Int,
                val perPkg: Int, val unlocked: Boolean) {
    val key get() = "$account|$type"
    val enough get() = total >= maxOf(perPkg, 1)
}

object Api {
    const val BASE = "https://juejin.baidu.com"
    const val HOME = "$BASE/juejin/indexin"
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36"
    private const val SALT = "bc54f4d60f1cec0f9a6cb70e13f2127a"
    private val AREAS = listOf("locktaskmodel", "unlocktaskmodel", "tiyantaskmodel", "practicetaskmodel", "changjingtaskmodel")
    class NotLoggedIn : Exception("登录已退出")
    private class Page(val tasks: List<Task>?, val cookie: String, val why: String = "", val toLogin: Boolean = false)

    private fun open(url: String, cookie: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        setRequestProperty("Cookie", cookie); setRequestProperty("User-Agent", UA)
        instanceFollowRedirects = false; connectTimeout = 10000; readTimeout = 10000
    }

    fun fetch(account: String, cookie: String, save: (String) -> Unit): List<Task> {
        if ("BDUSS=" !in cookie) throw NotLoggedIn()
        var ck = cookie
        fun load() = get(account, ck).also { ck = it.cookie }
        try {
            var p = load()
            var note: String? = null
            if (p.tasks.orEmpty().all { it.total == 0 }) {
                note = runCatching { ck = confirmIfKicked(ck) }.exceptionOrNull()?.message
                Thread.sleep(1000)
                p = load()
            }
            if (p.toLogin) throw NotLoggedIn()
            return p.tasks ?: throw IOException(note ?: p.why)
        } finally { save(ck) }
    }

    private fun get(account: String, cookie: String): Page {
        val c = open(HOME, cookie)
        val code = c.responseCode
        val ck = merge(cookie, c)
        if (code in 300..399) return Page(null, ck, "页面跳转 $code", "passport" in c.getHeaderField("Location").orEmpty())
        if (code != 200) return Page(null, ck, "服务器返回 $code")
        val html = c.inputStream.bufferedReader().use { it.readText() }
        val i = html.indexOf("_smarty_page_data")
        if (i < 0) return Page(null, ck, "页面里没有任务数据")
        val d = JSONTokener(html.substring(html.indexOf('=', i) + 1)).nextValue() as? JSONObject
        return Page(d?.let { parse(account, it) } ?: emptyList(), ck)
    }

    /** 20001 = 账号在另一地点登录；等同网页上点“确认” */
    private fun confirmIfKicked(cookie: String): String {
        val (j, ck) = post("/juejin/task/gettaskpackagestatus", cookie)
        if (j.optJSONObject("status")?.optInt("code") != 20001) return ck
        val (r, ck2) = post("/juejin/user/loginauth", ck)
        if (r.optJSONObject("status")?.optInt("code", -1) != 0) throw IOException("异地登录确认失败")
        return ck2
    }

    private fun post(path: String, cookie: String): Pair<JSONObject, String> {
        val sign = MessageDigest.getInstance("MD5").digest("from=pc$SALT".toByteArray())
            .joinToString("") { "%02x".format(it) }
        val c = open(BASE + path, cookie).apply {
            requestMethod = "POST"; doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        c.outputStream.use { it.write("from=pc&sign=$sign".toByteArray()) }
        val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        return j to merge(cookie, c)
    }

    fun parse(account: String, d: JSONObject) = AREAS.flatMap { key ->
        val a = d.optJSONArray(key)
        List(a?.length() ?: 0) { i ->
            val o = a!!.getJSONObject(i)
            val type = o.optString("task_type")
            Task(account, o.optString("pname", "任务$type").trim(), type, o.optString("task_num").toIntOrNull() ?: 0,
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
        val c = open("$BASE/juejin/head", cookie).apply { requestMethod = "POST"; doOutput = true }
        c.outputStream.close()
        JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            .optJSONObject("data")?.optString("user_name")?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
