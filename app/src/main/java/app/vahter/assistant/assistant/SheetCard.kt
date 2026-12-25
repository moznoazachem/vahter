package app.vahter.assistant.assistant

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import android.net.Network
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import app.vahter.assistant.R
import app.vahter.assistant.core.Conversation
import app.vahter.assistant.core.Primary
import app.vahter.assistant.tr
import app.vahter.assistant.ui.BaseText
import app.vahter.assistant.ui.Ic
import app.vahter.assistant.ui.Ink
import app.vahter.assistant.ui.LineMode
import app.vahter.assistant.ui.RecUi
import app.vahter.assistant.ui.StateLine
import app.vahter.assistant.voice.Voice

/** Вызов боковой кнопкой уже отработан (счётчик [Sheet.autoListen] живёт дольше экрана). */
private var autoSeen = 0

/** Агенты вверху окна: простые кнопки с названием, выбранный синий. */
@Composable
internal fun AgentChips(state: Conversation.State, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        state.tabs.forEach { m ->
            val on = m.id == state.mode
            Text(m.title, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) Color.White else Ink.ink, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Ink.accent else Ink.page).clickable { onSelect(m.id) }
                    .padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

/** Есть ли интернет: система сама сообщает, когда сеть появилась или пропала. */
@Composable
private fun rememberOnline(): Boolean {
    val ctx = LocalContext.current
    val cm = remember { ctx.getSystemService(ConnectivityManager::class.java) }
    var on by remember { mutableStateOf(runCatching { cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }.getOrDefault(true)) }
    DisposableEffect(cm) {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { on = true }
            override fun onLost(network: Network) { on = cm.activeNetwork != null }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }
        onDispose { runCatching { cm.unregisterNetworkCallback(cb) } }
    }
    return on
}

/** Круглая боковая кнопка ряда: 44, бледно-синий фон, синий значок. */
@Composable
private fun Side(icon: Int, label: String, filled: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).background(if (filled) Ink.accent else Ink.localT).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(20.dp), tint = if (filled) Color.White else Ink.accent)
    }

/**
 * Нижний ряд окна (макет «Вариант О»): скрепка, линия состояния, клавиатура. Линия и есть кнопка разговора:
 * держишь и говоришь, отпустил, ушло; короткое нажатие включает запись без рук, она уходит сама после полутора секунд тишины
 * или по второму нажатию. Клавиатура меняет линию на поле ввода.
 */
