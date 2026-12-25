package com.juejin.monitor
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class WebPage(val json: String?, val cookie: String, val loggedOut: Boolean = false)

object WebRefresh {
    private val main = Handler(Looper.getMainLooper())
    private var uiOpen = 0                    // 以下两个只在主线程访问
    private var abort: (() -> Unit)? = null
    fun uiEnter() { uiOpen++; abort?.invoke() }   // 用户打开网页时，后台让路，避免串号
    fun uiExit() { uiOpen-- }

    /** 只能在后台线程调用；null = 本次没有完成 */
    fun load(ctx: Context, cookie: String): WebPage? {
        val latch = CountDownLatch(1)
        var out: WebPage? = null
        main.post { start(ctx.applicationContext, cookie) { out = it; latch.countDown() } }
        if (!latch.await(40, TimeUnit.SECONDS)) main.post { abort?.invoke() }
        return out
    }

    private fun start(ctx: Context, cookie: String, done: (WebPage?) -> Unit) {
        if (uiOpen > 0) return done(null)
        val cm = CookieManager.getInstance()
        var web: WebView? = null
        var ended = false
        fun end(p: WebPage?) {
            if (ended) return
            ended = true; abort = null
            web?.destroy(); web = null
            cm.removeAllCookies(null)
            done(p)
        }
        abort = { end(null) }

        var reloaded = false
        var pending: Runnable? = null
        val read = Runnable {
            val w = web ?: return@Runnable
            if ("passport" in w.url.orEmpty()) return@Runnable end(WebPage(null, cookie, true))
            w.evaluateJavascript("JSON.stringify(window._smarty_page_data||null)") { s ->
                if (ended) return@evaluateJavascript
                val text = runCatching { JSONTokener(s).nextValue() as String }.getOrNull()
                val data = runCatching { JSONObject(text!!) }.getOrNull()
                val hasData = data != null && Api.parse("", data).any { it.total > 0 }
                if (!hasData && !reloaded) { reloaded = true; w.reload() }   // 和手动刷新一样
                else end(WebPage(data?.toString(), cm.getCookie(Api.BASE) ?: cookie))
            }
        }

        cm.removeAllCookies {
            if (ended) return@removeAllCookies
            cookie.split(";").map { it.trim() }.filter { "=" in it }
                .forEach { cm.setCookie(Api.BASE, "$it; domain=.baidu.com; path=/") }
            val w = WebView(ctx).also { web = it }
            w.settings.javaScriptEnabled = true
            w.settings.domStorageEnabled = true
            w.settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36"
            cm.setAcceptThirdPartyCookies(w, true)
            w.webViewClient = object : WebViewClient() {
                override fun onPageFinished(v: WebView?, url: String?) {
                    pending?.let { main.removeCallbacks(it) }
                    pending = read
                    main.postDelayed(read, 3000)   // 等网页脚本跑完
                }
            }
            w.loadUrl("${Api.BASE}/juejin/indexin")
        }
    }
}
