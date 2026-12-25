package com.juejin.monitor
import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private val orange = 0xFFFF8A00.toInt()
    private val white = -1
    private val gray = 0xFF8A9099.toInt()
    private val dark = 0xFF1F2329.toInt()
    private val green = 0xFF12A150.toInt()
    private lateinit var status: TextView
    private lateinit var startBtn: TextView
    private lateinit var list: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(16).toFloat() }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(12)) }
    private fun label(s: String, size: Float = 15f, color: Int = dark, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun LinearLayout.fill(v: TextView) = addView(v, LinearLayout.LayoutParams(0, -2, 1f))
    private fun LinearLayout.card(v: View) =
        addView(v, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, dp(12)) })
    private fun number(v: Int) = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(v.toString()) }
    private fun service() = Intent(this, MonitorService::class.java)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        supportActionBar?.hide()
        window.statusBarColor = orange
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val root = column().apply { setBackgroundColor(0xFFF5F6F8.toInt()) }
        val header = column().apply { setBackgroundColor(orange); setPadding(dp(4), dp(12), dp(4), dp(8)) }
        header.addView(row().apply {
            fill(label("掘金任务监控", 22f, white, true))
            addView(label("⚙", 24f, white).apply { setOnClickListener { settings() } })
        })
        status = label("", 12f, white).apply { setPadding(dp(16), 0, 0, dp(8)) }
        header.addView(status); root.addView(header)
        startBtn = label("", 16f, white, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(14)); setOnClickListener { toggle() }
        }
        root.addView(startBtn, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(16), dp(16), 0) })
        list = column().apply { setPadding(dp(16), dp(16), dp(16), dp(24)) }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }
    override fun onResume() { super.onResume(); MonitorService.listener = { render() }; render() }
    override fun onPause() { MonitorService.listener = null; super.onPause() }

    private fun toggle() {
        if (MonitorService.running) stopService(service())
        else if (Accounts.all(this).isEmpty()) startActivity(Intent(this, LoginActivity::class.java))
        else {
            ContextCompat.startForegroundService(this, service())
            if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
    }

    private fun render() {
        val on = MonitorService.running
        status.text = if (on) MonitorService.status else "未运行"
        startBtn.text = if (on) "停止监控" else "开始监控"
        startBtn.background = round(if (on) gray else orange)
        list.removeAllViews()
        val bells = Prefs.bells(this)
        for (a in Accounts.all(this)) {
            val tasks = MonitorService.last.filter { it.account == a.name }.sortedByDescending { it.total }
            val open = Prefs.expanded(this, a.name)
            val card = column().apply { background = round(white) }
            card.addView(row().apply {
                val state = if (!a.enabled) "已停用" else MonitorService.accStatus[a.name] ?: "等待刷新"
                fill(label("${if (open) "▾" else "▸"} ${a.name}\n${tasks.count { it.enough }}/${tasks.size} 有数据 · $state", 14f, dark, true))
                addView(label("打开网页", 13f, orange, true).apply {
                    setPadding(dp(8), dp(8), 0, dp(8))
                    setOnClickListener { startActivity(Intent(context, AccountWebActivity::class.java).putExtra("account", a.name)) }
                })
                setOnClickListener { Prefs.setExpanded(context, a.name, !open); render() }
                setOnLongClickListener { manage(a); true }
            })
            if (open) for (t in tasks) card.addView(row().apply {
                val bell = t.key in bells
                addView(label(if (bell) "🔔  " else "🔕  ").apply { alpha = if (bell) 1f else 0.3f })
                fill(label(t.name, 15f, if (t.enough) dark else gray))
                addView(label(t.total.toString(), 18f, if (t.enough) green else gray, true))
                setOnClickListener { Prefs.setBells(context, if (bell) bells - t.key else bells + t.key); render() }
                setOnLongClickListener { threshold(t); true }
            })
            list.card(card)
        }
        list.card(label("＋ 添加账号", 15f, orange, true).apply {
            gravity = Gravity.CENTER; background = round(white); setPadding(0, dp(14), 0, dp(14))
            setOnClickListener { startActivity(Intent(context, LoginActivity::class.java)) }
        })
    }

    private fun manage(a: Account) {
        AlertDialog.Builder(this).setTitle(a.name)
            .setPositiveButton(if (a.enabled) "停用" else "启用") { _, _ -> Accounts.setEnabled(this, a.name, !a.enabled); render() }
            .setNeutralButton("删除") { _, _ -> Accounts.remove(this, a.name); render() }
            .setNegativeButton("取消", null).show()
    }

    private fun threshold(t: Task) {
        val et = number(Prefs.taskMin(this, t.key))
        AlertDialog.Builder(this).setTitle(t.name).setMessage("剩余达到多少条才提醒（至少一包 ${t.perPkg} 条）").setView(et)
            .setPositiveButton("保存") { _, _ -> et.text.toString().toIntOrNull()?.let { Prefs.setTaskMin(this, t.key, it) } }
            .setNeutralButton("恢复默认") { _, _ -> Prefs.setTaskMin(this, t.key, null) }
            .setNegativeButton("取消", null).show()
    }

    private fun settings() {
        val iv = number(Prefs.interval(this)); val min = number(Prefs.minCount(this))
        val snd = CheckBox(this).apply { text = "声音提醒"; isChecked = Prefs.sound(this@MainActivity) }
        val box = column().apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            listOf(label("刷新间隔（秒）"), iv, label("默认提醒门槛（条）"), min, snd).forEach { addView(it) }
        }
        AlertDialog.Builder(this).setTitle("设置").setView(box)
            .setPositiveButton("保存") { _, _ ->
                Prefs.setInterval(this, iv.text.toString().toIntOrNull() ?: 60)
                Prefs.setMinCount(this, min.text.toString().toIntOrNull() ?: 1)
                Prefs.setSound(this, snd.isChecked)
                if (MonitorService.running) ContextCompat.startForegroundService(this, service())
            }.setNegativeButton("取消", null).show()
    }
}
