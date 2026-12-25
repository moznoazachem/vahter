package app.vahter.assistant.app

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.drawBehind
import app.vahter.assistant.ui.VoiceRow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import app.vahter.assistant.ui.MNote
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import app.vahter.assistant.R
import app.vahter.assistant.core.Modes
import app.vahter.assistant.ui.Item
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.vahter.assistant.tr
import androidx.compose.ui.graphics.Color
import app.vahter.assistant.App
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Column
import app.vahter.assistant.ui.Note
import app.vahter.assistant.ui.BaseText
import app.vahter.assistant.ui.MChip
import androidx.compose.material3.Text
import app.vahter.assistant.core.Mode
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import app.vahter.assistant.ui.Ink
import app.vahter.assistant.ui.Sw
import androidx.compose.foundation.layout.Row
import app.vahter.assistant.ui.Ic
import androidx.compose.foundation.layout.Arrangement
import android.Manifest
import app.vahter.assistant.core.Brains
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import app.vahter.assistant.core.Primary
import app.vahter.assistant.ui.SetCard
import app.vahter.assistant.ui.FormPage
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import app.vahter.assistant.ui.TopBar
import app.vahter.assistant.ui.TextButton
import app.vahter.assistant.ui.Note
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.Activity
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import java.text.BreakIterator

/**
 * Страница агента (24.12, короткий вариант в стиле настроек): название, что делать, два переключателя. Редкое (значок, подписи,
 * что главное, нейросеть) спрятано под «Дополнительно». У встроенных меняется только «Что делать»; у Ассистента это «Свои правила».
 */
