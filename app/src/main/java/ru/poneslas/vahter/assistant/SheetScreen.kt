package ru.poneslas.vahter.assistant

import ru.poneslas.vahter.R
import ru.poneslas.vahter.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.height
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.rotate
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import ru.poneslas.vahter.ui.Ic
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.poneslas.vahter.App
import androidx.compose.runtime.mutableFloatStateOf
import ru.poneslas.vahter.ui.Composer
import ru.poneslas.vahter.ui.Feed
import ru.poneslas.vahter.ui.Ink
import ru.poneslas.vahter.ui.LiveLine
import ru.poneslas.vahter.ui.VahterTheme
import ru.poneslas.vahter.core.Primary
import ru.poneslas.vahter.media.CameraPanel
import ru.poneslas.vahter.core.Brains
import ru.poneslas.vahter.ui.RecUi
import ru.poneslas.vahter.core.FeedItem
import ru.poneslas.vahter.ui.ModeTabs
import ru.poneslas.vahter.ui.PromptStrip
import ru.poneslas.vahter.core.Modes
import ru.poneslas.vahter.core.BrainDesc
import ru.poneslas.vahter.ui.UpLine
import ru.poneslas.vahter.media.PickerActivity
import ru.poneslas.vahter.core.Conversation
import ru.poneslas.vahter.pisar.model.ModelDownload
import ru.poneslas.vahter.app.SideKey
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.unit.Density
import ru.poneslas.vahter.ui.TopBar
import ru.poneslas.vahter.ui.IconBtn
import ru.poneslas.vahter.ui.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import ru.poneslas.vahter.ui.seconds
import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Что сейчас делает лист (ui.js, sheetSt): ждёт, слушает, распознаёт, звонит наверх, мозг отвечает. Цвет один — янтарный:
 * отдельного «синего цвета мозга» нет (Продукт 5, решение 21.10), кто работает — видно подписью.
 */
enum class SheetSt { IDLE, REC, RECOG, THINK, UP }

/**
 * Лист поверх любого приложения (ui.js, overlay; Продукт 5.1). Шапки нет: ряд — слева маленький знак Вахтёра (и строка связи,
 * только если что-то не так), по центру ручка, справа круглые ⚙ ⤢ ✕. Пустой лист — сцена: знак по центру и «Вам чего?».
 * Снизу за строкой ввода — свечение по состоянию. Развернуть — лист растёт до полного экрана, сверху проявляется шапка
 * приложения, и тот же экран показывает приложение (SheetActivity.showApp); свернуть — то же в обратную сторону ([Sheet.shrinkOnShow]).
 */
