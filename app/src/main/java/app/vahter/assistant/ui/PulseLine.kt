package app.vahter.assistant.ui

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Линия пульса из точек (макет «Вариант О»): кардиограмма бежит слева направо, свежий кусок яркий,
 * хвост гаснет, перед головой — короткий разрыв, края линии растворяются. Фоновой сетки нет.
 * [amp] — сила ударов 0…1 (в листе — от громкости голоса), [beat] — секунд на удар.
 */
@Composable
fun PulseLine(modifier: Modifier = Modifier, color: Color = Ink.accent, amp: () -> Float = { 1f }, beat: Float = 1.05f) {
    val ctx = LocalContext.current
    // Анимации выключены в системе — линия стоит.
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var t by remember { mutableFloatStateOf(1.6f) }
    if (!still) LaunchedEffect(Unit) {
        val s = withFrameNanos { it }
        while (true) withFrameNanos { t = 1.6f + (it - s) / 1e9f }
    }
    Canvas(modifier) {
        val pitch = 5.dp.toPx()
        val cols = max(8, (size.width / pitch).toInt())
        val half = 7                                   // строк точек вверх от середины
        val off = (size.width - (cols - 1) * pitch) / 2
        val mid = size.height * .58f                  // удар уходит вверх — середину чуть ниже, чтобы линия смотрелась по центру
        val speed = 26f                                // колонок в секунду
        val head = (t * speed) % cols
        val a = amp().coerceIn(0f, 1f)
        val rDot = 1.6.dp.toPx()
        fun edge(i: Int): Float { val u = (min(i, cols - 1 - i) / (cols * .3f)).coerceIn(0f, 1f); return u * u * (3 - 2 * u) }
        // Значение колонки — сильнейший отсчёт за время, пока голова её проходила: пик не проскочит.
        fun rowAt(i: Int, age: Float): Int {
            val t0 = t - age * cols / speed
            var best = 0f
            for (k in 0 until 6) { val v = a * ekg(((t0 - k / (6f * speed)) / beat).let { it - floor(it) }); if (abs(v) > abs(best)) best = v }
            return (best * half).roundToInt()
        }
        var prev: Int? = null
        for (i in 0 until cols) {
            val age = ((head - i) % cols + cols) % cols / cols   // 0 — только что, 1 — давно
            if (age > 1f - 3f / cols) { prev = null; continue } // разрыв перед головой
            val row = rowAt(i, age)
            val alpha = ((.14f + .86f * (1 - age).pow(1.4f)) * edge(i)).coerceIn(0f, 1f)
            if (alpha < .01f) { prev = row; continue }
            val x = off + i * pitch
            val c = color.copy(alpha = alpha)
            // Вертикальные отрезки пика — тоже точками, чтобы удар читался линией.
            val p = prev
            if (p != null && abs(row - p) > 1) {
                val step = if (row > p) 1 else -1
                var r = p + step
                while (r != row) { drawCircle(c, rDot, Offset(x, mid - r * pitch)); r += step }
            }
            drawCircle(c, if (age < 1.5f / cols) rDot * 1.25f else rDot, Offset(x, mid - row * pitch))
            prev = row
        }
    }
}

/** Один удар кардиограммы, p — фаза 0…1: зубец P, комплекс QRS, зубец T. */
private fun ekg(p: Float): Float {
    fun g(c: Float, w: Float, h: Float) = h * exp(-((p - c) / w).let { it * it })
    return g(.18f, .03f, .12f) + g(.30f, .010f, -.14f) + g(.335f, .012f, 1f) + g(.37f, .012f, -.28f) + g(.56f, .045f, .24f)
}

/** Что показывает линия в окне Вахтёра (макет «Вариант О»): жду, слушаю, думаю, нет связи. */
enum class LineMode { IDLE, LISTEN, THINK, OFFLINE }

/**
 * Линия состояния в окне Вахтёра. Жду: почти ровная линия едва дышит. Слушаю: пульс, удары от громкости [level].
 * Думаю: бледная ровная линия, по ней туда-обратно ездит огонёк с хвостом. Нет связи: одна серая точка ходит туда-сюда.
 * Картинки сменяют друг друга за ~0,3 с.
 */