@Composable
fun ModePage(a: MainActivity, id: String) {
    val app = App.instance
    val conv = app.conversation
    val state by conv.state.collectAsState()
    val m = state.modes.firstOrNull { it.id == id } ?: return
    val main = m.id == Modes.MAIN
    val ro = m.builtin
    val ed: ((Mode) -> Mode) -> Unit = { f -> conv.editMode(m.id, f) }
    var more by remember(m.id) { mutableStateOf(false) }
    // Название обязательно: начал заполнять агента без названия, и «Назад» не выпускает, а поле подсвечивается.
    var needTitle by remember(m.id) { mutableStateOf(false) }
    val stuck = !ro && m.title.isBlank() && !conv.isBlankMode(m.id)
    androidx.activity.compose.BackHandler(stuck) { needTitle = true }
    TopBar(m.title.ifBlank { tr(R.string.mode_new_title) }, onBack = { if (stuck) needTitle = true else a.back() })
    FormPage {
        if (!ro) Field(tr(R.string.mode_title), m.title, tr(R.string.mode_title_hint), error = if (needTitle && m.title.isBlank()) tr(R.string.mode_title_need) else null) { v -> ed { it.copy(title = v) } }
        Column {
            Lh(tr(if (main) R.string.mode_rules else R.string.mode_prompt))
            Area(m.prompt, tr(if (main) R.string.mode_rules_hint else R.string.mode_prompt_hint)) { v -> ed { it.copy(prompt = v, promptEdited = true) } }
            // Своей кнопки диктовки здесь нет: у поля появляется плавающий микрофон Гига Писаря, а без Писаря текст печатают.
            val def = Modes.builtin.firstOrNull { it.id == m.id }?.prompt
            if (ro && !main && def != null && m.prompt != def) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(tr(R.string.mode_prompt_reset)) { ed { it.copy(prompt = def, promptEdited = false) } }
            }
            if (main) MNote(tr(R.string.mode_rules_note)) else if (ro) MNote(tr(R.string.mode_builtin_note))
        }
        if (!ro) SetCard {
            Item(tr(R.string.set_cap_vision), tr(R.string.mode_photo_sub), end = { Sw(m.accepts.photo) }) {
                ed { it.copy(accepts = it.accepts.copy(photo = !it.accepts.photo), primary = if (it.accepts.photo) Primary.VOICE else it.primary) }
            }
            Item(tr(R.string.set_cap_tools), tr(R.string.mode_tools_sub), end = { Sw(m.tools) }) { ed { it.copy(tools = !it.tools) } }
            Item(tr(R.string.mode_more), trailing = tr(if (more) R.string.mode_more_hide else R.string.mode_more_show), trailingColor = Ink.accent) { more = !more }
        }
        if (!ro && more) {
            Field(tr(R.string.mode_empty_label), m.hint, tr(R.string.mode_empty_hint)) { v -> ed { it.copy(hint = v) } }
            Field(tr(R.string.mode_ph_label), m.placeholder, tr(R.string.mode_whatsthis_ph)) { v -> ed { it.copy(placeholder = v) } }
            if (m.accepts.photo) Column {
                Lh(tr(R.string.mode_primary))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ink.chipBg).padding(3.dp)) {
                    listOf(Primary.VOICE to (tr(R.string.set_voice) to Ic.mic), Primary.PHOTO to (tr(R.string.set_cap_vision) to Ic.cam)).forEach { (v, tl) ->
                        val on = m.primary == v
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) Color.White else Color.Transparent)
                            .clickable(enabled = !ro) { ed { it.copy(primary = v) } }.padding(9.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(tl.second), null, Modifier.size(16.dp), tint = Ink.ink)
                            Spacer(Modifier.width(6.dp))
                            Text(tl.first, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
                MNote(if (m.primary == Primary.PHOTO) tr(R.string.mode_primary_photo_note)
                    else tr(R.string.mode_primary_voice_note))
            }
        }
        // Нейросеть агента: строка есть, только когда есть из чего выбирать (подключён свой сервер Hermes).
        val hermesOn = App.instance.hermesLink() != null
        if (hermesOn || m.brain == Brains.hermes.id) SetCard {
            Item(tr(R.string.key_h), Brains.byId(m.brain).title + if (m.accepts.photo && !Brains.byId(m.brain).vision) tr(R.string.mode_brain_needs_vision) else "", icon = Ic.spark,
                warn = m.brain == Brains.hermes.id && !hermesOn) {
                val opts = Brains.all.filter { !m.accepts.photo || it.vision }
                    .map { it.id to (it.title + if (it.id == Brains.hermes.id && !hermesOn) " · " + tr(R.string.mode_brain_hermes_off) else "") }
                a.choose(MainActivity.ChoiceDialog(tr(R.string.mode_brain_pick), opts, m.brain) { v -> conv.setBrain(m.id, v) })
            }
        }
        if (!m.builtin) {
            var ask by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(if (ask) tr(R.string.mode_delete_confirm) else tr(R.string.mode_delete), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink.danger,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { if (ask) { a.back(); conv.deleteMode(m.id) } else ask = true }.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }
}


/** .mform .lh */
@Composable
private fun Lh(t: String) = Text(t, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink.soft, modifier = Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp))

/** .fl: подпись 12.5/600 синим, поле .fin — рамка 1.5, скругление 12; в фокусе рамка тёмная. */
@Composable
private fun Field(label: String, value: String, placeholder: String, error: String? = null, onChange: (String) -> Unit) {
    Column {
        // Подпись поля как заголовок раздела: серая, синим в настройках только то, что нажимается.
        Text(error ?: label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (error != null) Ink.danger else Ink.soft, modifier = Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp))
        Input(value, placeholder, 14.sp, minHeight = 0.dp, onChange = onChange)
    }
}

/** .fieldarea: многострочное поле промпта. */
@Composable
private fun Area(value: String, placeholder: String, onChange: (String) -> Unit) = Input(value, placeholder, 13.5.sp, minHeight = 60.dp, onChange = onChange)

@Composable
private fun Input(value: String, placeholder: String, size: TextUnit, minHeight: Dp, onChange: (String) -> Unit) {
    var focus by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().heightIn(min = minHeight).clip(RoundedCornerShape(12.dp)).background(Color.White)
        .border(1.5.dp, if (focus) Ink.accent else Ink.line, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (value.isEmpty()) Text(placeholder, color = Ink.faint, fontSize = size)
        BasicTextField(value, onChange, textStyle = BaseText.copy(fontSize = size), cursorBrush = SolidColor(Ink.ink),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focus = it.isFocused })
    }
}

