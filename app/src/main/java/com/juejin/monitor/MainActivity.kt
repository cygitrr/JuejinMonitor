package com.juejin.monitor

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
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
    private val ORANGE = 0xFFFF8A00.toInt()
    private val BG = 0xFFF5F6F8.toInt()
    private val GRAY = 0xFF9AA0A6.toInt()
    private val DARK = 0xFF222222.toInt()
    private val GREEN = 0xFF1DB954.toInt()

    private lateinit var status: TextView
    private lateinit var startBtn: TextView
    private lateinit var list: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int, r: Int = 14) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        supportActionBar?.hide()
        window.statusBarColor = ORANGE
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }

        // 顶部橙色头部
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(18)); setBackgroundColor(ORANGE)
        }
        val titleRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        titleRow.addView(TextView(this).apply {
            text = "掘金任务监控"; textSize = 22f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        titleRow.addView(TextView(this).apply {
            text = "⚙"; textSize = 22f; setTextColor(Color.WHITE); setPadding(dp(8), 0, dp(4), 0)
            setOnClickListener { openSettings() }
        })
        header.addView(titleRow)
        status = TextView(this).apply { textSize = 12f; setTextColor(0xDDFFFFFF.toInt()); setPadding(0, dp(6), 0, 0) }
        header.addView(status)
        root.addView(header)

        // 开始/停止 大按钮
        startBtn = TextView(this).apply {
            gravity = Gravity.CENTER; textSize = 16f; typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(14), 0, dp(14))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(16), dp(16), dp(4)) }
            setOnClickListener { toggle() }
        }
        root.addView(startBtn)

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(24)) }
        root.addView(ScrollView(this).apply { addView(list); layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) })
        setContentView(root)
        MonitorService.listener = { render() }
    }

    override fun onResume() { super.onResume(); render() }

    private fun toggle() {
        if (MonitorService.running) stopService(Intent(this, MonitorService::class.java))
        else {
            if (Accounts.all(this).isEmpty()) { openSettings(); return }
            ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java))
            askBattery()
        }
        startBtn.postDelayed({ render() }, 300)
    }

    private fun render() {
        val on = MonitorService.running
        status.text = if (on) MonitorService.status else "未运行 · 点 ⚙ 添加账号和设置"
        startBtn.text = if (on) "停止监控" else "开始监控"
        startBtn.background = round(if (on) Color.WHITE else ORANGE, 24)
        startBtn.setTextColor(if (on) ORANGE else Color.WHITE)

        list.removeAllViews()
        val tasks = MonitorService.last
        if (tasks.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "暂无数据"; gravity = Gravity.CENTER; setTextColor(GRAY); setPadding(0, dp(60), 0, 0)
            }); return
        }
        val w = Prefs.bells(this).toMutableSet()
        for ((acc, ts) in tasks.groupBy { it.account }) {
            val exp = Prefs.expanded(this, acc)
            val n = ts.count { it.total >= maxOf(it.perPkg, 1) }
            // 账号标题行：账号名 + 有数据数 + 展开/隐藏
            val head = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(14), dp(4), dp(8))
                setOnClickListener { Prefs.setExpanded(this@MainActivity, acc, !exp); render() }
            }
            head.addView(TextView(this).apply {
                text = acc; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(DARK)
            })
            head.addView(TextView(this).apply {
                text = "  $n/${ts.size} 有数据"; textSize = 12f; setTextColor(GRAY)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            head.addView(TextView(this).apply {
                text = "打开网页"; textSize = 12f; setTextColor(Color.WHITE)
                setPadding(dp(10), dp(4), dp(10), dp(4)); background = round(ORANGE, 12)
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8), 0) }
                setOnClickListener {
                    startActivity(Intent(this@MainActivity, AccountWebActivity::class.java).putExtra("account", acc))
                }
            })
            head.addView(TextView(this).apply {
                text = if (exp) "隐藏任务 ▲" else "展开任务 ▼"; textSize = 12f; setTextColor(ORANGE)
                setPadding(dp(10), dp(4), dp(10), dp(4)); background = round(0x1AFF8A00, 12)
            })
            list.addView(head)
            if (exp) for (t in ts.sortedByDescending { it.total }) list.addView(card(t, w))
        }
    }

    private fun card(t: Task, w: MutableSet<String>): View {
        val key = t.account + "|" + t.type
        val enough = t.total >= maxOf(t.perPkg, 1)
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; background = round(Color.WHITE)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, dp(8)) }
        }
        val bell = TextView(this).apply { textSize = 16f; setPadding(0, 0, dp(12), 0) }
        fun paintBell() { val on = key in w; bell.text = if (on) "🔔" else "🔕"; bell.alpha = if (on) 1f else 0.35f }
        paintBell()
        row.addView(bell)
        row.addView(TextView(this).apply {
            text = t.name; textSize = 16f; setTextColor(if (enough) DARK else GRAY)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f); maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        row.addView(TextView(this).apply {
            text = t.total.toString(); textSize = 18f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (enough) GREEN else GRAY)
        })
        // 点击：开/关提醒；长按：单独门槛
        row.setOnClickListener {
            if (key in w) w -= key else w += key
            Prefs.setBells(this, w); paintBell()
        }
        row.setOnLongClickListener { editThreshold(t, key); true }
        return row
    }

    private fun editThreshold(t: Task, key: String) {
        val et = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(Prefs.taskMin(this@MainActivity, key).toString()) }
        AlertDialog.Builder(this).setTitle(t.name).setMessage("剩余 ≥ 多少条才提醒（至少一包 ${t.perPkg} 条）").setView(et)
            .setPositiveButton("保存") { _, _ -> et.text.toString().toIntOrNull()?.let { Prefs.setTaskMin(this, key, it) } }
            .setNeutralButton("恢复默认") { _, _ -> Prefs.setTaskMin(this, key, null) }
            .setNegativeButton("取消", null).show()
    }

    /** 设置：账号、刷新间隔、默认门槛、声音 */
    private fun openSettings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        fun label(s: String) = TextView(this).apply { text = s; setTextColor(GRAY); textSize = 13f; setPadding(0, dp(12), 0, dp(2)) }
        box.addView(label("账号（点击切换启用，长按删除）"))
        for (a in Accounts.all(this)) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(CheckBox(this).apply {
                text = a.name; isChecked = a.enabled
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                setOnCheckedChangeListener { _, v -> Accounts.setEnabled(this@MainActivity, a.name, v) }
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity).setMessage("删除账号 ${a.name}？")
                        .setPositiveButton("删除") { _, _ -> Accounts.remove(this@MainActivity, a.name) }
                        .setNegativeButton("取消", null).show(); true }
            })
            // 账号就算登录失效、主页没显示，这里也能进网页手动处理
            row.addView(TextView(this).apply {
                text = "打开网页"; textSize = 13f; setTextColor(Color.WHITE)
                setPadding(dp(12), dp(6), dp(12), dp(6)); background = round(ORANGE, 14)
                setOnClickListener {
                    startActivity(Intent(this@MainActivity, AccountWebActivity::class.java).putExtra("account", a.name))
                }
            })
            box.addView(row)
        }
        box.addView(Button(this).apply { text = "＋ 添加账号"
            setOnClickListener { startActivity(Intent(this@MainActivity, LoginActivity::class.java)) } })
        box.addView(label("刷新间隔（秒）"))
        val iv = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(Prefs.interval(this@MainActivity).toString()) }
        box.addView(iv)
        box.addView(label("默认门槛：剩余 ≥ 多少条提醒（不足一包自动不提醒）"))
        val mv = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(Prefs.minCount(this@MainActivity).toString()) }
        box.addView(mv)
        val snd = CheckBox(this).apply { text = "声音提醒"; isChecked = Prefs.sound(this@MainActivity) }
        box.addView(snd)
        box.addView(label("提示：默认都不提醒；点任务切换成 🔔 才提醒；长按任务单独设门槛"))
        AlertDialog.Builder(this).setTitle("设置").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("保存") { _, _ ->
                Prefs.setInterval(this, iv.text.toString().toIntOrNull() ?: 60)
                Prefs.setMinCount(this, mv.text.toString().toIntOrNull() ?: 1)
                Prefs.setSound(this, snd.isChecked)
                if (MonitorService.running) ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java))
                render()
            }.setNegativeButton("取消", null).show()
    }

    private fun askBattery() {
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName))
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
    }
}
