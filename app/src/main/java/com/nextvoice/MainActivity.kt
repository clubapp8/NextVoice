package com.nextvoice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val BG = Color(0xFF0F0F1A)
private val CARD = Color(0xFF1A1A2E)
private val GRAD = Brush.linearGradient(listOf(Color(0xFF6C4DFF), Color(0xFF2D9CFF)))
private val DIM = Color(0xFF9A9AB5)
private const val NEED = 6
private const val GITHUB = "https://github.com/clubapp8/NextVoice"

class MainActivity : ComponentActivity() {
    private val accOn = mutableStateOf(false)
    override fun onResume() { super.onResume(); accOn.value = SwipeService.instance != null }
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF6C4DFF))) {
                    Screen(accOn.value)
                }
            }
        }
    }
}

@Composable
fun CardBox(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CARD).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp), content = content
)

@Composable
fun Pill(text: String, sel: Boolean, onClick: () -> Unit) = Box(
    Modifier.clip(RoundedCornerShape(50)).then(
        if (sel) Modifier.background(GRAD) else Modifier.background(Color(0xFF2A2A44))
    ).clickable { onClick() }.padding(horizontal = 20.dp, vertical = 10.dp)
) { Text(text, color = Color.White, fontWeight = FontWeight.Medium) }

@Composable
fun Screen(acc: Boolean) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("p", 0) }
    var lang by remember { mutableStateOf(prefs.getString("lang", "fa")!!) }
    var lock by remember { mutableStateOf(prefs.getBoolean("lock", true)) }
    var thr by remember { mutableStateOf(prefs.getFloat("thr", 0.6f)) }
    var hasVoice by remember { mutableStateOf(prefs.getString("voice", null) != null) }
    var dl by remember { mutableStateOf(-1) }
    var enrollN by remember { mutableStateOf(-1) }
    var eng by remember { mutableStateOf<Engine?>(null) }
    val vecs = remember { mutableListOf<FloatArray>() }
    val ready = remember(lang, dl) { Models.ready(ctx, lang) }
    val running by State.running.collectAsState()
    val last by State.last.collectAsState()

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    fun micOk() = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun askPerm() = perm.launch(
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Manifest.permission.RECORD_AUDIO)
    )
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()

    fun toggle() {
        if (running) { ctx.stopService(Intent(ctx, VoiceService::class.java)); return }
        when {
            enrollN >= 0 -> toast("اول ثبت صدا تموم بشه")
            !acc -> toast("اول دسترسی Accessibility رو فعال کن")
            !ready -> toast("اول مدل صدا رو دانلود کن")
            !micOk() -> askPerm()
            else -> ctx.startForegroundService(Intent(ctx, VoiceService::class.java))
        }
    }

    fun startEnroll() {
        when {
            running -> { toast("اول گوش دادن رو متوقف کن"); return }
            !ready -> { toast("اول مدل صدا رو دانلود کن"); return }
            !micOk() -> { askPerm(); return }
        }
        vecs.clear(); enrollN = 0
        val e = Engine(ctx, lang); eng = e
        e.start({ text, spk ->
            if (Cmd.parse(text, lang) != 0 && spk != null && enrollN >= 0) {
                vecs.add(spk); enrollN = vecs.size
                if (vecs.size >= NEED) {
                    Voice.save(prefs, Voice.average(vecs)); hasVoice = true
                    enrollN = -1; e.stop(); eng = null
                }
            }
        }, { err -> State.last.value = "خطا: $err"; enrollN = -1 })
    }

    val pulse by rememberInfiniteTransition(label = "p").animateFloat(
        1f, 1.1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "s"
    )

    Column(
        Modifier.fillMaxSize().background(BG).verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        Text("Next Voice", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text("با صدات اسکرول کن", color = DIM)
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.size(170.dp).scale(if (running) pulse else 1f).clip(CircleShape)
                .then(if (running) Modifier.background(GRAD) else Modifier.background(Color(0xFF2A2A44)))
                .clickable { toggle() },
            contentAlignment = Alignment.Center
        ) { Text(if (running) "⏹" else "🎙", fontSize = 56.sp) }
        Text(
            if (last.isNotEmpty()) last else "برای شروع بزن", color = Color.White,
            fontSize = 18.sp, textAlign = TextAlign.Center
        )

        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("۱) دسترسی Accessibility", color = Color.White, fontWeight = FontWeight.Bold)
                    Text(if (acc) "فعال ✓" else "غیرفعال", color = DIM)
                }
                if (!acc) Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("فعال کن") }
            }
        }

        CardBox {
            Text("۲) زبان و مدل صدا", color = Color.White, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("فارسی", lang == "fa") { if (!running) { lang = "fa"; prefs.edit().putString("lang", "fa").apply() } }
                Pill("English", lang == "en") { if (!running) { lang = "en"; prefs.edit().putString("lang", "en").apply() } }
            }
            when {
                dl >= 0 -> {
                    LinearProgressIndicator(progress = dl / 100f, modifier = Modifier.fillMaxWidth())
                    Text("در حال دانلود… $dl٪", color = DIM)
                }
                ready -> Text("مدل آماده است ✓ (بدون نیاز به اینترنت)", color = DIM)
                else -> Button(onClick = {
                    dl = 0
                    Thread {
                        try { Models.download(ctx, lang) { dl = it } }
                        catch (e: Exception) { State.last.value = "دانلود ناموفق: ${e.message}" }
                        dl = -1
                    }.start()
                }) { Text("دانلود مدل (حدود ۶۰ مگابایت)") }
            }
        }

        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("۳) فقط صدای من", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("صدای بقیه رد می‌شه", color = DIM)
                }
                Switch(checked = lock, onCheckedChange = { lock = it; prefs.edit().putBoolean("lock", it).apply() })
            }
            if (enrollN >= 0) {
                LinearProgressIndicator(progress = enrollN / NEED.toFloat(), modifier = Modifier.fillMaxWidth())
                Text("بگو «${if (lang == "fa") "بعدی" else "next"}» و «${if (lang == "fa") "قبلی" else "previous"}» به‌صورت مجزا… ($enrollN از $NEED)", color = Color.White)
                OutlinedButton(onClick = { eng?.stop(); eng = null; enrollN = -1 }) { Text("لغو") }
            } else {
                Button(onClick = { startEnroll() }) { Text(if (hasVoice) "ثبت دوباره‌ی صدای من" else "ثبت صدای من") }
                if (hasVoice) Text("صدای تو ثبت شده ✓", color = DIM)
            }
            Text("حساسیت: ${"%.2f".format(thr)}  (کمتر = سخت‌گیرتر)", color = DIM)
            Slider(value = thr, valueRange = 0.3f..0.9f,
                onValueChange = { thr = it; prefs.edit().putFloat("thr", it).apply() })
        }
        val ver = remember { try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { "" } }
        OutlinedButton(onClick = {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(GITHUB)))
        }) { Text("GitHub ↗") }
        Text("Next Voice v$ver", color = DIM, fontSize = 13.sp)
        Spacer(Modifier.height(24.dp))
    }
}
