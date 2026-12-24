package ru.poneslas.vahter.ui

import ru.poneslas.vahter.R
import ru.poneslas.vahter.tr
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ru.poneslas.vahter.App
import ru.poneslas.vahter.core.Conversation
import ru.poneslas.vahter.core.Primary
import ru.poneslas.vahter.pisar.overlay.LockBadge
import ru.poneslas.vahter.pisar.overlay.RecordingBar
import ru.poneslas.vahter.pisar.overlay.RecordingButton
import ru.poneslas.vahter.voice.Voice
import kotlin.math.roundToInt
import ru.poneslas.vahter.core.Modes
import ru.poneslas.vahter.core.FeedItem
import ru.poneslas.vahter.core.Brains
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.Manifest
import android.app.Activity
import android.os.SystemClock
import android.view.View
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import ru.poneslas.vahter.assistant.SheetSt
import ru.poneslas.vahter.assistant.VMark

/** Последний отработанный вызов кнопкой (баг №8: после камеры строка ввода создаётся заново и не должна слушать снова). */
private var autoSeen = 0

/** Что сейчас с голосом — для волны над полем. */
object RecUi {
    enum class Phase { IDLE, LISTENING, PROCESSING }
    val phase = MutableStateFlow(Phase.IDLE)
}

/** Масштаб кнопки Писаря в строке ввода: круг 86 dp × 0,6 ≈ 52 dp, место под кольца — 72 dp. */
private const val SCALE = 0.6f

/**
 * Кнопка записи Гига Писаря для Android, встроенная в строку ввода (пакет `pisar/overlay`):
 * касание — запись сразу; отпустил — распознаётся и уходит; вверх — замочек, дальше без пальца,
 * тап — отправить; к середине экрана — отмена. Полоса «● 0:07 ‹ ‹ Отмена» выезжает на место поля.
 */
@Composable
fun VoiceRow(
    voice: Voice,
    field: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)?,
    onText: (String) -> Unit,
    onMessage: (String) -> Unit,
    onNeedMic: () -> Unit,
    autoListen: StateFlow<Int>? = null,
    cancelKey: Any? = null,
    /** Замочек (запись без рук) и жест отмены: в разговоре и в пробах диктовки (мастер, «Распознавание речи»); в поле промпта — нет. */
    lock: Boolean = true,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val onTextNow by rememberUpdatedState(onText)
    val onMessageNow by rememberUpdatedState(onMessage)
    val onNeedMicNow by rememberUpdatedState(onNeedMic)

    var chrome by remember { mutableStateOf(false) }
    var inward by remember { mutableFloatStateOf(0f) }
    var rise by remember { mutableFloatStateOf(0f) }

    val button = remember { RecordingButton(ctx).apply { visibility = View.VISIBLE; alpha = 1f; scaleX = 1f; scaleY = 1f; movable = false; sizeScale = SCALE; inwardSign = -1f; lockSign = -1f; level = { voice.level } } }
    val bar = remember { RecordingBar(ctx).apply { side = -1 } }
    val lockView = remember { LockBadge(ctx) }

    fun buzz() { button.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }
    // Голос ещё не скачан — кнопка бледная (app.css, .micbtn.off): видно, что говорить пока нельзя; нажатие объяснит почему.
    val installedNow by voice.installed.collectAsState()
    LaunchedEffect(installedNow) { button.dimmed = !installedNow; button.invalidate() }
    LaunchedEffect(lock) { button.gestures = lock }

    fun ready(): Boolean {
        if (!voice.hasMic()) { onNeedMicNow(); return false }
        if (!voice.installed.value) { onMessageNow(tr(R.string.cmp_no_voice)); return false }
        return true
    }

    fun showChrome(handsFree: Boolean) {
        chrome = true; inward = 0f; rise = 0f
        bar.restart(); bar.handsFree = handsFree
        lockView.locked = handsFree; lockView.progress = 0f; lockView.pointsDown = false
        button.barSide = -1
        RecUi.phase.value = RecUi.Phase.LISTENING
        buzz()
    }

    fun hideChrome() { chrome = false; inward = 0f; rise = 0f; bar.handsFree = false; button.barSide = 0 }

    fun finish(send: Boolean) {
        if (!voice.recording.value) { hideChrome(); button.setState(RecordingButton.State.IDLE); return }
        hideChrome()
        if (!send) {
            voice.cancel(); button.setState(RecordingButton.State.IDLE); RecUi.phase.value = RecUi.Phase.IDLE; buzz(); return
        }
        button.setState(RecordingButton.State.PROCESSING); RecUi.phase.value = RecUi.Phase.PROCESSING; buzz()
        scope.launch {
            val r = voice.stop()
            button.setState(RecordingButton.State.IDLE); RecUi.phase.value = RecUi.Phase.IDLE
            when (r) {
                is Voice.Result.Text -> onTextNow(r.text)
                Voice.Result.TooShort -> Unit
                Voice.Result.Empty -> onMessageNow(tr(R.string.cmp_empty_record))
                is Voice.Result.Failed -> onMessageNow(tr(R.string.cmp_not_recognized, r.message))
            }
        }
    }

    fun startHandsFree() {
        if (voice.recording.value || !ready()) return
        if (!voice.start()) { onMessageNow(tr(R.string.cmp_mic_failed)); return }
        button.setState(RecordingButton.State.RECORDING)
        button.handsFree = true
        showChrome(handsFree = true)
    }

    DisposableEffect(button) {
        button.onRecordingStart = {
            when {
                !ready() -> button.setState(RecordingButton.State.IDLE)
                !voice.start() -> { button.setState(RecordingButton.State.IDLE); onMessageNow(tr(R.string.cmp_mic_failed)) }
                else -> showChrome(handsFree = false)
            }
        }
        button.onRecordingStop = { finish(send = true) }
        // Защёлкнулся: замок анимирует сам (LockBadge), кнопка плавно опускается на место, отдача — «подтверждение».
        button.onLock = {
            bar.handsFree = true; lockView.locked = true; lockView.progress = 0f; inward = 0f
            scope.launch { animate(rise, 0f, animationSpec = tween(200)) { v, _ -> rise = v } }
            button.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
        button.onCancel = { finish(send = false) }
        bar.onCancel = { finish(send = false) }
        button.onSwipe = { i, up ->
            inward = i
            rise = minOf(up, 24 * density.density)
            lockView.progress = up / (80 * density.density * SCALE)
            bar.cancelProgress = i / (110 * density.density * SCALE)
            button.barSide = if (rise != 0f) 0 else -1
        }
        voice.onTimeout = { finish(send = true) }
        onDispose { if (voice.recording.value) voice.cancel(); RecUi.phase.value = RecUi.Phase.IDLE; voice.onTimeout = null }
    }

    // Микрофон остановили снаружи (лист спрятан, экран погас) — сбросить полосу и кнопку.
    val micOn by voice.recording.collectAsState()
    LaunchedEffect(micOn) { if (!micOn && chrome) { hideChrome(); button.setState(RecordingButton.State.IDLE); RecUi.phase.value = RecUi.Phase.IDLE } }
    // Смена режима выбрасывает запись — ничего не уходит.
    LaunchedEffect(cancelKey) { if (voice.recording.value) finish(send = false) }
    // Вызов боковой кнопкой в голосовом режиме: сразу слушает без рук (замочек закрыт).
    val auto = autoListen?.collectAsState()?.value ?: 0
    LaunchedEffect(auto) { if (auto > 0) startHandsFree() }

    val btn = (120 * SCALE).dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(btn)) {
        val maxPx = with(density) { maxWidth.toPx() }
        val btnPx = with(density) { btn.toPx() }
        Row(Modifier.fillMaxWidth().height(btn), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).alpha(if (chrome) 0f else 1f)) { field() }
            Spacer(Modifier.width(btn))
        }
        if (chrome) {
            val barH = (RecordingBar.HEIGHT_DP + 2 * RecordingBar.SHADOW_DP).dp
            val w = with(density) { (maxPx - btnPx - inward).coerceAtLeast(1f).toDp() }
            AndroidView({ bar }, Modifier.align(Alignment.CenterStart).width(w).height(barH))
            val lw = (LockBadge.WIDTH_DP + 2 * LockBadge.SHADOW_DP).dp
            val lh = (LockBadge.HEIGHT_DP + 2 * LockBadge.SHADOW_DP).dp
            val gap = (43 * SCALE + 14).dp
            if (lock) AndroidView({ lockView }, Modifier.align(Alignment.CenterEnd).size(lw, lh)
                .offset { IntOffset(-((btnPx - lw.toPx()) / 2).roundToInt(), -(gap.toPx() + lh.toPx() / 2).roundToInt()) })
        }
        if (trailing != null && !chrome) Box(Modifier.align(Alignment.CenterEnd).size(btn), contentAlignment = Alignment.Center) { trailing() }
        else AndroidView({ button }, Modifier.align(Alignment.CenterEnd).size(btn)
            .offset { IntOffset(-inward.roundToInt(), -rise.roundToInt()) })
    }
}