@Composable
fun StateLine(mode: LineMode, modifier: Modifier = Modifier, level: () -> Float = { 0f }) {
    val ctx = LocalContext.current
    val still = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val aIdle by animateFloatAsState(if (mode == LineMode.IDLE) 1f else 0f, tween(300), label = "idle")
    val aListen by animateFloatAsState(if (mode == LineMode.LISTEN) 1f else 0f, tween(300), label = "listen")
    val aThink by animateFloatAsState(if (mode == LineMode.THINK) 1f else 0f, tween(300), label = "think")
    val aOff by animateFloatAsState(if (mode == LineMode.OFFLINE) 1f else 0f, tween(300), label = "off")
    var t by remember { mutableFloatStateOf(0f) }
    val slow by rememberUpdatedState(mode == LineMode.IDLE || mode == LineMode.OFFLINE)
    if (!still) LaunchedEffect(Unit) {
        val s = withFrameNanos { it }
        // В покое и без связи хватает ~15 кадров в секунду: линия едва движется, батарею не тратим.
        while (true) { withFrameNanos { t = (it - s) / 1e9f }; if (slow) delay(66) }
    }
    // Громкость: вверх сразу, вниз плавно, чтобы удары не дёргались.
    val env = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(mode == LineMode.LISTEN) {
        if (mode != LineMode.LISTEN) { env.floatValue = 0f; return@LaunchedEffect }
        while (true) { val l = level().coerceIn(0f, 1f); val v = env.floatValue; env.floatValue = if (l > v) v + (l - v) * .6f else v * .88f + l * .12f; delay(32) }
    }
    Box(modifier) {
        if (aListen > .01f) PulseLine(Modifier.matchParentSize().alpha(aListen), amp = { .18f + .82f * sqrt(env.floatValue) }, beat = .62f)
        Canvas(Modifier.matchParentSize()) {
            val pitch = 5.dp.toPx()
            val cols = max(8, (size.width / pitch).toInt())
            val off = (size.width - (cols - 1) * pitch) / 2
            val mid = size.height * .58f
            val r = 1.6.dp.toPx()
            fun edge(i: Int): Float { val u = (min(i, cols - 1 - i) / (cols * .3f)).coerceIn(0f, 1f); return u * u * (3 - 2 * u) }
            if (aIdle > .01f) for (i in 0 until cols) {
                val y = mid + 1.4.dp.toPx() * sin(i * .32f - t * 1.3f)
                drawCircle(Ink.accent.copy(alpha = (.5f * edge(i) * aIdle).coerceIn(0f, 1f)), r, Offset(off + i * pitch, y))
            }
            if (aThink > .01f) {
                val ph = t * 1.5f
                val pos = (.5f - .5f * cos(ph)) * (cols - 1) * .7f + (cols - 1) * .15f
                val dir = if (sin(ph) >= 0) 1 else -1
                for (i in 0 until cols) {
                    val dd = (pos - i) * dir
                    val e = edge(i) * aThink
                    val glow = if (dd >= 0) exp(-dd / 3.2f) else exp(dd * 1.5f)
                    drawCircle(Ink.accent.copy(alpha = (e * (.16f + .84f * glow)).coerceIn(0f, 1f)), r + glow * .6.dp.toPx(), Offset(off + i * pitch, mid))
                    if (glow > .35f) {
                        val c = Ink.accent.copy(alpha = (e * (glow - .35f) * .9f).coerceIn(0f, 1f))
                        drawCircle(c, 1.3.dp.toPx(), Offset(off + i * pitch, mid - pitch)); drawCircle(c, 1.3.dp.toPx(), Offset(off + i * pitch, mid + pitch))
                    }
                }
            }
            if (aOff > .01f) {
                val pos = (.5f - .5f * cos(t * .9f)) * (cols - 1) * .6f + (cols - 1) * .2f
                drawCircle(Color(0xFF8E8E93).copy(alpha = (aOff * edge(pos.roundToInt())).coerceIn(0f, 1f)), 2.2.dp.toPx(), Offset(off + pos * pitch, mid))
            }
        }
    }
}
