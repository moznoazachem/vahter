package app.vahter.assistant.app

import app.vahter.assistant.ui.PageSection
import app.vahter.assistant.ui.FormPage
import app.vahter.assistant.ui.Item
import app.vahter.assistant.ui.Ic
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import app.vahter.assistant.ui.TryVoice
import androidx.compose.ui.platform.LocalContext
import app.vahter.assistant.ui.PrimaryButton
import androidx.compose.foundation.shape.RoundedCornerShape
import app.vahter.assistant.R
import androidx.compose.ui.Modifier
import app.vahter.assistant.tr
import app.vahter.assistant.App
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import app.vahter.assistant.ui.Ink
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import app.vahter.assistant.ui.ScrollPage
import app.vahter.assistant.pisar.model.ModelDownload
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import app.vahter.assistant.ui.TopBar
import androidx.compose.runtime.getValue

/** Распознавание: скачать (≈240 МБ, с докачкой), прогрев, удалить. */
@Composable
fun VoicePage(onBack: () -> Unit) {
    val app = App.instance
    // По канону: «Модель» (что, где, сколько) → «Проверить» (та же кнопка, что в листе, с замочком).
    val installed by app.voice.installed.collectAsState()
    val dl by ModelDownload.state.collectAsState()
    TopBar(tr(R.string.set_voice_title), onBack = onBack)
    FormPage {
        PageSection(tr(R.string.voice_model_h)) {
            val pct = (dl as? ModelDownload.State.Running)?.percent
            val legacy by app.voice.legacy.collectAsState()
            val ctx = LocalContext.current
            val fromPisar by app.voice.fromPisar.collectAsState()
            Item(if (legacy) tr(R.string.voice_model_name_v3) else tr(R.string.voice_model_name),
                when { fromPisar -> tr(R.string.voice_from_pisar_long); pct != null && installed -> tr(R.string.set_voice_loading, pct); installed && legacy -> tr(R.string.voice_legacy_sub); installed -> tr(R.string.voice_model_ready); pct != null -> tr(R.string.set_voice_loading, pct); else -> tr(R.string.app_voice_none) },
                warn = !installed && pct == null, icon = Ic.wave)
            // Стоит v3 — v4 качается рядом, старая работает, пока новая не готова (как в Писаре).
            if (legacy && pct == null) Row(Modifier.fillMaxWidth().padding(end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.End) {
                PrimaryButton(tr(R.string.voice_upgrade)) { ModelDownload.start(ctx) }
            }
        }
        if (installed) PageSection(tr(R.string.voice_try_h), tr(R.string.voice_try_note)) {
            Box(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) { TryVoice() }
        } else Box(Modifier.padding(horizontal = 6.dp)) { VoiceBlock() }
    }
}

/** Скачивание голоса — как шаг «Модель» у Гига Писаря для Android: одна полоса, «Попробуйте здесь» в конце. */
@Composable
fun VoiceBlock() {
    val app = App.instance
    val ctx = LocalContext.current
    val state by ModelDownload.state.collectAsState()
    val installed by app.voice.installed.collectAsState()
    val running = state as? ModelDownload.State.Running
    val error = (state as? ModelDownload.State.Failed)?.reason
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when {
            installed -> {
                Text(tr(R.string.voice_ready_h), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink.ink)
                Text(tr(R.string.voice_ready_p), fontSize = 15.sp, color = Ink.soft)
                TryVoice()
            }
            running != null -> {
                Text(tr(R.string.voice_about), fontSize = 15.sp, color = Ink.soft)
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Ink.line)) {
                    Box(Modifier.fillMaxWidth(running.percent / 100f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Ink.accent))
                }
                Text(tr(R.string.app_voice_loading, running.percent), fontSize = 14.sp, color = Ink.ink)
            }
            else -> {
                Text(tr(R.string.voice_about), fontSize = 15.sp, color = Ink.soft)
                PrimaryButton(if (error == null) tr(R.string.voice_download) else tr(R.string.voice_retry)) { ModelDownload.start(ctx) }
                if (error != null) Text(tr(R.string.voice_error, error), fontSize = 14.sp, color = Ink.danger)
            }
        }
    }
}
