package com.juejin.monitor
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class LoginActivity : AppCompatActivity() {
    private val cm = CookieManager.getInstance()
    private var web: WebView? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        WebRefresh.uiEnter()
        title = "添加账号"
        val w = WebView(this).also { web = it }
        WebRefresh.setup(w)
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView?, url: String?) {
                if (url?.startsWith(Api.BASE) == true && "BDUSS=" in cm.getCookie(Api.BASE).orEmpty())
                    title = "已登录 ✓ 请点保存"
            }
        }
        val loginUrl = "https://passport.baidu.com/v2/?login&tpl=map&u=http%3A//juejin.baidu.com"
        val name = EditText(this).apply { hint = "备注名（留空=账号名）" }
        val save = Button(this).apply { text = "保存" }
        save.setOnClickListener {
            val ck = cm.getCookie(Api.BASE).orEmpty()
            if ("BDUSS=" !in ck) {
                Toast.makeText(this, "还没登录成功", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            save.isEnabled = false
            val typed = name.text.toString().trim()
            Thread {
                val n = typed.ifBlank { Api.fetchUserName(ck) ?: "账号${Accounts.all(this).size + 1}" }
                Accounts.upsert(this, Account(n, ck))
                runOnUiThread { Toast.makeText(this, "已保存：$n", Toast.LENGTH_SHORT).show(); finish() }
            }.start()
        }
        val top = LinearLayout(this).apply {
            addView(name, LinearLayout.LayoutParams(0, -2, 1f)); addView(save)
        }
        val bar = LinearLayout(this).apply {
            addView(Button(context).apply { text = "百度登录页"; setOnClickListener { w.loadUrl(loginUrl) } })
            addView(Button(context).apply { text = "掘金首页"; setOnClickListener { w.loadUrl(Api.HOME) } })
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top); addView(bar)
            addView(w, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        cm.removeAllCookies { if (!isFinishing && !isDestroyed) w.loadUrl(loginUrl) }
    }

    override fun onPause() {
        if (isFinishing) { web?.stopLoading(); cm.removeAllCookies(null) }
        super.onPause()
    }

    override fun onDestroy() {
        web?.destroy(); web = null
        WebRefresh.uiExit()
        super.onDestroy()
    }
}
