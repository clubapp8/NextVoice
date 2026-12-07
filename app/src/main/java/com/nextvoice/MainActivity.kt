package com.nextvoice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon as GIcon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val BG = Color(0xFF0B0B0F)
private val SURFACE = Color(0xFF15151B)
private val LINE = Color(0xFF26262F)
private val ACCENT = Color(0xFF7C83FF)
private val TEXT = Color(0xFFF2F2F5)
private val DIM = Color(0xFF8E8E9A)
private val OK = Color(0xFF34D399)
private val WARN = Color(0xFFFBBF24)
private const val GITHUB = "https://github.com/clubapp8/NextVoice"
private const val PER = 5   // samples per command for the built-in "only my voice" setup

fun toast(ctx: Context, s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
fun micOk(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

class MainActivity : ComponentActivity() {
    private val accOn = mutableStateOf(false)
    override fun onResume() { super.onResume(); accOn.value = SwipeService.instance != null }
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContent { App(accOn.value) }
    }
}

@Composable
fun App(acc: Boolean) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("p", 0) }
    var ui by remember { mutableStateOf(prefs.getString("ui", "en")!!) }
    var page by remember { mutableStateOf(if (prefs.contains("ui")) "home" else "welcome") }
    var dl by remember { mutableStateOf(-1) }
    val t: (String) -> String = { Str.get(ui, it) }
    val setUi: (String) -> Unit = { ui = it; prefs.edit().putString("ui", it).apply() }
    BackHandler(page != "home" && page != "welcome") { page = "home" }
    CompositionLocalProvider(
        LocalLayoutDirection provides if (ui == "fa") LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        MaterialTheme(colorScheme = darkColorScheme(primary = ACCENT, background = BG, surface = SURFACE)) {
            Box(Modifier.fillMaxSize().background(BG)) {
                when (page) {
                    "welcome" -> Welcome { setUi(it); page = "home" }
                    "settings" -> SettingsPage(t, dl, { dl = it }, setUi) { page = it }
                    "record" -> RecordPage(t) { page = it }
                    "enroll" -> EnrollPage(t) { page = it }
                    else -> Home(t, acc, dl, { dl = it }) { page = it }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- shared bits

@Composable
fun rememberAsk(onResult: () -> Unit = {}): () -> Unit {
    val l = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onResult() }
    return remember {
        {
            l.launch(
                if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
                else arrayOf(Manifest.permission.RECORD_AUDIO)
            )
        }
    }
}

fun startDownload(ctx: Context, lang: String, setDl: (Int) -> Unit) {
    setDl(0)
    Thread {
        try { Models.download(ctx, lang) { setDl(it) } }
        catch (e: Exception) { State.last.value = "err:" + e.message }
        setDl(-1)
    }.start()
}

fun beginRecord(ctx: Context, ask: () -> Unit, go: (String) -> Unit) {
    if (!micOk(ctx)) { ask(); return }
    ctx.stopService(Intent(ctx, VoiceService::class.java))
    go("record")
}

fun beginEnroll(ctx: Context, t: (String) -> String, ready: Boolean, ask: () -> Unit, go: (String) -> Unit) {
    if (!ready) { toast(ctx, t("need_model")); return }
    if (!micOk(ctx)) { ask(); return }
    ctx.stopService(Intent(ctx, VoiceService::class.java))
    go("enroll")
}

@Composable
fun Chip(text: String, sel: Boolean, onClick: () -> Unit) = Box(
    Modifier.clip(RoundedCornerShape(50)).background(if (sel) ACCENT else LINE)
        .clickable { onClick() }.padding(horizontal = 18.dp, vertical = 9.dp)
) { Text(text, color = if (sel) Color.White else DIM, fontSize = 14.sp) }

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title.uppercase(), color = DIM, fontSize = 12.sp, letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp)
    )
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(SURFACE).padding(16.dp),
        content = content
    )
}

@Composable
fun SliderRow(
    title: String, hint: String, value: Float, range: ClosedFloatingPointRange<Float>,
    fmt: String, onChange: (Float) -> Unit
) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Row { Text(title, color = TEXT, modifier = Modifier.weight(1f)); Text(fmt, color = ACCENT) }
        Text(hint, color = DIM, fontSize = 12.sp)
        Slider(
            value = value, onValueChange = onChange, valueRange = range,
            colors = SliderDefaults.colors(thumbColor = ACCENT, activeTrackColor = ACCENT, inactiveTrackColor = LINE)
        )
    }
}

