package com.juejin.monitor
import android.app.*
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.*
import androidx.core.app.NotificationCompat
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class MonitorService : Service() {
    companion object {
        @Volatile var last = emptyList<Task>()
        @Volatile var accStatus = emptyMap<String, String>()
        @Volatile var status = "启动中…"
        @Volatile var running = false
        var listener: (() -> Unit)? = null
        const val CH_RUN = "run"; const val CH_ALERT = "alert_v1"
    }
    private val io = Executors.newFixedThreadPool(4)
    private val thread = HandlerThread("poll").apply { start() }
    private val h by lazy { Handler(thread.looper) }
    private val ui = Handler(Looper.getMainLooper())
    private val alerted = HashSet<String>()
    private lateinit var wl: PowerManager.WakeLock
    private val nm by lazy { getSystemService(NotificationManager::class.java) }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        nm.createNotificationChannel(NotificationChannel(CH_RUN, "后台监控", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, "有数据提醒", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 600, 300, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        wl = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "juejin:monitor")
        wl.acquire()
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        startForeground(1, ongoing())
        running = true
        h.removeCallbacks(poll); h.post(poll)
        listener?.invoke()
        return START_STICKY
    }

    private val poll = object : Runnable {
        override fun run() {
            runCatching { refresh() }
            if (running) { h.removeCallbacks(this); h.postDelayed(this, Prefs.interval(this@MonitorService) * 1000L) }
        }
    }

    private fun refresh() {
        val accs = Accounts.all(this).filter { it.enabled }
        val results = io.invokeAll(accs.map { a -> Callable { a to runCatching { Api.fetch(a.name, a.cookie) } } }).map { it.get() }
        if (!running) return
        val all = mutableListOf<Task>(); val states = HashMap<String, String>()
        for ((a, r) in results) r.onSuccess { (tasks, ck) ->
            Accounts.updateCookie(this, a, ck); all += tasks; states[a.name] = "正常"
        }.onFailure { e ->
            all += last.filter { it.account == a.name }   // 保留上次数据
            states[a.name] = if (e is Api.NotLoggedIn) "⚠ 已退出，请重新添加" else "暂未获取到，下轮重试"
        }
        last = all; accStatus = states
        val bells = Prefs.bells(this)
        val hits = all.filter { t ->
            val ok = t.unlocked && t.key in bells && t.total >= maxOf(Prefs.taskMin(this, t.key), t.perPkg, 1)
            if (!ok) alerted.remove(t.key)
            ok && alerted.add(t.key)
        }
        if (hits.isNotEmpty()) alert(hits)
        status = "监控中 · ${android.text.format.DateFormat.format("HH:mm:ss", System.currentTimeMillis())} 已刷新"
        nm.notify(1, ongoing())
        ui.post { listener?.invoke() }
    }

    private fun alert(hits: List<Task>) {
        val text = hits.joinToString("\n") { "${it.name}  ${it.total}（${it.account}）" }
        nm.notify(2, NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle("掘金任务有数据了！")
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openApp()).setFullScreenIntent(openApp(), true).setAutoCancel(true)
            .setSilent(!Prefs.sound(this)).build())
    }
    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun ongoing() = NotificationCompat.Builder(this, CH_RUN)
        .setSmallIcon(android.R.drawable.ic_popup_sync).setContentTitle("掘金任务监控")
        .setContentText(status).setOngoing(true).setContentIntent(openApp()).build()

    override fun onDestroy() {
        running = false; status = "启动中…"
        h.removeCallbacksAndMessages(null); thread.quitSafely(); io.shutdownNow(); wl.release()
        listener?.invoke()
        super.onDestroy()
    }
}
