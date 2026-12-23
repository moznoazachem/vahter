package ru.poneslas.vahter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ru.poneslas.vahter.R
import kotlin.math.sin

/**
 * Сцена первого экрана мастера (app/Onboarding.kt): линия пульса на белом и «Вахтёр · на месте» с мигающим огоньком.
 * Остальные экраны мастера — настройка и проба — живые, без мультфильмов (макет «новый первый запуск», 23.12).
 */
enum class WizScene { WELCOME }

@Composable
fun WizArt(k: WizScene) = Box(Modifier.widthIn(max = 340.dp).fillMaxWidth().height(300.dp)) {
    // Иллюстрация фиксированного размера: крупный системный шрифт внутри не больше ×1,1, иначе подпись вылезает.
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.1f))) {
        when (k) { WizScene.WELCOME -> Logo() }
    }
}

@Composable
private fun BoxScope.Logo() {
    PulseLine(Modifier.align(Alignment.Center).padding(bottom = 34.dp).size(300.dp, 110.dp))
    // подпись без подложки: огонёк мигает — вахтёр на месте
    val lamp = loop(1600)
    val lp = .5f + .5f * sin(lamp * 2 * Math.PI.toFloat())
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp)
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).drawBehind { drawCircle(Ink.accent.copy(alpha = .7f * (1 - lp)), radius = size.minDimension / 2 + 7.dp.toPx() * lp) }
            .clip(CircleShape).background(Ink.accent.copy(alpha = .75f + .25f * (1 - lp))))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.intro_post), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .02.em, color = Ink.ink)
    }
}