@Composable
fun StatusRow(label: String, value: String, ok: Boolean, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) OK else WARN))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = TEXT, fontSize = 15.sp)
            Text(value, color = DIM, fontSize = 13.sp)
        }
        if (action != null) TextButton(onClick = onAction) { Text(action, color = ACCENT) }
    }
}

@Composable
fun Divider1() = Box(Modifier.fillMaxWidth().height(1.dp).background(LINE))

@Composable
fun BigButton(running: Boolean, onClick: () -> Unit) {
    val p by rememberInfiniteTransition(label = "r").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "p"
    )
    Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
        if (running) Box(
            Modifier.size(176.dp).scale(1f + 0.35f * p).alpha(0.35f * (1f - p)).border(2.dp, ACCENT, CircleShape)
        )
        Box(
            Modifier.size(176.dp).clip(CircleShape).background(if (running) ACCENT else SURFACE)
                .border(1.dp, if (running) ACCENT else LINE, CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(R.drawable.ic_mic), null,
                tint = if (running) Color.White else DIM, modifier = Modifier.size(56.dp)
            )
        }
    }
}

// ---------------------------------------------------------------- first launch

@Composable
fun Welcome(onPick: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(painterResource(R.drawable.ic_mic), null, tint = ACCENT, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text("Next Voice", color = TEXT, fontSize = 28.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Text("Language · زبان", color = DIM)
        Spacer(Modifier.height(40.dp))
        Button(onClick = { onPick("en") }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("English", fontSize = 16.sp) }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { onPick("fa") }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("فارسی", fontSize = 16.sp, color = TEXT)
        }
    }
}

// ---------------------------------------------------------------- home (only what is needed to get started)