/**
 * Запись в разговоре — живой знак Вахтёра своей строкой над полем ввода (ui.js, liveHtml): слушает — ядро и кольца от громкости,
 * распознаёт — пунктирное кольцо. Эквалайзера нет (Продукт 5, решение 21.10): знак и волна спорили.
 */
@Composable
fun RecPill(modifier: Modifier = Modifier) {
    val phase by RecUi.phase.collectAsState()
    if (phase == RecUi.Phase.IDLE) return
    Box(modifier.height(58.dp), contentAlignment = Alignment.Center) {
        VMark(if (phase == RecUi.Phase.LISTENING) SheetSt.REC else SheetSt.RECOG, 46.dp)
    }
}



/** Над полем: волна записи ([pill]; в листе она поверх ленты) или короткое сообщение. */
@Composable
fun LiveLine(live: String?, pill: Boolean = true) {
    val phase by RecUi.phase.collectAsState()
    if (phase != RecUi.Phase.IDLE) { if (pill) RecPill(Modifier.fillMaxWidth()); return }
    if (live == null) return
    val (status, text) = live.split("|", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(status, fontSize = 13.sp, color = Color(0xFF0062CC), fontWeight = FontWeight.Medium)
        if (text.isNotEmpty()) Text(text, fontSize = 15.sp, color = Ink.ink)
    }
}

/** «Попробуйте здесь…» после скачивания — как у Писаря: зажать, сказать, отпустить, текст в поле. */
@Composable
fun TryVoice() {
    val voice = App.instance.voice
    var text by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    Column {
        VoiceRow(
            voice = voice,
            field = {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(Ink.surf)
                    .border(1.dp, Ink.line, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (text.isEmpty()) Text(tr(R.string.cmp_try_here), color = Ink.faint, fontSize = 15.sp)
                    BasicTextField(text, { text = it }, textStyle = TextStyle(fontSize = 15.sp, color = Ink.ink),
                        cursorBrush = SolidColor(Ink.ink), modifier = Modifier.fillMaxWidth())
                }
            },
            trailing = null,
            onText = { t -> text = (text + " " + t).trim(); msg = null },
            onMessage = { msg = it },
            onNeedMic = { (ctx as? Activity)?.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) },
        )
        msg?.let { Text(it, fontSize = 13.sp, color = Ink.soft, modifier = Modifier.padding(top = 6.dp)) }
    }
}
