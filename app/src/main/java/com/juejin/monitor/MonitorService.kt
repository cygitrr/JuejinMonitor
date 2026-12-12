package com.juejin.monitor

import android.app.*
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.*
import androidx.core.app.NotificationCompat

/** 前台服务 + 局部唤醒锁：切后台、熄屏都持续轮询 */
class MonitorService : Service() {
    companion object {
        var last: List<Task> = emptyList(); var status = "未启动"; var running = false
        val accStatus = LinkedHashMap<String, String>()
        var listener: (() -> Unit)? = null
        const val CH_RUN = "run"; const val CH_ALERT = "alert_v1"
    }
    private lateinit var thread: HandlerThread
    private lateinit var h: Handler
    private var wl: PowerManager.WakeLock? = null
    private val prevTotals = HashMap<String, Int>()
    private val reloginCount = HashMap<String, Int>()

    override fun onBind(i: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_RUN, "后台监控", NotificationManager.IMPORTANCE_LOW))
        val alert = NotificationChannel(CH_ALERT, "有数据提醒", NotificationManager.IMPORTANCE_HIGH)
        alert.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        alert.enableVibration(true); alert.vibrationPattern = longArrayOf(0, 600, 300, 600)
        alert.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        nm.createNotificationChannel(alert)
        wl = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "juejin:monitor").apply { acquire() }
        thread = HandlerThread("poll").apply { start() }; h = Handler(thread.looper)
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        startForeground(1, ongoing("监控中…"))
        running = true
        h.removeCallbacksAndMessages(null); h.post(poll)
        return START_STICKY
    }

    private val poll = object : Runnable {
        override fun run() {
            val all = mutableListOf<Task>(); val hits = mutableListOf<Task>()
            val bells = Prefs.bells(this@MonitorService)
            val accs = Accounts.all(this@MonitorService).filter { it.enabled }
            accStatus.keys.retainAll(accs.map { it.name }.toSet())
            for (a in accs) {
                try {
                    // 被电脑端挤下线时自动点「确认」重新登录
                    val (ck, relogged) = Api.ensureLogin(a.cookie)
                    if (ck != a.cookie) Accounts.upsert(this@MonitorService, a.copy(cookie = ck))
                    if (relogged) reloginCount[a.name] = (reloginCount[a.name] ?: 0) + 1
                    val tasks = Api.fetchTasks(a.name, ck)
                    all += tasks
                    for (t in tasks) {
                        val key = a.name + "|" + t.type
                        // 从「低于门槛」跨到「≥门槛」才提醒一次
                        // 不够一个任务包就不提醒
                        val th = maxOf(Prefs.taskMin(this@MonitorService, key), t.perPkg, 1)
                        if (t.unlocked && t.total >= th && key in bells && (prevTotals[key] ?: 0) < th) hits += t
                        prevTotals[key] = t.total
                    }
                    accStatus[a.name] = (if ((reloginCount[a.name] ?: 0) > 0) "已自动重登 ${reloginCount[a.name]} 次，" else "") + "正常，${tasks.size} 个任务，有数据 ${tasks.count { it.total > 0 }} 个"
                } catch (e: Api.NotLoggedIn) { accStatus[a.name] = "⚠ 登录失效，请删除后重新添加" }
                catch (e: Exception) { accStatus[a.name] = "刷新失败：${e.message}" }
                Thread.sleep(800)   // 账号之间稍微错开
            }
            last = all
            if (hits.isNotEmpty()) alert(hits)
            status = "监控中 · " + android.text.format.DateFormat.format("HH:mm:ss", System.currentTimeMillis()) + " 已刷新"
            getSystemService(NotificationManager::class.java).notify(1, ongoing(status))
            Handler(Looper.getMainLooper()).post { listener?.invoke() }
            h.postDelayed(this, Prefs.interval(this@MonitorService) * 1000L)
        }
    }

    private fun alert(hits: List<Task>) {
        val text = hits.joinToString("\n") { "${it.name}  ${it.total}" + if (it.account.isNotEmpty()) "（${it.account}）" else "" }
        val b = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("掘金任务有数据了！").setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openApp()).setAutoCancel(true)
            .setFullScreenIntent(openApp(), true)   // 熄屏时点亮屏幕
        if (!Prefs.sound(this)) b.setSilent(true)
        getSystemService(NotificationManager::class.java).notify(2, b.build())
        if (Prefs.sound(this)) RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))?.play()
    }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun ongoing(t: String) = NotificationCompat.Builder(this, CH_RUN)
        .setSmallIcon(android.R.drawable.ic_popup_sync).setContentTitle("掘金任务监控")
        .setContentText(t).setOngoing(true).setContentIntent(openApp()).build()

    override fun onDestroy() {
        running = false; status = "已停止"
        h.removeCallbacksAndMessages(null); thread.quitSafely(); wl?.release()
        super.onDestroy()
    }
}