@Composable
fun Home(t: (String) -> String, acc: Boolean, dl: Int, setDl: (Int) -> Unit, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("p", 0) }
    val mode = prefs.getString("mode", "custom")!!
    val lang = prefs.getString("lang", "fa")!!
    var mic by remember { mutableStateOf(micOk(ctx)) }
    val ask = rememberAsk { mic = micOk(ctx) }
    val wordsOk = remember(mode, lang, dl) { if (mode == "custom") Tpl.has(ctx) else Models.ready(ctx, lang) }
    val running by State.running.collectAsState()
    val last by State.last.collectAsState()
    val info by State.info.collectAsState()

    fun toggle() {
        if (running) { ctx.stopService(Intent(ctx, VoiceService::class.java)); return }
        when {
            !acc -> toast(ctx, t("need_acc"))
            !micOk(ctx) -> ask()
            !wordsOk -> toast(ctx, t(if (mode == "custom") "need_words" else "need_model"))
            else -> ctx.startForegroundService(Intent(ctx, VoiceService::class.java))
        }
    }

    val msg = when {
        last.startsWith("err:") -> t("error") + ": " + last.drop(4)
        running && last.isNotEmpty() -> t("m_$last") + (if (info.isNotEmpty() && (last == "lowconf" || last == "nomatch" || last == "next" || last == "prev")) "  ·  $info" else "")
        else -> ""
    }
    val needAcc = !acc
    val needMic = !mic
    val needWords = !wordsOk

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Next Voice", color = TEXT, fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            IconButton(onClick = { go("settings") }) {
                Icon(painterResource(R.drawable.ic_tune), null, tint = DIM)
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            BigButton(running) { toggle() }
            Spacer(Modifier.height(20.dp))
            Text(if (running) t("listening") else t("tap_start"), color = TEXT, fontSize = 18.sp)
            Spacer(Modifier.height(6.dp))
            Text(msg, color = DIM, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.height(20.dp))
        }
        if (needAcc || needMic || needWords) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(SURFACE).padding(horizontal = 16.dp)) {
                if (needAcc) StatusRow(t("acc"), t("off"), false, t("enable")) {
                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                if (needAcc && (needMic || needWords)) Divider1()
                if (needMic) StatusRow(t("mic"), t("not_allowed"), false, t("allow")) { ask() }
                if (needMic && needWords) Divider1()
                if (needWords) {
                    if (mode == "custom") StatusRow(t("words_row"), t("not_recorded"), false, t("record")) {
                        beginRecord(ctx, ask, go)
                    } else StatusRow(
                        t("model"), if (dl >= 0) "${t("downloading")} $dl%" else t("size_hint"), false,
                        if (dl < 0) t("download") else null
                    ) { startDownload(ctx, lang, setDl) }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ---------------------------------------------------------------- settings

@Composable
fun SettingsPage(
    t: (String) -> String, dl: Int, setDl: (Int) -> Unit, setUi: (String) -> Unit, go: (String) -> Unit
) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("p", 0) }
    val ask = rememberAsk()
    var ui by remember { mutableStateOf(prefs.getString("ui", "en")!!) }
    var mode by remember { mutableStateOf(prefs.getString("mode", "custom")!!) }
    var lang by remember { mutableStateOf(prefs.getString("lang", "fa")!!) }
    var conf by remember { mutableStateOf(prefs.getFloat("conf", 0.8f)) }
    var cool by remember { mutableStateOf(prefs.getFloat("cool", 0.9f)) }
    var swipe by remember { mutableStateOf(prefs.getFloat("swipe", 0.5f)) }
    var thr by remember { mutableStateOf(prefs.getFloat("thr", 0.6f)) }
    var tol by remember { mutableStateOf(prefs.getFloat("tol", 3.5f)) }
    var lock by remember { mutableStateOf(prefs.getBoolean("lock", false)) }
    var target by remember { mutableStateOf(prefs.getString("target", "video")!!) }
    var sure by remember { mutableStateOf(false) }
    var recN by remember { mutableStateOf(prefs.getInt("rec_n", 2).toFloat()) }
    var enrolled by remember { mutableStateOf(Voice.enrolled(prefs)) }
    val ver = remember { try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { "" } }
    val stop = { ctx.stopService(Intent(ctx, VoiceService::class.java)); Unit }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { go("home") }) { Icon(painterResource(R.drawable.ic_back), null, tint = TEXT) }
            Text(t("settings"), color = TEXT, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }

        Section(t("app_lang")) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("English", ui == "en") { ui = "en"; setUi("en") }
                Chip("فارسی", ui == "fa") { ui = "fa"; setUi("fa") }
            }
        }

        Section(t("mode")) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(t("mode_custom"), mode == "custom") { mode = "custom"; prefs.edit().putString("mode", "custom").apply(); stop() }
                Chip(t("mode_builtin"), mode == "vosk") { mode = "vosk"; prefs.edit().putString("mode", "vosk").apply(); stop() }
            }
            Spacer(Modifier.height(10.dp))
            Text(t(if (mode == "custom") "mode_custom_h" else "mode_builtin_h"), color = DIM, fontSize = 12.sp)
        }

        if (mode == "custom") {
            Section(t("words")) {
                val has = remember { Tpl.has(ctx) }
                Text(if (has) t("recorded") else t("not_recorded"), color = if (has) OK else WARN)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { beginRecord(ctx, ask, go) }) {
                    Text(if (has) t("record_again") else t("record_words"), color = TEXT)
                }
                Spacer(Modifier.height(8.dp))
                SliderRow(t("rec_count"), t("rec_count_h"), recN, 1f..4f, "${recN.toInt()}") {
                    recN = Math.round(it).toFloat(); prefs.edit().putInt("rec_n", recN.toInt()).apply()
                }
                SliderRow(t("tolerance"), t("tolerance_h"), tol, 1f..6f, "%.1f".format(tol)) {
                    tol = it; prefs.edit().putFloat("tol", it).apply()
                }
            }
        } else {
            Section(t("voice_lang")) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip("فارسی", lang == "fa") { lang = "fa"; prefs.edit().putString("lang", "fa").apply(); stop() }
                    Chip("English", lang == "en") { lang = "en"; prefs.edit().putString("lang", "en").apply(); stop() }
                }
                Spacer(Modifier.height(12.dp))
                val ready = remember(lang, dl) { Models.ready(ctx, lang) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when { dl >= 0 -> "${t("model")} · ${t("downloading")} $dl%"; ready -> "${t("model")} · ${t("ready")}"; else -> "${t("model")} · ${t("size_hint")}" },
                        color = DIM, modifier = Modifier.weight(1f)
                    )
                    if (!ready && dl < 0) TextButton(onClick = { startDownload(ctx, lang, setDl) }) { Text(t("download"), color = ACCENT) }
                }
                SliderRow(t("confidence"), t("confidence_h"), conf, 0.5f..1f, "%.2f".format(conf)) {
                    conf = it; prefs.edit().putFloat("conf", it).apply()
                }
            }
            Section(t("voice_lock")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t("voice_lock"), color = TEXT)
                        Text(t("voice_lock_h"), color = DIM, fontSize = 12.sp)
                    }
                    Switch(
                        checked = lock && enrolled, enabled = enrolled,
                        onCheckedChange = { lock = it; prefs.edit().putBoolean("lock", it).apply() },
                        colors = SwitchDefaults.colors(checkedTrackColor = ACCENT)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        beginEnroll(ctx, t, Models.ready(ctx, lang), ask, go)
                    }) { Text(if (enrolled) t("redo_voice") else t("setup_voice"), color = TEXT) }
                    if (enrolled) TextButton(onClick = {
                        Voice.clear(prefs); enrolled = false; lock = false
                    }) { Text(t("reset_voice"), color = WARN) }
                }
                if (enrolled) SliderRow(t("strict"), t("strict_h"), thr, 0.3f..0.9f, "%.2f".format(thr)) {
                    thr = it; prefs.edit().putFloat("thr", it).apply()
                }
            }
        }

        Section(t("target")) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(t("t_video"), target == "video") { target = "video"; prefs.edit().putString("target", "video").apply() }
                Chip(t("t_music"), target == "music") { target = "music"; prefs.edit().putString("target", "music").apply() }
            }
            Spacer(Modifier.height(10.dp))
            Text(t("target_h"), color = DIM, fontSize = 12.sp)
        }

        Section(t("scrolling")) {
            SliderRow(t("cooldown"), t("cooldown_h"), cool, 0.5f..2f, "%.1f s".format(cool)) {
                cool = it; prefs.edit().putFloat("cool", it).apply()
            }
            SliderRow(t("swipe"), t("swipe_h"), swipe, 0.3f..0.6f, "${(swipe * 100).toInt()}%") {
                swipe = it; prefs.edit().putFloat("swipe", it).apply()
            }
        }

        Section(t("shortcuts")) {
            OutlinedButton(onClick = {
                val sm = ctx.getSystemService(ShortcutManager::class.java)
                if (sm != null && sm.isRequestPinShortcutSupported) {
                    val i = Intent(ctx, ToggleActivity::class.java).setAction(Intent.ACTION_VIEW)
                    val info = ShortcutInfo.Builder(ctx, "toggle_pin")
                        .setShortLabel(t("sc_label"))
                        .setIcon(GIcon.createWithResource(ctx, R.mipmap.ic_shortcut))
                        .setIntent(i).build()
                    sm.requestPinShortcut(info, null)
                } else toast(ctx, t("no_pin"))
            }) { Text(t("add_home"), color = TEXT) }
            Spacer(Modifier.height(10.dp))
            Text(t("qs_tip"), color = DIM, fontSize = 13.sp)
        }

        Section(t("reset_all")) {
            Text(t("reset_all_h"), color = DIM, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = {
                if (!sure) { sure = true; return@OutlinedButton }
                prefs.edit().remove("mode").remove("lang").remove("conf").remove("cool").remove("swipe")
                    .remove("thr").remove("tol").remove("rec_n").remove("target").apply()
                stop()
                mode = "custom"; lang = "fa"; conf = 0.8f; cool = 0.9f; swipe = 0.5f
                thr = 0.6f; tol = 3.5f; recN = 2f; target = "video"; sure = false
                toast(ctx, t("reset_done"))
            }) { Text(t(if (sure) "reset_sure" else "reset_all"), color = if (sure) WARN else TEXT) }
        }

        Section(t("about")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Next Voice v$ver", color = DIM, modifier = Modifier.weight(1f))
                TextButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB))) }) {
                    Text("GitHub ↗", color = ACCENT)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- record my own words

@Composable
fun RecordPage(t: (String) -> String, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val per = remember { ctx.getSharedPreferences("p", 0).getInt("rec_n", 2).coerceIn(1, 4) }
    val steps = 6                                 // 2 words x 3 tones (normal, high, low)
    var phase by remember { mutableStateOf(0) }   // 0..5, 6 = done
    var count by remember { mutableStateOf(0) }
    var msg by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        val a = ArrayList<Array<FloatArray>>()
        val b = ArrayList<Array<FloatArray>>()
        val ref = arrayOfNulls<Recorder>(1)
        val r = Recorder({ u ->
            if (phase < steps) {
                if (u.size < 22 || u.size > 130) msg = "retry"
                else {
                    msg = ""
                    (if (phase < 3) a else b).add(u)
                    count++
                    if (count >= per) {
                        count = 0
                        phase++
                        if (phase >= steps) {
                            Tpl.save(ctx, 1, a)
                            Tpl.save(ctx, -1, b)
                            ref[0]?.stop()
                        }
                    }
                }
            }
        }, { m -> msg = "err:$m" })
        ref[0] = r
        r.start()
        onDispose { r.stop() }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { go("home") }) { Icon(painterResource(R.drawable.ic_back), null, tint = TEXT) }
            Text(t("rec_title"), color = TEXT, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            if (phase < steps) {
                val isNext = phase < 3
                Text(String.format(t("step"), phase + 1, steps), color = DIM)
                Spacer(Modifier.height(20.dp))
                Text(if (isNext) "↑" else "↓", color = ACCENT, fontSize = 64.sp)
                Spacer(Modifier.height(8.dp))
                Text(t(if (isNext) "rec_next" else "rec_prev"), color = TEXT, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Text(t("rec_s${phase % 3}"), color = ACCENT, fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                Text(t("rec_h"), color = DIM, textAlign = TextAlign.Center, fontSize = 14.sp)
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(per) { i -> Box(Modifier.size(12.dp).clip(CircleShape).background(if (i < count) ACCENT else LINE)) }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    when { msg == "retry" -> t("rec_retry"); msg.startsWith("err:") -> t("error") + ": " + msg.drop(4); else -> "" },
                    color = WARN, fontSize = 13.sp, modifier = Modifier.height(20.dp)
                )
            } else {
                Text("✓", color = OK, fontSize = 48.sp)
                Spacer(Modifier.height(8.dp))
                Text(t("rec_done"), color = TEXT, fontSize = 22.sp)
                Text(t("rec_done_h"), color = DIM)
                Spacer(Modifier.height(24.dp))
                Button(onClick = { go("home") }) { Text(t("finish")) }
            }
        }
    }
}

