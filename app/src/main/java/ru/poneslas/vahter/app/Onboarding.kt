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
 * Первый запуск, один экран «Настройки» (24.12, вместо мастера из трёх): распознавание речи, боковая кнопка и две строки,
 * «Команды без интернета» и «Команды через нейросеть», в которые проваливаются. Ничего не блокирует: «Готово» доступно всегда.
 * Финал: MainActivity.finishOnboarding. [start] остался от мастера, чтобы адреса onb:N открывали тот же экран.
 */
@Composable
fun Onboarding(activity: MainActivity, @Suppress("UNUSED_PARAMETER") start: Int = 0, onDone: () -> Unit) {
    val st = setupState(activity)
    Column(Modifier.fillMaxSize().background(Ink.page).statusBarsPadding().navigationBarsPadding().padding(top = 16.dp, bottom = 22.dp)) {
        SetupStep(activity, st)
        Box(Modifier.fillMaxWidth().padding(top = 10.dp, start = 20.dp, end = 20.dp)) {
            Box(Modifier.align(Alignment.CenterEnd)) { PrimaryButton(tr(R.string.ui_done), onClick = onDone) }
        }
    }
}
