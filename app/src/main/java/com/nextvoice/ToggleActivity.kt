package com.nextvoice

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast

/** Invisible activity used by the shortcut and the Quick Settings tile: starts or stops listening. */
class ToggleActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val p = getSharedPreferences("p", MODE_PRIVATE)
        val i = Intent(this, VoiceService::class.java)
        val wordsOk = if (p.getString("mode", "custom") == "custom") Tpl.has(this)
                      else Models.ready(this, p.getString("lang", "fa") ?: "fa")
        when {
            State.running.value -> stopService(i)
            SwipeService.instance == null || !wordsOk ||
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> {
                Toast.makeText(this, Str.get(p.getString("ui", "en") ?: "en", "need_setup"), Toast.LENGTH_LONG).show()
                startActivity(Intent(this, MainActivity::class.java))
            }
            else -> startForegroundService(i)
        }
        finish()
    }
}