// ---------------------------------------------------------------- built-in words: "only my voice" setup

@Composable
fun EnrollPage(t: (String) -> String, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("p", 0) }
    val lang = remember { prefs.getString("lang", "fa")!! }
    var phase by remember { mutableStateOf(0) }   // 0 = "next", 1 = "previous", 2 = done
    var count by remember { mutableStateOf(0) }
    var err by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val a = ArrayList<FloatArray>()
        val b = ArrayList<FloatArray>()
        val e = Engine(ctx, lang)
        e.start({ h ->
            if (phase < 2 && h.cmd == (if (phase == 0) 1 else -1) && h.spk != null && h.conf >= 0.7f) {
                if (phase == 0) a.add(h.spk) else b.add(h.spk)
                count++
                if (count >= PER) {
                    if (phase == 0) { phase = 1; count = 0 }
                    else {
                        Voice.saveSamples(prefs, "vn", a)
                        Voice.saveSamples(prefs, "vp", b)
                        prefs.edit().putBoolean("lock", true).apply()
                        phase = 2
                        e.stop()
                    }
                }
            }
        }, { m -> err = m })
        onDispose { e.stop() }
    }

    val word = if (phase == 0) (if (lang == "fa") "بعدی" else "next") else (if (lang == "fa") "قبلی" else "previous")

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { go("settings") }) { Icon(painterResource(R.drawable.ic_back), null, tint = TEXT) }
            Text(t("voice_setup"), color = TEXT, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            if (phase < 2) {
                Text(String.format(t("step"), phase + 1, 2), color = DIM)
                Spacer(Modifier.height(16.dp))
                Text(word, color = TEXT, fontSize = 44.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Text(t("say_h"), color = DIM, textAlign = TextAlign.Center)
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(PER) { i -> Box(Modifier.size(12.dp).clip(CircleShape).background(if (i < count) ACCENT else LINE)) }
                }
                err?.let { Spacer(Modifier.height(16.dp)); Text(it, color = WARN, fontSize = 13.sp) }
            } else {
                Text("✓", color = OK, fontSize = 48.sp)
                Spacer(Modifier.height(8.dp))
                Text(t("done"), color = TEXT, fontSize = 22.sp)
                Text(t("done_h"), color = DIM)
                Spacer(Modifier.height(24.dp))
                Button(onClick = { go("settings") }) { Text(t("finish")) }
            }
        }
    }
}
