package com.juejin.monitor
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class AccountWebActivity : AppCompatActivity() {
    private val cm = CookieManager.getInstance()
    private var accName = ""
    private var web: WebView? = null
    private var ready = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        WebRefresh.uiEnter()
        accName = intent.getStringExtra("account").orEmpty()
        val acc = Accounts.all(this).firstOrNull { it.name == accName } ?: return finish()
        title = accName
        val w = WebView(this).also { web = it }
        WebRefresh.setup(w)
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
        button("掘金首页") { w.loadUrl(Api.HOME) }
        button("保存并返回") { finish() }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar)
            addView(w, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        cm.removeAllCookies {
            if (isFinishing || isDestroyed) return@removeAllCookies
            WebRefresh.inject(acc.cookie)
            ready = true
            w.loadUrl(Api.HOME)
        }
    }

    private fun saveBack() {
        if (!ready) return
        val ck = cm.getCookie(Api.BASE) ?: return
        if ("BDUSS=" !in ck) return
        val a = Accounts.all(this).firstOrNull { it.name == accName } ?: return
        Accounts.updateCookie(this, a, ck)
        cm.flush()
    }

    override fun onPause() {
        saveBack()
        if (isFinishing) { ready = false; web?.stopLoading(); cm.removeAllCookies(null) }
        super.onPause()
    }

    override fun onDestroy() {
        web?.destroy(); web = null
        WebRefresh.uiExit()
        super.onDestroy()
    }
}
