package com.nextvoice

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*

class VoiceService : Service() {
    private var engine: Engine? = null
    private var last = 0L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (engine != null) return START_STICKY
        val p = getSharedPreferences("p", MODE_PRIVATE)
        val lang = p.getString("lang", "fa") ?: "fa"
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("v", "Voice", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "v")
            .setContentTitle("Next Voice")
            .setContentText("در حال گوش دادن…")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
        State.running.value = true
        State.last.value = "در حال بارگذاری مدل…"

        val e = Engine(this, lang)
        engine = e
        e.start({ text, spk ->
            val c = Cmd.parse(text, lang)
            if (c == 0) return@start
            val mine = Voice.load(p)
            if (p.getBoolean("lock", true) && mine != null) {
                val ok = spk != null && Voice.dist(spk, mine) <= p.getFloat("thr", 0.6f)
                if (!ok) { State.last.value = "صدای دیگران رد شد ✋"; return@start }
            }
            val now = SystemClock.elapsedRealtime()
            if (now - last < 800) return@start
            last = now
            SwipeService.instance?.swipe(c > 0)
            State.last.value = if (c > 0) "بعدی ⬆" else "قبلی ⬇"
        }, { err -> State.last.value = "خطا: $err" })
        State.last.value = "بگو «بعدی» یا «قبلی»"
        return START_STICKY
    }

    override fun onDestroy() {
        engine?.stop(); engine = null
        State.running.value = false
        super.onDestroy()
    }
}
