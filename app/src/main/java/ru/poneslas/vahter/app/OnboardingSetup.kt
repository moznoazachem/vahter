package ru.poneslas.vahter.app

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.Canvas
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import ru.poneslas.vahter.App
import ru.poneslas.vahter.R
import ru.poneslas.vahter.core.Policy
import ru.poneslas.vahter.actions.Registry
import ru.poneslas.vahter.core.Brains
import ru.poneslas.vahter.pisar.model.ModelDownload
import ru.poneslas.vahter.tr
import ru.poneslas.vahter.ui.Group
import ru.poneslas.vahter.ui.Ink
import ru.poneslas.vahter.ui.Item
import ru.poneslas.vahter.ui.LocalInCard
import ru.poneslas.vahter.ui.Progress
import ru.poneslas.vahter.ui.Sw

/** Всё, без чего Вахтёр не работает как задумано: голос скачан, боковая кнопка открывает его, мозг подключён. */
data class SetupState(val voice: Boolean, val button: Boolean, val brain: Boolean) {
    /** Нейросеть в первый запуск не входит: её подключают позже, там же, где её команды. */
    val left get() = listOf(voice, button).count { !it }
}

@Composable
fun setupState(activity: MainActivity): SetupState {
    val app = App.instance
    val installed by app.voice.installed.collectAsState()
    val keyV by app.keyVersion.collectAsState()
    @Suppress("UNUSED_VARIABLE") val r = activity.resumed.intValue // вернулись из системных настроек — перечитать
    val role = activity.getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT)
    val side = SideKey.read(activity)
    val button = role && (side == SideKey.State.UNKNOWN || side == SideKey.State.ASSISTANT)
    return SetupState(installed, button, remember(keyV) { app.hasKey(Brains.api.id) })
}

/**
 * Экран «Настроим» (макет «новый первый запуск», как мастер Писаря): серые карточки One UI. Сверху — три шага с кружками,
 * которые сами становятся галочками, когда вернулся из системы; ниже — «Что Вахтёру можно»: права уже выставлены по умолчанию,
 * можно только поменять. Разрешения Android здесь не просим — их спросят в момент, когда понадобятся.
 */
