package com.juejin.monitor
import android.annotation.SuppressLint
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
    fun uiEnter() { uiOpen++; cancel() }      // 打开网页界面时后台让路，避免串号
    fun uiExit() { uiOpen-- }
    fun cancel() { abort?.invoke() }

    @SuppressLint("SetJavaScriptEnabled")
    fun setup(w: WebView) {
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            useWideViewPort = true; loadWithOverviewMode = true
            builtInZoomControls = true; displayZoomControls = false
            userAgentString = Api.UA
        }
        CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(w, true) }
    }

    fun inject(cookie: String) {
        val cm = CookieManager.getInstance()
        cookie.split(";").map { it.trim() }.filter { "=" in it }
            .forEach { cm.setCookie(Api.BASE, "$it; domain=.baidu.com; path=/") }
        cm.flush()
    }

    /** 只能在后台线程调用；null = 本次没有完成 */
    fun load(ctx: Context, cookie: String): WebPage? {
        val latch = CountDownLatch(1)
        var out: WebPage? = null
        main.post { start(ctx.applicationContext, cookie) { out = it; latch.countDown() } }
        if (!latch.await(40, TimeUnit.SECONDS)) main.post { cancel() }
        return out
    }

    private fun start(ctx: Context, cookie: String, done: (WebPage?) -> Unit) {
        cancel()
        if (uiOpen > 0) return done(null)
        val cm = CookieManager.getInstance()
        var web: WebView? = null
        var ended = false
        var reloaded = false
        var pending: Runnable? = null
        fun end(p: WebPage?) {
            if (ended) return
            ended = true; abort = null
            pending?.let { main.removeCallbacks(it) }
            web?.destroy(); web = null
            cm.removeAllCookies(null)
            done(p)
        }
        abort = { end(null) }

        val read = Runnable {
            val w = web ?: return@Runnable
            if ("passport" in w.url.orEmpty()) return@Runnable end(WebPage(null, cookie, true))
            w.evaluateJavascript("JSON.stringify(window._smarty_page_data||null)") { s ->
                if (ended) return@evaluateJavascript
                val data = runCatching { JSONObject(JSONTokener(s).nextValue() as String) }.getOrNull()
                val hasData = data != null && Api.parse("", data).any { it.total > 0 }
                if (!hasData && !reloaded) { reloaded = true; w.reload() }
                else end(WebPage(data?.toString(), cm.getCookie(Api.BASE) ?: cookie))
            }
        }

        cm.removeAllCookies {
            if (ended) return@removeAllCookies
            val w = WebView(ctx).also { web = it }
            setup(w)
            inject(cookie)
            w.webViewClient = object : WebViewClient() {
                override fun onPageFinished(v: WebView?, url: String?) {
                    pending?.let { main.removeCallbacks(it) }
                    pending = read
                    main.postDelayed(read, 3000)   // 等网页脚本跑完
                }
            }
            w.loadUrl(Api.HOME)
        }
    }
}
