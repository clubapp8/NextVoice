package com.nextvoice

import android.app.*
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import android.service.quicksettings.TileService

class VoiceService : Service() {
    private var engine: Engine? = null
    private var rec: Recorder? = null
    private var started = false
    private var last = 0L
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (started) return START_STICKY
        started = true
        val p = getSharedPreferences("p", MODE_PRIVATE)
        val ui = p.getString("ui", "en") ?: "en"
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("v", "Voice", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "v")
            .setContentTitle("Next Voice")
            .setContentText(Str.get(ui, "notif"))
            .setSmallIcon(R.drawable.ic_tile)
            .build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
        State.running.value = true
        State.last.value = "loading"
        refreshTile()

        if (p.getString("mode", "custom") == "custom") startCustom(p, ui) else startBuiltIn(p)
        return START_STICKY
    }

    private fun swipeOnMain(next: Boolean) = main.post { SwipeService.instance?.swipe(next) }

    private fun coolOk(p: android.content.SharedPreferences): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - last < (p.getFloat("cool", 0.9f) * 1000).toLong()) return false
        last = now
        return true
    }

    /** The user's own recorded words (template matching, no model needed). */
    private fun startCustom(p: android.content.SharedPreferences, ui: String) {
        val tn = Tpl.load(this, 1)
        val tp = Tpl.load(this, -1)
        if (tn.size < 3 || tp.size < 3) {
            State.last.value = "err:" + Str.get(ui, "need_words")
            stopSelf()
            return
        }
        val matcher = Matcher(mapOf(1 to tn, -1 to tp), p.getFloat("tol", 3.5f))
        val r = Recorder({ u ->
            val m = matcher.match(u)
            State.info.value = matcher.info
            when (m) {
                1, -1 -> if (coolOk(p)) {
                    swipeOnMain(m > 0)
                    State.last.value = if (m > 0) "next" else "prev"
                }
                2 -> State.last.value = "lowconf"
                else -> State.last.value = "nomatch"
            }
        }, { err -> State.last.value = "err:$err" }, { State.last.value = "ready" })
        rec = r
        r.start()
    }

    /** Preset words recognised by the Vosk model. */
    private fun startBuiltIn(p: android.content.SharedPreferences) {
        val lang = p.getString("lang", "fa") ?: "fa"
        val e = Engine(this, lang)
        engine = e
        e.start({ h ->
            if (h.conf < p.getFloat("conf", 0.8f)) { State.last.value = "lowconf"; return@start }
            if (h.dur < 0.12f || h.dur > 1.6f) { State.last.value = "lowconf"; return@start }
            if (p.getBoolean("lock", false)) {
                val s = Voice.samples(p, if (h.cmd > 0) "vn" else "vp")
                if (s.isNotEmpty()) {
                    val ok = h.spk != null && Voice.score(h.spk, s) <= p.getFloat("thr", 0.6f)
                    if (!ok) { State.last.value = "rejected"; return@start }
                }
            }
            if (!coolOk(p)) return@start
            SwipeService.instance?.swipe(h.cmd > 0)
            State.last.value = if (h.cmd > 0) "next" else "prev"
        }, { err -> State.last.value = "err:$err" }, { State.last.value = "ready" })
    }

    private fun refreshTile() =
        TileService.requestListeningState(this, ComponentName(this, ListenTile::class.java))

    override fun onDestroy() {
        engine?.stop(); engine = null
        rec?.stop(); rec = null
        State.running.value = false
        if (!State.last.value.startsWith("err:")) State.last.value = ""
        refreshTile()
        super.onDestroy()
    }
}
