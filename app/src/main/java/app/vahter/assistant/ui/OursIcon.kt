package app.vahter.assistant.ui

import app.vahter.assistant.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.vahter.assistant.assistant.SheetSt
import app.vahter.assistant.assistant.VMark

/** Значок «Вахтёр»: белая плитка со знаком «волна» — тот же рисунок, что у значка приложения (ic_launcher_foreground). */
@Composable
fun OursIcon(size: Dp, radius: Dp = size * 0.31f, live: Boolean = false) {
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(Color.White), contentAlignment = Alignment.Center) {
        // знак занимает середину холста 108 (безопасная зона 66) — увеличиваем, чтобы в плитке он был того же размера, что на значке
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(size * 1.5f))
    }
}