@Composable
fun SheetScreen(onClose: () -> Unit, onExpand: () -> Unit, onSettings: () -> Unit, onNeedPerm: (String) -> Unit, host: SheetActivity, onAddMode: () -> Unit = onSettings, onEditMode: (String) -> Unit = { onSettings() }) {
    val app = App.instance
    val state by app.conversation.state.collectAsState()
    var live by remember { mutableStateOf<String?>(null) }
    val camera by Sheet.camera.collectAsState()
    fun openCamera() {
        if (host.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) onNeedPerm(Manifest.permission.CAMERA)
        else Sheet.camera.value = true
    }
    var camFull by remember { mutableStateOf(false) }
    LaunchedEffect(camera) { if (!camera) camFull = false }
    // Смена вкладки: камера остаётся только если новый режим — фото-режим (там камера — главное действие).
    var lastMode by remember { mutableStateOf(state.mode) }
    LaunchedEffect(state.mode) {
        if (state.mode != lastMode) {
            lastMode = state.mode
            val c = state.current
            Sheet.camera.value = Sheet.camera.value && c.primary == Primary.PHOTO && c.accepts.photo
        }
    }
    val cameraPanel: @Composable (Modifier, Boolean) -> Unit = { m, full ->
        CameraPanel(host, state.current, Brains.byId(state.current.brain).maxImages, full,
            onClose = { Sheet.camera.value = false }, onCollapse = { camFull = false },
            onSend = { files, question -> Sheet.camera.value = false; app.conversation.attach(files, if (files.size > 1) tr(R.string.sheet_via_album, files.size) else tr(R.string.sheet_via_photo)); if (question.isNotBlank()) app.conversation.send(question, tr(R.string.sheet_via_voice)) },
            modifier = m)
    }
    VahterTheme {
        if (camera && camFull) { cameraPanel(Modifier.fillMaxSize(), true); return@VahterTheme }
        // Баг №16. Окно помощника система при клавиатуре сдвигает вверх (прокрутка к полю) — отключить нельзя.
        // Поэтому отступ снизу = высота клавиатуры минус уже сделанный сдвиг; без этого лист уезжал выше клавиатуры.
        val d = LocalDensity.current
        val view = LocalView.current
        val imePx = imeBottom(d)
        var pan by remember { mutableStateOf(0) }
        LaunchedEffect(imePx) { val loc = IntArray(2); view.getLocationOnScreen(loc); pan = (-loc[1]).coerceAtLeast(0) }
        val navPx = navBottom(d)
        val bottomPad = with(d) { (if (imePx > 0) (imePx - pan).coerceAtLeast(0) else navPx).toDp() }
        val brain = Brains.byId(state.current.brain)
        val keyV by app.keyVersion.collectAsState()
        val connected = remember(keyV, brain.id) { app.hasKey(brain.id) }
        val start = (state.saved.fresh[state.mode] ?: 0).coerceAtMost(state.feed.size)
        val empty = state.feed.size <= start
        val phase by RecUi.phase.collectAsState()
        val st = when {
            phase == RecUi.Phase.LISTENING -> SheetSt.REC
            phase == RecUi.Phase.PROCESSING -> SheetSt.RECOG
            state.busy && state.feed.lastOrNull() !is FeedItem.Ai -> SheetSt.UP
            state.busy -> SheetSt.THINK
            else -> SheetSt.IDLE
        }
        // Часы свечения: читаются в drawBehind — перерисовка каждый кадр без перекомпоновки.
        val glowT = seconds()
        // громкость для свечения в записи — та же, что у знака: вверх сразу, вниз плавно
        val glowLv = remember { mutableFloatStateOf(0f) }
        LaunchedEffect(st == SheetSt.REC) {
            if (st != SheetSt.REC) { glowLv.floatValue = 0f; return@LaunchedEffect }
            while (true) { val l = app.voice.level; val v = glowLv.floatValue; glowLv.floatValue = if (l > v) v + (l - v) * .6f else v * .88f + l * .12f; delay(32) }
        }
        // Разворот в приложение и обратно: [grow] 0 — лист, 1 — полный экран.
        val scope = rememberCoroutineScope()
        // Свернули из приложения (тот же экран, SheetActivity.collapse): лист садится с полного экрана на свою прошлую высоту.
        // Высоты листа ещё нет (экран создан заново) — садиться не с чего: просто лист, иначе он остался бы невидимым (0.8.3).
        // Окно больше не разворачивается на весь экран (24.12), садиться ему неоткуда.
        val shrink = remember { Sheet.shrinkOnShow = false; false }
        val grow = remember { Animatable(if (shrink) 1f else 0f) }
        var natural by remember { mutableStateOf(if (shrink) host.sheetPx else 0) }
        val easing = CubicBezierEasing(.3f, .8f, .3f, 1f)
        fun expandNow() {
            if (grow.isRunning || grow.value > 0f) return
            scope.launch { grow.animateTo(1f, tween(380, easing = easing)); onExpand() }
        }
        // Лист за пальцем: вниз — уезжает весь (pull, px), вверх — растёт (grow); отпустили — доводим или возвращаем.
        val pull = remember { Animatable(0f) }
        LaunchedEffect(natural > 0) {
            if (natural > 0 && Sheet.shrinkOnShow) { Sheet.shrinkOnShow = false; grow.animateTo(0f, tween(380, easing = easing)) }
        }
        // Просьба развернуться (шестерёнка, полоска промпта, мозг, ⤢, ручка): дорастить до полного экрана — и в приложение.
        val ask by host.expandAsk
        LaunchedEffect(ask) {
            if (!ask) return@LaunchedEffect
            host.showApp()
        }

        // Выезд снизу при вызове и уезд вниз при закрытии (окно экрана — без системной анимации, Theme.Vahter.Sheet).
        val enter = remember { Animatable(if (shrink) 1f else 0f) }
        val shows by host.shows
        val shows0 = remember { shows }
        LaunchedEffect(shows) { pull.snapTo(0f); if (shrink && shows == shows0) enter.snapTo(1f) else { enter.snapTo(0f); enter.animateTo(1f, tween(260, easing = easing)) } }
        val closing by host.closing
        LaunchedEffect(closing) { if (closing) { enter.animateTo(0f, tween(200, easing = FastOutLinearInEasing)); host.finishNow() } }

        // .ov .dim — затемнение rgba(14,26,54,.32), лист не закрывает; при развороте гаснет
        val pullK = if (natural > 0) (1f - pull.value / natural).coerceIn(0f, 1f) else 1f
        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0x520E1A36).copy(alpha = .32f * (1f - grow.value) * enter.value * pullK)).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            contentAlignment = Alignment.BottomCenter,
        ) {
            val fullPx = constraints.maxHeight
            val cue by Sheet.sideCue.collectAsState()
            if (cue) SideCue(Modifier.align(Alignment.TopEnd))
            val g = grow.value
            val corner = 34.dp
            // .sheet: на всю ширину, скруглены верхние углы, бумага до низа экрана; отступ под жесты и клавиатуру — внутри листа.
            // Белая карточка над нижним краем, с отступами со всех сторон (макет «Вариант О»).
            Column(
                Modifier.padding(start = 10.dp, end = 10.dp, bottom = bottomPad + 10.dp).fillMaxWidth()
                    .then(when {
                        camera -> Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 80.dp).fillMaxHeight()
                        g > 0f && natural > 0 -> Modifier.height(with(d) { (natural + (fullPx - natural) * g).toInt().toDp() })
                        else -> Modifier
                    })
                    .onGloballyPositioned { if (grow.value == 0f && !grow.isRunning) { natural = it.size.height; host.sheetPx = natural } }
                    .graphicsLayer { alpha = if (shrink && natural == 0) 0f else 1f; translationY = (1f - enter.value) * (size.height + 60.dp.toPx()) + pull.value }
                    .shadow(24.dp, RoundedCornerShape(corner), ambientColor = Color(0x660E1A36), spotColor = Color(0x660E1A36))
                    .clip(RoundedCornerShape(corner)).background(Color.White)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(bottom = 8.dp),
            ) {
                // Шапка приложения проявляется сверху, пока лист растёт: к подмене он уже выглядит как экран приложения.
                if (g > 0f) Box(Modifier.fillMaxWidth().height(with(d) { (92.dp.toPx() * g).toDp() }).graphicsLayer { alpha = g }) {
                    TopBar(state.current.title, if (connected) tr(R.string.set_link_status, brain.title, tr(R.string.set_link_on)) else tr(R.string.set_link_none),
                        onBack = {}, backIcon = Ic.down, dot = if (connected) Ink.local else Ink.faint) {
                        IconBtn(Ic.gear, tr(R.string.ui_settings)) {}
                        IconBtn(Ic.more, tr(R.string.restart_more)) {}
                    }
                }
                // Ряд листа за пальцем (баг №5): вниз — лист уезжает весь, вверх — растёт к полному экрану.
                // Отпустили: дальше трети пути или резкий взмах — закрыть / развернуть, иначе — на место.
                val drag = remember { floatArrayOf(0f) }
                val tracker = remember { VelocityTracker() }
                val full by rememberUpdatedState(fullPx)
                val dragArea = Modifier.pointerInput(Unit) {
                    val fling = 1200.dp.toPx()
                    fun settle() {
                        val v = tracker.calculateVelocity().y
                        tracker.resetTracking(); drag[0] = 0f
                        scope.launch {
                            when {
                                pull.value > 0f && (pull.value > natural / 3f || v > fling) -> onClose()
                                pull.value > 0f -> pull.animateTo(0f, tween(220, easing = easing))
                                grow.value > 0f && (grow.value > .33f || v < -fling) -> { grow.animateTo(1f, tween(260, easing = easing)); onExpand() }
                                grow.value > 0f -> grow.animateTo(0f, tween(220, easing = easing))
                            }
                        }
                    }
                    detectVerticalDragGestures(
                        onDragStart = { drag[0] = 0f; tracker.resetTracking() },
                        onVerticalDrag = { ch, dy ->
                            ch.consume()
                            drag[0] += dy
                            tracker.addPosition(ch.uptimeMillis, Offset(0f, drag[0]))
                            val d0 = drag[0]
                            scope.launch {
                                // Вверх окно не растёт (24.12): разговор живёт только в окне, на весь экран его не разворачивают.
                                grow.snapTo(0f); pull.snapTo(d0.coerceAtLeast(0f))
                            }
                        },
                        onDragEnd = ::settle,
                        onDragCancel = ::settle,
                    )
                }
                // Шапка: название по центру, крестик справа. За неё окно тянут вниз, чтобы закрыть. Долгое нажатие на название: начать заново.
                Box(dragArea.fillMaxWidth().height(52.dp).padding(start = 12.dp, end = 12.dp, top = 4.dp)) {
                    Text(tr(R.string.sheet_title), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink.ink,
                        modifier = Modifier.align(Alignment.Center).pointerInput(Unit) { detectTapGestures(onLongPress = { app.conversation.askRestart() }) })
                    Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (camera) CBtn(Ic.expand, stringResource(R.string.cam_fullscreen)) { camFull = true }
                        CBtn(Ic.x, tr(R.string.ui_close)) { if (camera) Sheet.camera.value = false else onClose() }
                    }
                }
                if (camera) {
                    cameraPanel(Modifier.weight(1f).padding(top = 6.dp), false)
                    ModeTabs(state, app.conversation::selectMode, onAddMode)
                } else {
                    AgentChips(state, app.conversation::selectMode)
                    SheetStrip(state.mode == Modes.MAIN && !connected && brain.kind == BrainDesc.Kind.API) { host.openApp(settings = false, brain = true) }
                    // Разговор растёт вверх вместе с карточкой; пусто — карточка занимает около трети экрана.
                    if (!empty) Feed(state, onAct = { a, undo -> app.conversation.onActButton(a, undo) }, onCard = { c, a -> app.conversation.onCardButton(c, a) }, onCancelAttach = app.conversation::cancelAttach,
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(min = 56.dp, max = 420.dp), from = start)
                    LiveLine(live, pill = false)
                    TalkRow(
                        state = state, voice = app.voice, st = st, autoListen = Sheet.autoListen,
                        placeholder = if (!connected) tr(R.string.cmp_hint_no_brain) else state.current.placeholder,
                        onDraft = app.conversation::setDraft,
                        onSend = { text, via -> app.conversation.send(text, via) },
                        onMessage = { text -> scope.launch { live = text; delay(2800); live = null } },
                        onNeedMic = { onNeedPerm(Manifest.permission.RECORD_AUDIO) },
                        onCamera = ::openCamera,
                        onGallery = { PickerActivity.launch(host) },
                        onFile = if (state.current.brain == Brains.hermes.id && app.hermesLink() != null) ({ PickerActivity.launchFile(host) }) else null,
                    )
                }
            }
        }
    }
}

