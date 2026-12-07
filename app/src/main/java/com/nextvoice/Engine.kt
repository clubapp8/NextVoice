package com.nextvoice

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FilterInputStream
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.math.sqrt

object State {
    val running = MutableStateFlow(false)
    /** a message key: loading, ready, next, prev, rejected, lowconf, or "err:<text>" */
    val last = MutableStateFlow("")
    /** small extra detail shown next to the message (e.g. a match score) */
    val info = MutableStateFlow("")
}

class Hit(val cmd: Int, val spk: FloatArray?, val conf: Float, val dur: Float)

object Cmd {
    /** 1 = next, -1 = previous, 0 = nothing */
    fun of(w: String, lang: String): Int = if (lang == "fa") when (w) {
        "بعدی" -> 1
        "قبلی" -> -1
        else -> 0
    } else when (w) {
        "next" -> 1
        "previous", "back" -> -1
        else -> 0
    }
}

object Voice {
    fun dist(a: FloatArray, b: FloatArray): Float {
        var d = 0f; var na = 0f; var nb = 0f
        for (i in 0 until minOf(a.size, b.size)) { d += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
        return 1f - d / (sqrt(na) * sqrt(nb) + 1e-9f)
    }
    fun samples(p: SharedPreferences, key: String): List<FloatArray> =
        p.getString(key, null)?.split(";")?.filter { it.isNotBlank() }
            ?.map { s -> s.split(",").map { it.toFloat() }.toFloatArray() } ?: emptyList()
    fun saveSamples(p: SharedPreferences, key: String, l: List<FloatArray>) =
        p.edit().putString(key, l.joinToString(";") { v -> v.joinToString(",") }).apply()
    fun enrolled(p: SharedPreferences) = samples(p, "vn").isNotEmpty() && samples(p, "vp").isNotEmpty()
    fun clear(p: SharedPreferences) =
        p.edit().remove("vn").remove("vp").remove("voice").putBoolean("lock", false).apply()
    /** mean distance to the 3 closest enrolled samples (lower = more similar) */
    fun score(v: FloatArray, l: List<FloatArray>): Float {
        val d = l.map { dist(v, it) }.sorted()
        return d.take(minOf(3, d.size)).average().toFloat()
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

    fun start(cb: (Hit) -> Unit, err: (String) -> Unit, onReady: () -> Unit = {}) {
        Thread {
            try {
                val m = Model(Models.dir(c, Models.name(lang)).path)
                val s = SpeakerModel(Models.dir(c, Models.SPK).path)
                val words = if (lang == "fa") "[\"بعدی\",\"قبلی\",\"[unk]\"]"
                            else "[\"next\",\"previous\",\"back\",\"[unk]\"]"
                val r = Recognizer(m, 16000f, words)
                r.setSpeakerModel(s)
                r.setWords(true)
                val ss = SpeechService(r, 16000f)
                model = m; spk = s; svc = ss
                if (stopped) { stop(); return@Thread }
                ss.startListening(object : RecognitionListener {
                    override fun onResult(h: String) {
                        val j = JSONObject(h)
                        val arr = j.optJSONArray("result") ?: return
                        val ws = ArrayList<JSONObject>()
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            if (o.optString("word") != "[unk]") ws.add(o)
                        }
                        if (ws.size != 1) return          // exactly one command word, nothing else
                        val o = ws[0]
                        val cmd = Cmd.of(o.optString("word"), lang)
                        if (cmd == 0) return
                        val a = j.optJSONArray("spk")
                        val v = a?.let { x -> FloatArray(x.length()) { i -> x.getDouble(i).toFloat() } }
                        cb(Hit(cmd, v, o.optDouble("conf", 1.0).toFloat(),
                            (o.optDouble("end", 0.0) - o.optDouble("start", 0.0)).toFloat()))
                    }
                    override fun onPartialResult(h: String?) {}
                    override fun onFinalResult(h: String?) {}
                    override fun onError(e: Exception?) { err(e?.message ?: "error") }
                    override fun onTimeout() {}
                })
                onReady()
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