@Composable
fun ColumnScope.SetupStep(activity: MainActivity, st: SetupState, key: KeyCtl, scope: CoroutineScope) {
    val app = App.instance
    @Suppress("UNUSED_VARIABLE") val r = activity.resumed.intValue   // вернулись из системы — перечитать роль, микрофон, уведомления
    val state by app.conversation.state.collectAsState()
    val dl by ModelDownload.state.collectAsState()
    val running = dl as? ModelDownload.State.Running
    val error = (dl as? ModelDownload.State.Failed)?.reason
    val mic = activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val role = activity.getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT)
    var keyOpen by remember { mutableStateOf(false) }
    val legacy by app.voice.legacy.collectAsState()
    val fromPisar by app.voice.fromPisar.collectAsState()
    LaunchedEffect(r) { key.lookInPisar() }   // вернулись в приложение — Писарь могли поставить или дать ему ключ

    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text(tr(R.string.onb_setup_h), fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Ink.ink, modifier = Modifier.padding(start = 24.dp, top = 12.dp))
        Group(null) {
            StepRow(
                done = st.voice, busy = running != null, title = tr(R.string.wiz_voice_h),
                sub = when {
                    fromPisar -> tr(R.string.voice_from_pisar)
                    running != null -> tr(R.string.onb_voice_dl, running.percent)
                    st.voice && legacy -> tr(R.string.voice_legacy_sub)
                    st.voice -> tr(R.string.onb_voice_done)
                    error != null -> tr(R.string.voice_error, error)
                    else -> tr(R.string.onb_voice_sub)
                },
                progress = running?.percent.takeIf { !fromPisar },
                action = if (st.voice && legacy && running == null) tr(R.string.voice_upgrade) to { ModelDownload.start(activity) }
                else if (!st.voice && running == null) (if (error == null) tr(R.string.voice_download) else tr(R.string.wiz_voice_retry)) to {
                    // «Скачать» — и сразу системный запрос микрофона, пока качается модель.
                    ModelDownload.start(activity); if (!mic && !state.settings.micAsked) activity.askMic()
                } else null,
            )
            StepRow(
                done = st.button, title = tr(R.string.onb_btn),
                sub = when { st.button -> tr(R.string.onb_btn_done); !role -> tr(R.string.onb_btn_role_sub); else -> tr(R.string.onb_btn_key_sub, SideKey.now(activity)) },
                // Сразу в настройки телефона, без промежуточного окна: что там нажать, сказано в подписи строки.
                action = if (!st.button) tr(R.string.ui_setup) to {
                    if (!role) activity.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) else SideKey.open(activity)
                } else null,
            )
        }

        Group(tr(R.string.onb_may)) {
            // Только то, что работает сразу, без нейросети; остальное появится в настройках вместе с ключом.
            Registry.listed.filter { it.id in Registry.local }.forEach { t ->
                val p = Registry.policy(state.settings, t.id)
                // У календаря строки — глаголы («Смотреть»): вне раздела «Календарь» добавить, о чём речь.
                val title = if (t.group == tr(R.string.reg_group_calendar)) "${t.group}: ${t.title.lowercase()}" else t.title
                fun set(v: Policy) = app.conversation.updateSettings { it.copy(policy = it.policy + (t.id to v)) }
                if (t.def == Policy.AUTO && !t.alwaysAsk) {
                    // Безобидное — переключателем: можно или нельзя.
                    Item(title, t.sub, end = { Sw(p != Policy.OFF) }) { set(if (p == Policy.OFF) Policy.AUTO else Policy.OFF) }
                } else {
                    // Остальное — словом по кругу: Спрашивать → Сразу → Нельзя.
                    val order = if (t.alwaysAsk) listOf(Policy.ASK, Policy.OFF) else listOf(Policy.ASK, Policy.AUTO, Policy.OFF)
                    Item(title, t.sub, trailing = policyWord(p), trailingColor = if (p == Policy.OFF) Ink.faint else Ink.accent) {
                        set(order[(order.indexOf(p) + 1) % order.size])
                    }
                }
            }
            // Уведомления — пока открыт экран приложения: из листа системное окно показать нечем.
            val notif = activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            val on = notif && state.settings.notifyAnswers
            Item(tr(R.string.set_notif), tr(R.string.wiz_notif_sub), end = { Sw(on) }) {
                if (!notif) { app.conversation.updateSettings { it.copy(notifAsked = true, notifyAnswers = true) }; activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2) }
                else app.conversation.updateSettings { it.copy(notifyAnswers = !it.notifyAnswers) }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Note(text: String) = Text(text, fontSize = 13.sp, color = Ink.soft, modifier = Modifier.padding(start = 32.dp, end = 24.dp, top = 8.dp))

/** Шаг настройки: кружок (пусто · крутится · синяя галочка), название, пояснение, справа — голубая кнопка действия. */
@Composable
private fun StepRow(done: Boolean, title: String, sub: String, action: Pair<String, () -> Unit>?, busy: Boolean = false, progress: Int? = null) {
    val line = Ink.line
    val inCard = LocalInCard.current
    Row(
        Modifier.fillMaxWidth()
            .then(if (inCard) Modifier.drawBehind { drawLine(line, Offset(18.dp.toPx(), 0f), Offset(size.width - 18.dp.toPx(), 0f), 1.dp.toPx()) } else Modifier)
            .heightIn(min = 62.dp).padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Слева маленькая точка состояния, как у строки «Статус»: зелёная, когда шаг сделан, серая, когда ещё нет. На чекбокс не похожа.
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = Ink.accent, strokeWidth = 2.dp)
            else Box(Modifier.size(7.dp).clip(CircleShape).background(if (done) Ink.ok else Ink.faint))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = Ink.ink)
            Text(sub, fontSize = 13.sp, color = Ink.soft, modifier = Modifier.padding(top = 2.dp))
            if (progress != null) Box(Modifier.padding(top = 6.dp)) { Progress(progress) }
        }
        if (action != null) {
            Spacer(Modifier.width(10.dp))
            // Действие в строке, как в системных настройках: синий текст без подложки, нажимается с запасом вокруг.
            Text(action.first, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink.accent,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { action.second() }.padding(horizontal = 10.dp, vertical = 10.dp))
        }
    }
}

/**
 * Третий экран первого запуска: команды, которым нужна нейросеть. Тот же ввод ключа, что в настройках ([KeyInline]);
 * подключили, и на месте поля появляются сами команды с доступами. Шаг необязательный: «Готово» доступно всегда.
 */
@Composable
fun ColumnScope.CloudStep(activity: MainActivity, st: SetupState, key: KeyCtl, scope: CoroutineScope) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text(tr(R.string.set_cloud), fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Ink.ink, modifier = Modifier.padding(start = 24.dp, top = 12.dp))
        Text(tr(R.string.onb_cloud_sub), fontSize = 14.sp, color = Ink.soft, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 14.dp))
        if (!st.brain) {
            Group(null) { KeyInline(key, onCancel = null) { key.connect(scope) } }
            Note(tr(R.string.onb_cloud_list))
        } else {
            Group(null) { StepRow(done = true, title = Brains.api.title, sub = tr(R.string.onb_brain_done), action = null) }
            Registry.groups.forEach { g ->
                val tools = Registry.listed.filter { it.group == g && it.id !in Registry.local }
                if (tools.isNotEmpty()) Group(g) { ToolRows(activity, tools) }
            }
        }
    }
}