@Composable
internal fun TalkRow(
    state: Conversation.State, voice: Voice, st: SheetSt, autoListen: StateFlow<Int>, placeholder: String,
    onDraft: (String) -> Unit, onSend: (String, String) -> Unit, onMessage: (String) -> Unit, onNeedMic: () -> Unit,
    onCamera: () -> Unit, onGallery: () -> Unit, onFile: (() -> Unit)?, locked: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val installed by voice.installed.collectAsState()
    val recording by voice.recording.collectAsState()
    var handsFree by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val online = rememberOnline()
    val onSendNow by rememberUpdatedState(onSend)
    val onMessageNow by rememberUpdatedState(onMessage)
    val onNeedMicNow by rememberUpdatedState(onNeedMic)
        val photoMain = !locked && state.current.primary == Primary.PHOTO && state.current.accepts.photo

    fun buzz() { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) }

    fun finish(send: Boolean) {
        handsFree = false
        if (RecUi.phase.value == RecUi.Phase.PROCESSING) return   // прошлая фраза ещё распознаётся
        if (!voice.recording.value) { RecUi.phase.value = RecUi.Phase.IDLE; return }
        if (!send) { voice.cancel(); RecUi.phase.value = RecUi.Phase.IDLE; return }
        RecUi.phase.value = RecUi.Phase.PROCESSING; buzz()
        scope.launch {
            val r = voice.stop()
            if (RecUi.phase.value == RecUi.Phase.PROCESSING) RecUi.phase.value = RecUi.Phase.IDLE
            when (r) {
                // Набранный, но не отправленный текст остаётся в поле: к сказанному он не приклеивается.
                is Voice.Result.Text -> onSendNow(r.text, tr(R.string.sheet_via_voice))
                Voice.Result.TooShort -> Unit
                Voice.Result.Empty -> onMessageNow(tr(R.string.cmp_empty_record))
                is Voice.Result.Failed -> onMessageNow(tr(R.string.cmp_not_recognized, r.message))
            }
        }
    }

    fun start(free: Boolean): Boolean {
        if (voice.recording.value || RecUi.phase.value != RecUi.Phase.IDLE) return false
        if (!voice.hasMic()) { onNeedMicNow(); return false }
        if (!voice.installed.value) { onMessageNow(tr(R.string.cmp_no_voice)); return false }
        if (!voice.start()) { onMessageNow(tr(R.string.cmp_mic_failed)); return false }
        handsFree = free
        RecUi.phase.value = RecUi.Phase.LISTENING; buzz()
        return true
    }

    DisposableEffect(Unit) {
        voice.onTimeout = { finish(send = true) }
        onDispose { if (voice.recording.value) voice.cancel(); RecUi.phase.value = RecUi.Phase.IDLE; voice.onTimeout = null }
    }
    // Микрофон остановили снаружи (окно спрятано, экран погас): линия возвращается в «жду».
    LaunchedEffect(recording) { if (!recording && RecUi.phase.value == RecUi.Phase.LISTENING) RecUi.phase.value = RecUi.Phase.IDLE }
    // Смена агента выбрасывает запись, ничего не уходит.
    LaunchedEffect(state.mode) { if (voice.recording.value) finish(send = false) }
    // Вызов боковой кнопкой с «Слушать сразу»: запись без рук.
    val auto by autoListen.collectAsState()
    LaunchedEffect(auto) { if (auto > autoSeen) { autoSeen = auto; typing = false; start(free = true) } }
    // Без рук: заговорили и замолчали на полторы секунды, фраза уходит сама.
    LaunchedEffect(recording, handsFree) {
        if (!recording || !handsFree) return@LaunchedEffect
        var spoke = false; var quiet = 0; var total = 0
        while (true) {
            delay(50); total += 50
            if (total < 300) continue   // вибрация при старте не считается речью
            if (voice.level > SPEECH_LEVEL) { spoke = true; quiet = 0 }
            else if (spoke) { quiet += 50; if (quiet >= SILENCE_MS) { finish(send = true); break } }
            // Никто так и не заговорил: микрофон не держим, ничего не уходит.
            else if (total >= NO_SPEECH_MS) { finish(send = false); break }
        }
    }

    val mode = when {
        st == SheetSt.REC -> LineMode.LISTEN
        st != SheetSt.IDLE -> LineMode.THINK
        !online -> LineMode.OFFLINE
        else -> LineMode.IDLE
    }
    val canAttach = !locked && (state.current.accepts.photo || onFile != null)   // заблокирован: ни камеры, ни галереи

    Column {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canAttach) Box {
                Side(Ic.clip, tr(R.string.cmp_attach)) { menu = true }
                DropdownMenu(menu, { menu = false }, containerColor = Ink.surf, shape = RoundedCornerShape(16.dp)) {
                    @Composable fun item(icon: Int, label: String, onClick: () -> Unit) = DropdownMenuItem(
                        text = { Text(label, fontSize = 15.sp, color = Ink.ink) },
                        leadingIcon = { Icon(painterResource(icon), null, Modifier.size(20.dp), tint = Ink.soft) },
                        onClick = { menu = false; onClick() })
                    if (state.current.accepts.photo) { item(Ic.cam, tr(R.string.cmp_camera), onCamera); item(Ic.image, tr(R.string.cmp_gallery), onGallery) }
                    if (onFile != null) item(Ic.doc, tr(R.string.cmp_file), onFile)
                }
            } else Spacer(Modifier.size(44.dp))

            if (typing) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                fun send() { if (state.draft.isNotBlank()) onSend(state.draft, tr(R.string.cmp_via_keyboard)) }
                Box(Modifier.weight(1f).padding(horizontal = 8.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(Ink.page)
                    .padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (state.draft.isEmpty()) Text(placeholder, color = Ink.faint, fontSize = 15.sp, maxLines = 1)
                    BasicTextField(state.draft, onDraft, textStyle = BaseText.copy(fontSize = 15.sp), cursorBrush = SolidColor(Ink.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                        maxLines = 4, modifier = Modifier.fillMaxWidth().focusRequester(focus))
                }
                if (state.draft.isNotBlank()) Side(Ic.send, tr(R.string.ui_send), filled = true) { send() }
                else Side(Ic.mic, tr(R.string.sheet_to_voice)) { typing = false }
            } else {
                val talk = tr(R.string.sheet_talk)
                Box(Modifier.weight(1f).height(88.dp).semantics { contentDescription = talk; onClick(label = talk) { if (voice.recording.value) finish(send = true) else start(free = true); true } }.pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        if (voice.recording.value) { tryAwaitRelease(); finish(send = true) }
                        else if (start(free = false)) {
                            val t0 = SystemClock.uptimeMillis()
                            tryAwaitRelease()
                            // Держал: отпустил, ушло. Коротко нажал: дальше без рук.
                            if (SystemClock.uptimeMillis() - t0 >= HOLD_MS) finish(send = true) else handsFree = true
                        }
                    })
                }, contentAlignment = Alignment.Center) {
                    StateLine(mode, Modifier.fillMaxWidth().height(88.dp).alpha(if (installed) 1f else .35f), level = { voice.level })
                    if (mode == LineMode.OFFLINE) Text(tr(R.string.sheet_offline), fontSize = 12.sp, color = Ink.soft, modifier = Modifier.align(Alignment.BottomCenter))
                    // Агент с камерой: главное действие здесь снимок.
                    if (photoMain && mode == LineMode.IDLE) Box(Modifier.size(46.dp).clip(CircleShape).background(Ink.accent)
                        .clickable(onClickLabel = tr(R.string.cmp_camera), onClick = onCamera), contentAlignment = Alignment.Center) {
                        Icon(painterResource(Ic.cam), tr(R.string.cmp_camera), Modifier.size(22.dp), tint = Color.White)
                    }
                }
                Side(Ic.kbd, tr(R.string.sheet_to_kbd)) { if (voice.recording.value) finish(send = false); typing = true }
            }
        }
    }
}

/** Громче этого уровня считаем речью, как в распознавании для других приложений (RecognizerService). */
private const val SPEECH_LEVEL = 0.3f
private const val SILENCE_MS = 1500
private const val NO_SPEECH_MS = 8000
private const val HOLD_MS = 400L