/** Круглая кнопка ряда листа: 36, фон #ECEEE8 (ui.js, .cbtn). */
@Composable
private fun CBtn(icon: Int, label: String, onClick: () -> Unit) =
    Box(Modifier.size(36.dp).clip(CircleShape).background(Ink.chipBg).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(18.dp), tint = Ink.soft)
    }

/** Свечение снизу за строкой ввода (ui.js, .s2 .glow): ждёт — еле дышит; слушает — от громкости [lv], вместе со знаком; работает — пульс. Всё янтарное. */
private fun DrawScope.glow(st: SheetSt, k: Float, t: Float, lv: Float = 0f) {
    if (k <= 0f) return
    val (alpha, hDp, period) = when (st) {
        SheetSt.REC -> Triple(.55f + .45f * lv, 320f * (.92f + .2f * lv), 0f)
        SheetSt.RECOG, SheetSt.THINK -> Triple(.85f, 260f, 1.8f)
        SheetSt.UP -> Triple(.9f, 260f, 1.8f)
        SheetSt.IDLE -> Triple(.4f + .25f * (.5f + .5f * sin(t / 4f * 2 * Math.PI.toFloat())), 260f, 0f)
    }
    val pulse = if (period > 0f) 1f + .12f * (.5f + .5f * sin(t / period * 2 * Math.PI.toFloat())) else 1f
    val c = Ink.local
    val h = hDp * density * pulse
    val center = Offset(size.width / 2, size.height)
    // эллипс 130% ширины × высота свечения: круг радиусом h, растянутый по горизонтали
    withTransform({ scale(1.3f * size.width / h, 1f, center) }) {
        drawCircle(Brush.radialGradient(0f to c.copy(alpha = .30f), .45f to c.copy(alpha = .10f), .75f to c.copy(alpha = 0f), 1f to c.copy(alpha = 0f), center = center, radius = h),
            radius = h, center = center, alpha = alpha * k)
    }
}

