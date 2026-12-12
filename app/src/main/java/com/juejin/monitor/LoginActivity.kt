package com.juejin.monitor

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

/** 添加账号：先清空网页 cookie → 登录 → 输入备注名 → 保存该账号 cookie */
class LoginActivity : AppCompatActivity() {
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = "添加账号"
        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null); cm.flush()          // 保证是全新登录，不串号
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this)
        val name = EditText(this).apply { hint = "备注名（留空=用账号名）"; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val save = Button(this).apply { text = "登录完成，保存" }
        bar.addView(name); bar.addView(save); root.addView(bar)
        val bar2 = LinearLayout(this)
        val goLogin = Button(this).apply { text = "打开百度登录页" }
        val goHome = Button(this).apply { text = "回掘金首页" }
        bar2.addView(goLogin); bar2.addView(goHome); root.addView(bar2)
        val w = WebView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        // 电脑版网页：整页缩放到屏幕宽度，可双指放大
        w.settings.useWideViewPort = true
        w.settings.loadWithOverviewMode = true
        w.settings.setSupportZoom(true)
        w.settings.builtInZoomControls = true
        w.settings.displayZoomControls = false
        w.settings.javaScriptCanOpenWindowsAutomatically = true
        w.settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36"
        cm.setAcceptCookie(true); cm.setAcceptThirdPartyCookies(w, true)
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView?, url: String?) {
                cm.flush()
                // 百度登录成功后会跳回掘金，自动提示保存
                if (url != null && url.contains("juejin.baidu.com") && (cm.getCookie(Api.BASE) ?: "").contains("BDUSS"))
                    title = "已登录 ✓ 填备注名后点保存"
            }
        }
        val loginUrl = "https://passport.baidu.com/v2/?login&tpl=map&u=http%3A//juejin.baidu.com"
        goLogin.setOnClickListener { w.loadUrl(loginUrl) }
        goHome.setOnClickListener { w.loadUrl("https://juejin.baidu.com/juejin/indexin") }
        root.addView(w); setContentView(root)
        w.loadUrl(loginUrl)
        save.setOnClickListener {
            cm.flush()
            val ck = cm.getCookie(Api.BASE) ?: ""
            if (!ck.contains("BDUSS")) { Toast.makeText(this, "还没登录成功", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            save.isEnabled = false
            val typed = name.text.toString().trim()
            Thread {
                // 备注名留空就自动用百度账号名
                val real = Api.fetchUserName(ck)
                val n = typed.ifBlank { real ?: ("账号" + (Accounts.all(this).size + 1)) }
                Accounts.upsert(this, Account(n, ck))
                runOnUiThread {
                    cm.removeAllCookies(null)
                    Toast.makeText(this, "已保存：$n", Toast.LENGTH_SHORT).show(); finish()
                }
            }.start()
        }
    }
}
