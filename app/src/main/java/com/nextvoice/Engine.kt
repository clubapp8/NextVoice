package com.nextvoice

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.math.sqrt

object State {
    val running = kotlinx.coroutines.flow.MutableStateFlow(false)
    val last = kotlinx.coroutines.flow.MutableStateFlow("")
}

object Cmd {
    /** 1 = next, -1 = previous, 0 = nothing */
    fun parse(t: String, lang: String): Int = if (lang == "fa") when {
        t.contains("قبلی") -> -1
        t.contains("بعدی") -> 1
        else -> 0
    } else when {
        t.contains("previous") || t.contains("back") -> -1
        t.contains("next") -> 1
        else -> 0
    }
}

object Voice {
    fun dist(a: FloatArray, b: FloatArray): Float {
        var d = 0f; var na = 0f; var nb = 0f
        for (i in 0 until minOf(a.size, b.size)) { d += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
        return 1f - d / (sqrt(na) * sqrt(nb) + 1e-9f)
    }
    fun load(p: SharedPreferences): FloatArray? =
        p.getString("voice", null)?.split(",")?.map { it.toFloat() }?.toFloatArray()
    fun save(p: SharedPreferences, v: FloatArray) =
        p.edit().putString("voice", v.joinToString(",")).apply()
    fun average(l: List<FloatArray>): FloatArray {
        val o = FloatArray(l[0].size)
        l.forEach { v -> for (i in o.indices) o[i] += v[i] / l.size }
        return o
    }
}

object Models {
    const val SPK = "vosk-model-spk-0.4"
    fun name(lang: String) = if (lang == "fa") "vosk-model-small-fa-0.42" else "vosk-model-small-en-us-0.15"
    fun dir(c: Context, n: String) = File(c.filesDir, "models/$n")
    fun ready(c: Context, lang: String) = dir(c, name(lang)).exists() && dir(c, SPK).exists()

    fun download(c: Context, lang: String, onProgress: (Int) -> Unit) {
        val items = listOf(name(lang), SPK).filter { !dir(c, it).exists() }
        val root = File(c.filesDir, "models").apply { mkdirs() }
        items.forEachIndexed { idx, n ->
            val conn = URL("https://alphacephei.com/vosk/models/$n.zip").openConnection()
            conn.connectTimeout = 15000
            val total = maxOf(conn.contentLengthLong, 1L)
            var read = 0L
            val ins = object : FilterInputStream(conn.getInputStream()) {
                override fun read(b: ByteArray, o: Int, l: Int): Int {
                    val r = super.read(b, o, l)
                    if (r > 0) { read += r; onProgress(((idx + read.toFloat() / total) / items.size * 100).toInt()) }
                    return r
                }
            }
            val tmp = File(root, "tmp_$n").apply { deleteRecursively(); mkdirs() }
            ZipInputStream(ins.buffered()).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    val f = File(tmp, e.name)
                    if (!f.canonicalPath.startsWith(tmp.canonicalPath)) throw SecurityException("bad zip")
                    if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
                    e = z.nextEntry
                }
            }
            File(tmp, n).renameTo(dir(c, n))
            tmp.deleteRecursively()
        }
    }
}

class Engine(private val c: Context, private val lang: String) {
    private var model: Model? = null
    private var spk: SpeakerModel? = null
    private var svc: SpeechService? = null
    @Volatile private var stopped = false

    fun start(cb: (String, FloatArray?) -> Unit, err: (String) -> Unit) {
        Thread {
            try {
                val m = Model(Models.dir(c, Models.name(lang)).path)
                val s = SpeakerModel(Models.dir(c, Models.SPK).path)
                val words = if (lang == "fa") "[\"بعدی\",\"قبلی\",\"[unk]\"]"
                            else "[\"next\",\"previous\",\"back\",\"[unk]\"]"
                val r = Recognizer(m, 16000f, words)
                r.setSpeakerModel(s)
                val ss = SpeechService(r, 16000f)
                model = m; spk = s; svc = ss
                if (stopped) { stop(); return@Thread }
                ss.startListening(object : RecognitionListener {
                    override fun onResult(h: String) {
                        val j = JSONObject(h)
                        val t = j.optString("text")
                        if (t.isBlank()) return
                        val a = j.optJSONArray("spk")
                        cb(t, a?.let { x -> FloatArray(x.length()) { i -> x.getDouble(i).toFloat() } })
                    }
                    override fun onPartialResult(h: String?) {}
                    override fun onFinalResult(h: String?) {}
                    override fun onError(e: Exception?) { err(e?.message ?: "error") }
                    override fun onTimeout() {}
                })
            } catch (e: Throwable) { err(e.message ?: "error") }
        }.start()
    }

    fun stop() {
        stopped = true
        try { svc?.stop(); svc?.shutdown() } catch (_: Throwable) {}
        try { spk?.close(); model?.close() } catch (_: Throwable) {}
        svc = null; spk = null; model = null
    }
}
