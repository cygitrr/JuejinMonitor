package com.juejin.monitor

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

/** 用某个已保存账号的登录信息打开掘金网页，手动操作（比如点「确认」重新登录）。关闭时把最新登录信息存回该账号 */
class AccountWebActivity : AppCompatActivity() {
    private lateinit var accName: String
    private val cm by lazy { CookieManager.getInstance() }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        accName = intent.getStringExtra("account") ?: run { finish(); return }
        val acc = Accounts.all(this).firstOrNull { it.name == accName } ?: run { finish(); return }
        title = accName

        // 先清掉别的账号的登录信息，再写入这个账号的
        cm.removeAllCookies(null)
        for (kv in acc.cookie.split(";").map { it.trim() }.filter { it.contains("=") }) {
            cm.setCookie("https://juejin.baidu.com", "$kv; domain=.baidu.com; path=/")
        }
        cm.flush()

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this)
        val w = WebView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        bar.addView(Button(this).apply { text = "刷新"; setOnClickListener { w.reload() } })
        bar.addView(Button(this).apply { text = "掘金首页"; setOnClickListener { w.loadUrl("https://juejin.baidu.com/juejin/indexin") } })
        bar.addView(Button(this).apply { text = "保存并返回"; setOnClickListener { finish() } })
        root.addView(bar)

        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.useWideViewPort = true
        w.settings.loadWithOverviewMode = true
        w.settings.setSupportZoom(true)
        w.settings.builtInZoomControls = true
        w.settings.displayZoomControls = false
        w.settings.javaScriptCanOpenWindowsAutomatically = true
        w.settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36"
        cm.setAcceptCookie(true); cm.setAcceptThirdPartyCookies(w, true)
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView?, url: String?) { cm.flush(); saveBack() }
        }
        root.addView(w); setContentView(root)
        w.loadUrl("https://juejin.baidu.com/juejin/indexin")
    }

    private fun saveBack() {
        val ck = cm.getCookie(Api.BASE) ?: return
        if (!ck.contains("BDUSS")) return
        val a = Accounts.all(this).firstOrNull { it.name == accName } ?: return
        if (a.cookie != ck) Accounts.upsert(this, a.copy(cookie = ck))
    }

    override fun onDestroy() {
        if (::accName.isInitialized) { cm.flush(); saveBack(); cm.removeAllCookies(null) }
        super.onDestroy()
    }
}
