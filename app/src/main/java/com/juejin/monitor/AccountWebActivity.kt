package com.juejin.monitor
import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

/** 用已保存账号打开掘金网页；异地登录等提示优先刷新解决 */
class AccountWebActivity : AppCompatActivity() {
    private val cm = CookieManager.getInstance()
    private val home = "${Api.BASE}/juejin/indexin"
    private var accName = ""
    private var web: WebView? = null
    private var ready = false   // 本账号 Cookie 写入完成后才允许回存

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        accName = intent.getStringExtra("account").orEmpty()
        val acc = Accounts.all(this).firstOrNull { it.name == accName } ?: return finish()
        title = accName

        val w = WebView(this).also { web = it }
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            useWideViewPort = true; loadWithOverviewMode = true
            builtInZoomControls = true; displayZoomControls = false
            userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36"
        }
        cm.setAcceptCookie(true); cm.setAcceptThirdPartyCookies(w, true)
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView?, url: String?) {
                if (!isFinishing && url?.startsWith(Api.BASE) == true) saveBack()
            }
        }

        val bar = LinearLayout(this)
        fun button(s: String, action: () -> Unit) = bar.addView(
            Button(this).apply { text = s; setOnClickListener { action() } },
            LinearLayout.LayoutParams(0, -2, 1f))
        button("刷新") { w.reload() }
        button("掘金首页") { w.loadUrl(home) }
        button("保存并返回") { finish() }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar)
            addView(w, LinearLayout.LayoutParams(-1, 0, 1f))
        })

        // 清除是异步的：清完再写入本账号 Cookie，然后加载
        cm.removeAllCookies {
            if (isFinishing || isDestroyed) return@removeAllCookies
            acc.cookie.split(";").map { it.trim() }.filter { "=" in it }
                .forEach { cm.setCookie(Api.BASE, "$it; domain=.baidu.com; path=/") }
            cm.flush()
            ready = true
            w.loadUrl(home)
        }
    }

    private fun saveBack() {
        if (!ready) return
        val ck = cm.getCookie(Api.BASE) ?: return
        if ("BDUSS=" !in ck) return
        val a = Accounts.all(this).firstOrNull { it.name == accName } ?: return
        Accounts.updateCookie(this, a, ck)   // 原地更新，不打乱账号顺序
        cm.flush()
    }

    // onPause 早于下一个页面的 onCreate，在这里保存和清理才不会串号
    override fun onPause() {
        saveBack()
        if (isFinishing) { ready = false; web?.stopLoading(); cm.removeAllCookies(null) }
        super.onPause()
    }

    override fun onDestroy() {
        web?.destroy(); web = null
        super.onDestroy()
    }
}
