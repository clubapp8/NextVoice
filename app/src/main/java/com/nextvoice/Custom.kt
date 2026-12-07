package com.nextvoice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.*

/** Small speech front-end: log-mel -> 12 cepstral coefficients per 10 ms frame. */
object Dsp {
    const val SR = 16000
    const val WIN = 400
    const val HOP = 160
    const val NFFT = 512
    const val NMEL = 24
    const val NCEP = 12

    private val window = FloatArray(WIN) { (0.54 - 0.46 * cos(2.0 * PI * it / (WIN - 1))).toFloat() }
    private val fb: Array<FloatArray> = melBank()
    private val dct = Array(NCEP) { k -> FloatArray(NMEL) { n -> cos(PI * (k + 1) * (n + 0.5) / NMEL).toFloat() } }

    private fun melBank(): Array<FloatArray> {
        fun mel(f: Double) = 2595.0 * log10(1.0 + f / 700.0)
        fun inv(m: Double) = 700.0 * (10.0.pow(m / 2595.0) - 1.0)
        val lo = mel(100.0)
        val hi = mel(7600.0)
        val pts = IntArray(NMEL + 2) { i -> floor((NFFT + 1) * inv(lo + (hi - lo) * i / (NMEL + 1)) / SR).toInt() }
        return Array(NMEL) { m ->
            val f = FloatArray(NFFT / 2 + 1)
            val a = pts[m]; val b = pts[m + 1]; val c = pts[m + 2]
            if (b > a) for (k in a until b) f[k] = (k - a).toFloat() / (b - a)
            if (c > b) for (k in b..c) if (k < f.size) f[k] = (c - k).toFloat() / (c - b)
            f
        }
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val xr = re[i + k + len / 2]; val xi = im[i + k + len / 2]
                    val vr = xr * cr - xi * ci
                    val vi = xr * ci + xi * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** x = WIN raw samples. Returns (cepstrum, energy in dB). */
    fun frame(x: FloatArray): Pair<FloatArray, Float> {
        var e = 0f
        for (v in x) e += v * v
        val db = 10f * log10(e / WIN + 1f)
        val re = FloatArray(NFFT)
        val im = FloatArray(NFFT)
        for (i in 0 until WIN) {
            val p = if (i > 0) x[i - 1] else 0f
            re[i] = (x[i] - 0.97f * p) * window[i]
        }
        fft(re, im)
        val mel = FloatArray(NMEL)
        for (m in 0 until NMEL) {
            var s = 0f
            val f = fb[m]
            for (k in f.indices) if (f[k] != 0f) s += f[k] * (re[k] * re[k] + im[k] * im[k])
            mel[m] = ln(s + 1f)
        }
        val cep = FloatArray(NCEP) { k ->
            var s = 0f
            for (n in 0 until NMEL) s += dct[k][n] * mel[n]
            s
        }
        return cep to db
    }

    /** Per-utterance mean/variance normalisation (removes volume and mic colouring). */
    fun normalize(f: List<FloatArray>): Array<FloatArray> {
        val t = f.size
        val mean = FloatArray(NCEP)
        val sd = FloatArray(NCEP)
        for (r in f) for (k in 0 until NCEP) mean[k] += r[k] / t
        for (r in f) for (k in 0 until NCEP) { val d = r[k] - mean[k]; sd[k] += d * d / t }
        for (k in 0 until NCEP) sd[k] = sqrt(sd[k]) + 1e-3f
        return Array(t) { i -> FloatArray(NCEP) { k -> (f[i][k] - mean[k]) / sd[k] } }
    }

    private fun dist(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (k in a.indices) { val d = a[k] - b[k]; s += d * d }
        return sqrt(s)
    }

    /** Dynamic time warping distance, normalised by path length. */
    fun dtw(a: Array<FloatArray>, b: Array<FloatArray>): Float {
        val n = a.size
        val m = b.size
        val inf = 1e9f
        val w = maxOf(abs(n - m), maxOf(n, m) * 2 / 5) + 1
        var prev = FloatArray(m + 1) { inf }
        var cur = FloatArray(m + 1) { inf }
        prev[0] = 0f
        for (i in 1..n) {
            java.util.Arrays.fill(cur, inf)
            val jl = maxOf(1, i - w)
            val jh = minOf(m, i + w)
            for (j in jl..jh) {
                val best = minOf(prev[j - 1], minOf(prev[j], cur[j - 1]))
                cur[j] = dist(a[i - 1], b[j - 1]) + best
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[m] / (n + m)
    }
}

/** Voice-activity detection: cuts the microphone stream into single utterances. */
class Segmenter(private val onUtt: (Array<FloatArray>) -> Unit) {
    private val ring = FloatArray(Dsp.WIN)
    private val tmp = FloatArray(Dsp.WIN)
    private var pos = 0
    private var n = 0L
    private var noise = 0f
    private val calib = ArrayList<Float>()
    private val pre = ArrayDeque<FloatArray>()
    private var inSpeech = false
    private var trig = 0
    private var sil = 0
    private val utt = ArrayList<FloatArray>()

    fun feed(b: ShortArray, len: Int) {
        for (i in 0 until len) {
            ring[pos] = b[i].toFloat()
            pos = (pos + 1) % ring.size
            n++
            if (n >= Dsp.WIN && (n - Dsp.WIN) % Dsp.HOP == 0L) {
                for (k in 0 until Dsp.WIN) tmp[k] = ring[(pos + k) % Dsp.WIN]
                val (cep, db) = Dsp.frame(tmp)
                onFrame(cep, db)
            }
        }
    }

    private fun onFrame(cep: FloatArray, db: Float) {
        if (calib.size < 30) {
            calib.add(db)
            if (calib.size == 30) {
                val s = calib.sorted()
                noise = s.take(15).average().toFloat()
            }
            return
        }
        pre.addLast(cep)
        if (pre.size > 13) pre.removeFirst()
        if (!inSpeech) {
            val loud = db > noise + 8f && db > 35f
            if (loud) trig++ else { trig = 0; noise = 0.97f * noise + 0.03f * db }
            if (trig >= 3) { inSpeech = true; utt.clear(); utt.addAll(pre); sil = 0 }
        } else {
            utt.add(cep)
            if (db < noise + 6f) sil++ else sil = 0
            if (sil >= 20) finish()
            else if (utt.size > 150) {           // too long: probably continuous noise or music
                inSpeech = false; trig = 0; utt.clear(); pre.clear()
                noise = db - 8f
            }
        }
    }

    private fun finish() {
        val end = utt.size - maxOf(0, sil - 4)
        val frames = utt.subList(0, end).toList()
        inSpeech = false; trig = 0; sil = 0; utt.clear(); pre.clear()
        if (frames.size >= 20) onUtt(Dsp.normalize(frames))
    }
}

/** Reads the microphone and emits one feature matrix per spoken word. */
class Recorder(
    private val onUtt: (Array<FloatArray>) -> Unit,
    private val onErr: (String) -> Unit,
    private val onReady: () -> Unit = {}
) {
    @Volatile private var run = false

    fun start() {
        run = true
        Thread {
            var rec: AudioRecord? = null
            try {
                val min = AudioRecord.getMinBufferSize(Dsp.SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                rec = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, Dsp.SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 16000)
                )
                if (rec.state != AudioRecord.STATE_INITIALIZED) { onErr("microphone"); return@Thread }
                rec.startRecording()
                onReady()
                val seg = Segmenter(onUtt)
                val buf = ShortArray(800)
                while (run) {
                    val r = rec.read(buf, 0, buf.size)
                    if (r < 0) break
                    if (r > 0) seg.feed(buf, r)
                }
            } catch (e: Throwable) {
                onErr(e.message ?: "error")
            } finally {
                try { rec?.stop() } catch (_: Throwable) {}
                try { rec?.release() } catch (_: Throwable) {}
            }
        }.start()
    }

    fun stop() { run = false }
}

/** Compares an utterance with the recorded templates of each command. */
class Matcher(private val t: Map<Int, List<Array<FloatArray>>>, tol: Float) {
    private val thr = HashMap<Int, Float>()
    /** How far the last utterance was from the closest word, relative to the limit (1.0 = right at the limit). */
    @Volatile var info = ""

    init {
        for ((c, l) in t) {
            if (l.size < 3) continue
            val loo = l.indices.map { i -> l.indices.filter { it != i }.minOf { j -> Dsp.dtw(l[i], l[j]) } }
            val m = loo.average().toFloat()
            var v = 0f
            for (x in loo) v += (x - m) * (x - m)
            val sd = sqrt(v / loo.size)
            thr[c] = m + tol * maxOf(sd, 0.25f * m)
        }
    }

    /** 1 / -1 = command, 2 = near miss, 0 = nothing */
    fun match(u: Array<FloatArray>): Int {
        val sc = HashMap<Int, Float>()
        for ((c, l) in t) if (thr.containsKey(c)) sc[c] = l.minOf { Dsp.dtw(u, it) }
        var best = 0
        var bs = Float.MAX_VALUE
        for ((c, s) in sc) if (s < bs) { bs = s; best = c }
        if (best == 0) return 0
        var other = Float.MAX_VALUE
        for ((c, s) in sc) if (c != best && s < other) other = s
        val th = thr[best] ?: return 0
        info = "%.2f".format(bs / th)
        return when {
            bs <= th && other >= bs * 1.02f -> best
            bs <= th * 1.6f -> 2
            else -> 0
        }
    }
}

/** Stored recordings of the user's own words. */
object Tpl {
    private fun f(c: Context, cmd: Int) = File(c.filesDir, if (cmd > 0) "tpl_next.bin" else "tpl_prev.bin")

    fun save(c: Context, cmd: Int, l: List<Array<FloatArray>>) {
        DataOutputStream(f(c, cmd).outputStream().buffered()).use { o ->
            o.writeInt(l.size)
            for (u in l) { o.writeInt(u.size); for (r in u) for (x in r) o.writeFloat(x) }
        }
    }

    fun load(c: Context, cmd: Int): List<Array<FloatArray>> {
        val file = f(c, cmd)
        if (!file.exists()) return emptyList()
        return try {
            DataInputStream(file.inputStream().buffered()).use { i ->
                List(i.readInt()) { Array(i.readInt()) { FloatArray(Dsp.NCEP) { i.readFloat() } } }
            }
        } catch (e: Exception) { emptyList() }
    }

    fun has(c: Context) = f(c, 1).exists() && f(c, -1).exists()
}