/**
 * Знак Вахтёра — «лампа на вахте» (ui.js, vMark): янтарное ядро и два кольца. Один на всё: лист, разговор, мастер, вступление, значок.
 * Слушает — живой: ядро и кольца растут и оседают от громкости (LevelMeter Писаря), своего пульса нет; [fake] — имитация голоса
 * для мультфильмов (там микрофона нет). Распознаёт или работает — пунктирное кольцо крутится. [still] — без движения (значок).
 * [sleep] — модель ещё качается: ядро серое, внешнее кольцо заполняется как шкала (0..1).
 */
@Composable
fun VMark(st: SheetSt, size: Dp, still: Boolean = false, fake: Boolean = false, sleep: Float? = null, color: Color = Ink.local) {
    val t = if (still) 0f else seconds()
    val reduce = still || Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    // Громкость: вверх сразу, вниз плавно; замолчали — оседает.
    var lvl by remember { mutableFloatStateOf(0f) }
    val rec = st == SheetSt.REC && sleep == null
    LaunchedEffect(rec, fake) {
        if (!rec) { lvl = 0f; return@LaunchedEffect }
        var syl = 0f; var left = 0
        while (true) {
            val l = if (!fake) App.instance.voice.level else {
                // слоги: 120–260 мс, иногда пауза — как voice() в прототипе
                if (left <= 0) { left = 4 + (Math.random() * 4).toInt(); syl = if (Math.random() < .18) .05f else .35f + Math.random().toFloat() * .6f }
                left--; syl
            }
            lvl = if (l > lvl) lvl + (l - lvl) * .6f else lvl * .88f + l * .12f
            delay(32)
        }
    }
    Canvas(Modifier.size(size)) {
        val sec = if (reduce) 0f else t
        val w = this.size.minDimension
        val mid = Offset(w / 2, w / 2)
        val small = w < 30.dp.toPx()
        fun wave(per: Float, off: Float = 0f) = (((sec + off) / per) % 1f)
        val grey = Color(0xFFD1D1D6)
        val c = if (sleep != null) grey else color
        val core = when {
            sleep != null -> .9f
            rec -> .85f + .6f * lvl
            else -> .9f + .14f * (.5f + .5f * sin(wave(3.2f) * 2 * Math.PI.toFloat()))
        }
        val r0 = w * .19f * core
        if (sleep == null) drawCircle(Brush.radialGradient(listOf(c.copy(alpha = if (rec) .3f + .3f * lvl else .45f), c.copy(alpha = 0f)), center = mid, radius = r0 + w * .35f), radius = r0 + w * .35f, center = mid)
        drawCircle(c, r0, mid)
        val r1 = w * (.5f - .17f); val r2 = w * .5f
        val s1 = (if (small) 1.5f else 2f).dp.toPx(); val s2 = (if (small) 1f else 1.5f).dp.toPx()
        when {
            sleep != null -> {
                drawCircle(Color(0xFFE5E5EA), r1 - s1 / 2, mid, style = Stroke(s1))
                val sw = 4.dp.toPx()
                drawCircle(Color(0xFFE5E5EA), r2 - sw / 2, mid, style = Stroke(sw))
                drawArc(color, -90f, 360f * sleep.coerceIn(0f, 1f), false, Offset(sw / 2, sw / 2), Size(w - sw, w - sw), style = Stroke(sw, cap = StrokeCap.Round))
            }
            rec -> {
                drawCircle(c.copy(alpha = .45f + .45f * lvl), (r1 - s1 / 2) * (1f + .3f * lvl), mid, style = Stroke(s1))
                drawCircle(c.copy(alpha = .2f + .4f * lvl), (r2 - s2 / 2) * (1f + .5f * lvl), mid, style = Stroke(s2))
            }
            st == SheetSt.RECOG || st == SheetSt.THINK || st == SheetSt.UP -> {
                rotate(360f * wave(1.6f), mid) {
                    drawCircle(c.copy(alpha = .8f), r1 - s1 / 2, mid, style = Stroke(s1,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                }
                drawCircle(c.copy(alpha = .2f), r2 - s2 / 2, mid, style = Stroke(s2))
            }
            else -> {
                drawCircle(c.copy(alpha = .45f), r1 - s1 / 2, mid, style = Stroke(s1))
                drawCircle(c.copy(alpha = .2f), r2 - s2 / 2, mid, style = Stroke(s2))
            }
        }
    }
}

/**
 * Строка над лентой: голоса ещё нет (качается, не скачан, не скачалось) или мозг не подключён (без шутки; «Подключить» — экран мозга,
 * «Назад» — снова лист). Пока голоса нет, строка не пропадает: лист могли открыть раньше, чем докачалось, или загрузка оборвалась.
 * «Скачать» / «Повторить» запускают загрузку прямо отсюда — дальше та же строка показывает проценты.
 */
@Composable
private fun SheetStrip(noBrain: Boolean, onConnect: () -> Unit) {
    val ctx = LocalContext.current
    val dl by ModelDownload.state.collectAsState()
    val installed by App.instance.voice.installed.collectAsState()
    val pct = (dl as? ModelDownload.State.Running)?.percent
    val failed = dl is ModelDownload.State.Failed
    val noVoice = !installed
    if (!noVoice && !noBrain) return
    val (icon, text, act) = when {
        pct != null -> Triple("", tr(R.string.sheet_strip_dl, pct), null)
        noVoice && failed -> Triple("", tr(R.string.sheet_strip_dl_failed), tr(R.string.sheet_strip_retry) to { ModelDownload.start(ctx) })
        noVoice -> Triple("", tr(R.string.sheet_strip_no_voice), tr(R.string.voice_download) to { ModelDownload.start(ctx) })
        else -> Triple("", tr(R.string.sheet_strip_no_brain), tr(R.string.ui_connect) to onConnect)
    }
    // Без плашки и значков: серая строка и синее действие.
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 13.sp, color = Ink.soft, modifier = Modifier.weight(1f).padding(vertical = 6.dp))
        if (act != null) TextButton(act.first, onClick = act.second)
    }
}

/** Один раз после мастера — у боковой кнопки корпуса: откуда берётся лист (на незнакомом телефоне — «Домой»). */
@Composable
private fun SideCue(modifier: Modifier) {
    val known = SideKey.read(LocalContext.current) != SideKey.State.UNKNOWN
    LaunchedEffect(Unit) { delay(6000); Sheet.sideCue.value = false }
    Row(modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(top = 150.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(tr(if (known) R.string.sheet_cue_side else R.string.sheet_cue_home), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White,
            modifier = Modifier.shadow(10.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)).background(Ink.ink).padding(horizontal = 12.dp, vertical = 8.dp))
        Text("▶", fontSize = 12.sp, color = Ink.ink, modifier = Modifier.padding(start = 0.dp))
    }
}

@Composable private fun imeBottom(d: Density) = WindowInsets.ime.getBottom(d)
@Composable private fun navBottom(d: Density) = WindowInsets.navigationBars.getBottom(d)
