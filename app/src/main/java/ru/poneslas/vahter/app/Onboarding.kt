package ru.poneslas.vahter.app

import ru.poneslas.vahter.assistant.Sheet
import ru.poneslas.vahter.ui.WizScene
import ru.poneslas.vahter.ui.WizArt
import ru.poneslas.vahter.assistant.VahterTile
import ru.poneslas.vahter.ui.RecUi
import ru.poneslas.vahter.ui.VoiceRow
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.layout.Spacer
import ru.poneslas.vahter.ui.PrimaryButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import ru.poneslas.vahter.R
import androidx.lifecycle.repeatOnLifecycle
import ru.poneslas.vahter.core.FeedItem
import ru.poneslas.vahter.core.Modes
import ru.poneslas.vahter.ui.PulseLine
import ru.poneslas.vahter.ui.Item
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.rotate
import ru.poneslas.vahter.tr
import androidx.compose.ui.graphics.Color
import ru.poneslas.vahter.App
import androidx.compose.ui.res.painterResource
import ru.poneslas.vahter.ui.Note
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Text
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.StrokeCap
import android.app.role.RoleManager
import androidx.compose.ui.text.style.TextOverflow
import ru.poneslas.vahter.ui.Ink
import androidx.compose.foundation.layout.Row
import ru.poneslas.vahter.ui.Ic
import ru.poneslas.vahter.ui.comma1
import androidx.compose.foundation.layout.Arrangement
import ru.poneslas.vahter.core.Brains
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Icon
import ru.poneslas.vahter.ui.SetCard
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.collectAsState
import ru.poneslas.vahter.ui.Progress
import androidx.compose.foundation.layout.padding
import ru.poneslas.vahter.pisar.model.ModelDownload
import android.Manifest
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import ru.poneslas.vahter.ui.TextButton
import ru.poneslas.vahter.ui.Note
import android.provider.Settings
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.setValue
import ru.poneslas.vahter.ui.seconds
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import kotlin.math.sin
import ru.poneslas.vahter.assistant.SheetSt
import ru.poneslas.vahter.assistant.VMark

/**
 * Первый запуск, три экрана: приветствие с пульсом → «Настройки» в стиле Писаря (распознавание речи, боковая кнопка,
 * команды без интернета) → «Команды через нейросеть» (ключ и то, что он открывает). Экран «Попробуй» убран 24.12 как лишний.
 * Ничего не блокирует: «Далее» и «Готово» доступны всегда.
 * Финал: MainActivity.finishOnboarding.
 */
@Composable
fun Onboarding(activity: MainActivity, start: Int = 0, onDone: () -> Unit) {
    val steps = 3
    var step by rememberSaveable(start) { mutableIntStateOf(start.coerceIn(0, steps - 1)) }
    val app = App.instance
    val st = setupState(activity)
    val key = rememberKeyCtl(Brains.api)
    val scope = rememberCoroutineScope()
    val next: () -> Unit = { if (step >= steps - 1) onDone() else step += 1 }
    val back: () -> Unit = { if (step > 0) step -= 1 }
    BackHandler(step > 0) { back() }

    var skip: Pair<String, () -> Unit>? = null
    var primary: Pair<String, () -> Unit> = tr(R.string.ui_next) to next
    var primaryOn = true

    // Свайп вправо: назад.
    val swipeBack = rememberUpdatedState(back)
    val swipe = Modifier.pointerInput(step) {
        var dx = 0f
        detectHorizontalDragGestures(onDragStart = { dx = 0f }, onHorizontalDrag = { _, d -> dx += d }, onDragEnd = {
            if (dx > 60.dp.toPx()) swipeBack.value()
        })
    }
    // Приветствие на белом; настройка — серый фон с карточками, как в настройках телефона.
    val grey = step >= 1
    val side = if (grey) 0.dp else 24.dp
    Column(Modifier.fillMaxSize().background(if (grey) Ink.page else Color.White).then(swipe).statusBarsPadding().navigationBarsPadding()
        .padding(start = side, end = side, top = 16.dp, bottom = 22.dp)) {
        when (step) {
            0 -> {
                Box(Modifier.weight(1f).fillMaxWidth().heightIn(min = 300.dp), contentAlignment = Alignment.Center) { WizArt(WizScene.WELCOME) }
                Text(tr(R.string.intro_0_h), fontSize = 26.sp, lineHeight = 1.15.em, fontWeight = FontWeight.SemiBold, color = Ink.ink, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
                Text(tr(R.string.intro_0_p), fontSize = 15.sp, color = Ink.soft, modifier = Modifier.padding(bottom = 12.dp))
                primary = tr(R.string.ui_start) to next
            }
            1 -> {
                SetupStep(activity, st, key, scope)
                primary = tr(R.string.ui_next) to next   // всегда «Далее»: шаги можно доделать потом, слово «Пропустить» только путает
            }
            else -> {
                CloudStep(activity, st, key, scope)
                primary = tr(R.string.ui_done) to onDone   // ключ можно ввести и потом, в настройках
            }
        }
        StepDots(step, steps, Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp))
        Box(Modifier.fillMaxWidth().padding(top = 10.dp, start = if (grey) 20.dp else 0.dp, end = if (grey) 20.dp else 0.dp)) {
            Box(Modifier.align(Alignment.CenterStart)) { skip?.let { (t, a) -> TextButton(t, onClick = a) } }
            Box(Modifier.align(Alignment.CenterEnd)) { PrimaryButton(primary.first, enabled = primaryOn, onClick = primary.second) }
        }
    }
}

/**
 * Точки шагов как в Instagram (onboarding.js, onbDots): на виду не больше пяти, окно едет за текущим шагом; крайняя точка
 * мельче, если за ней есть ещё. Ширина постоянная — 4 × 7 + 20 + 4 × 6.
 */
@Composable
private fun StepDots(step: Int, steps: Int, modifier: Modifier = Modifier) {
    val k = minOf(steps, 5)
    val at = (step - 2).coerceIn(0, steps - k)
    Row(modifier.width(72.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        repeat(k) { j ->
            val i = at + j
            val edge = (j == 0 && i > 0) || (j == k - 1 && i < steps - 1)
            val w by animateDpAsState(if (i == step) 20.dp else if (edge) 4.dp else 7.dp, label = "dotW")
            val h by animateDpAsState(if (edge && i != step) 4.dp else 7.dp, label = "dotH")
            Box(Modifier.size(w, h).clip(RoundedCornerShape(4.dp)).background(if (i == step) Ink.ink else Ink.swOff))
        }
    }
}
