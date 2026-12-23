package ru.poneslas.vahter.ui

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import ru.poneslas.vahter.R
import androidx.compose.ui.Modifier
import ru.poneslas.vahter.tr
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Icon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.navigationBarsPadding

/** Строительные блоки экранов — по правилам docs/design/prototype/app.css (имена классов в комментариях). */

/** .topbar: [назад] заголовок 19 / подзаголовок 12 с точкой связи, справа — действия. */
@Composable
fun TopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)?, dot: Color? = null, backIcon: Int = Ic.back, titleIcon: Int? = null, titleEmoji: String? = null, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 52.dp).padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconBtn(backIcon, tr(R.string.ui_back), onClick = onBack)
        Column(Modifier.weight(1f).padding(start = if (onBack != null) 6.dp else 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (titleEmoji != null) { Text(titleEmoji, fontSize = 19.sp); Spacer(Modifier.width(8.dp)) }
                else if (titleIcon != null) { Icon(painterResource(titleIcon), null, Modifier.size(20.dp), tint = Ink.ink); Spacer(Modifier.width(8.dp)) }
                Text(title, fontSize = 19.sp, lineHeight = 1.2.em, fontWeight = FontWeight.SemiBold, color = Ink.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (subtitle != null) Row(verticalAlignment = Alignment.CenterVertically) {
                if (dot != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(dot)); Spacer(Modifier.width(6.dp)) }
                Text(subtitle, fontSize = 12.sp, lineHeight = 1.3.em, color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions()
    }
}

/** .iconbtn: круг 44, иконка 20. */
@Composable
fun IconBtn(icon: Int, label: String, size: Dp = 44.dp, tint: Color = Ink.ink, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = tint)
    }
}

/** .lh: заголовок раздела. */
@Composable
fun Section(title: String) =
    Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink.soft, modifier = Modifier.padding(start = 32.dp, end = 20.dp, top = 22.dp, bottom = 2.dp))

/** .li: иконка 24 · заголовок 15.5/500 · пояснение 13 (до двух строк); .warn — красным с треугольником. */
@Composable
fun Item(
    title: String, subtitle: String? = null, warn: Boolean = false, trailing: String? = null, trailingColor: Color = Ink.soft,
    divider: Boolean = true,
    /** Стрелка «на страницу»; у строки с переключателем её нет — как в настройках Samsung. */
    chevron: Boolean = true,
    icon: Int? = null, end: (@Composable () -> Unit)? = null, modifier: Modifier = Modifier, minHeight: Dp = 64.dp,
    /** Свой эмодзи вместо значка (значок режима «emoji:…»). */
    emoji: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val line = Ink.line
    val inCard = LocalInCard.current && divider
    Row(
        modifier.fillMaxWidth().let { if (inCard) it.drawBehind { drawLine(line, Offset(18.dp.toPx(), 0f), Offset(size.width - 18.dp.toPx(), 0f), 1.dp.toPx()) } else it }
            .heightIn(min = 58.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Как в Писаре: значков слева нет; эмодзи — только у своих режимов, это их имя.
        if (emoji != null && !warn) { Text(emoji, fontSize = 18.sp); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, lineHeight = 22.sp, color = Ink.ink)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, lineHeight = 17.sp, color = if (warn) Ink.accent else Ink.soft,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        if (trailing != null) Text(trailing, fontSize = 14.sp, color = trailingColor, modifier = Modifier.padding(start = 12.dp))
        if (end != null) { Spacer(Modifier.width(12.dp)); end() }
        else if (chevron && onClick != null && trailing == null) { Spacer(Modifier.width(8.dp)); Chevron() }
    }
}

/** Стрелка в конце строки, которая открывает другую страницу (OneChevron Писаря). */
@Composable
fun Chevron() = Icon(painterResource(Ic.chev), null, Modifier.size(20.dp).graphicsLayer { rotationZ = -90f }, tint = Ink.faint)

/** .lirow + .swbtn: строка-ссылка и отдельный переключатель за тонкой чертой. */
@Composable
fun ItemWithSwitch(title: String, subtitle: String?, icon: Int?, on: Boolean, onToggle: () -> Unit, onClick: () -> Unit) {
    val line = Ink.line
    val inCard = LocalInCard.current
    Row(Modifier.fillMaxWidth().let { if (inCard) it.drawBehind { drawLine(line, Offset(18.dp.toPx(), 0f), Offset(size.width - 18.dp.toPx(), 0f), 1.dp.toPx()) } else it },
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Item(title, subtitle, icon = icon, divider = false, chevron = false, onClick = onClick) }
        Box(Modifier.width(1.dp).height(24.dp).background(Ink.faint.copy(alpha = .55f)))
        Box(Modifier.height(44.dp).clickable(onClick = onToggle).padding(start = 14.dp, end = 20.dp), contentAlignment = Alignment.Center) { Sw(on) }
    }
}

@Composable
fun Sw(on: Boolean) {
    val track by animateColorAsState(if (on) Ink.accent else Ink.swOff, label = "sw")
    val shift by animateDpAsState(if (on) 16.dp else 0.dp, label = "sw")
    Box(Modifier.size(38.dp, 22.dp).clip(RoundedCornerShape(11.dp)).background(track).padding(2.5.dp)) {
        Box(Modifier.offset(x = shift).size(17.dp).clip(CircleShape).background(Color.White))
    }
}

/** Строка внутри карточки рисует над собой тонкую линию (SettingsGroup Писаря); над первой её закрывает карточка. */
val LocalInCard = compositionLocalOf { false }

/** Белая карточка Писаря: скругление 26, между строками — тонкие линии с отступом 18. */
@Composable
fun SetCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val surf = Ink.surf
    Column(modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(26.dp)).background(surf)
        .drawWithContent { drawContent(); drawRect(surf, size = Size(size.width, 1.dp.toPx())) }) {
        CompositionLocalProvider(LocalInCard provides true) { content() }
    }
}

/** Раздел настроек: серый заголовок над белой карточкой, отступ от краёв 12 (как SettingsGroup Писаря). */
@Composable
fun Group(title: String?, content: @Composable ColumnScope.() -> Unit) = Column {
    if (title != null) Section(title)
    SetCard(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp), content = content)
}

/** .divider */
@Composable
fun Divider() = Box(Modifier.padding(horizontal = 22.dp, vertical = 4.dp).fillMaxWidth().height(1.dp).background(Ink.line))

/** .fbtn: тёмная «таблетка». */
@Composable
fun PrimaryButton(label: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(50)).background(if (enabled) Ink.accent else Ink.swOff)
        .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 22.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, softWrap = false)   // кнопка не ломает слово
    }
}

/** .tbtn: синяя текстовая кнопка 13.5. */
@Composable
fun TextButton(label: String, color: Color = Ink.serverD, onClick: () -> Unit) {
    Text(label, color = color, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp))
}

/** .note: янтарная; .note.ok — зелёная; .note.bad — красная. */
@Composable
fun Note(text: String, ok: Boolean? = null, modifier: Modifier = Modifier) {
    Text(text, fontSize = 13.sp, lineHeight = 1.4.em, color = when (ok) { true -> Ink.ok; false -> Ink.danger; null -> Ink.noteText },
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(when (ok) { true -> Ink.okT; false -> Ink.dangerT; null -> Ink.localT }).padding(horizontal = 12.dp, vertical = 10.dp))
}

/** .mnote: мелкое пояснение. */
@Composable
fun MNote(text: String, modifier: Modifier = Modifier) =
    Text(text, fontSize = 12.5.sp, lineHeight = 1.45.em, color = Ink.soft, modifier = modifier.padding(top = 6.dp))

/** .h2: крупный заголовок блока. */
@Composable
fun H2(text: String) = Text(text, fontSize = 22.sp, lineHeight = 1.2.em, fontWeight = FontWeight.SemiBold, color = Ink.ink, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))

/** .mchip: «таблетка» с рамкой; выбранная — тёмная. */
@Composable
fun MChip(label: String, on: Boolean, icon: Int? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(if (on) Ink.accent else Ink.surf).border(1.dp, if (on) Ink.accent else Ink.line, RoundedCornerShape(50))
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(painterResource(icon), null, Modifier.size(16.dp), tint = if (on) Color.White else Ink.ink); Spacer(Modifier.width(6.dp)) }
        Text(label, fontSize = 13.sp, color = if (on) Color.White else Ink.ink)
    }
}

/** .banner: карточка с иконкой, текстом, полосой и кнопками справа. */
@Composable
fun Banner(text: String, error: Boolean = false, progress: Int? = null, actions: List<Pair<String, () -> Unit>> = emptyList()) {
    Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Ink.surf)
        .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 6.dp)) {
        Icon(painterResource(if (error) Ic.warn else Ic.info), null, Modifier.padding(top = 2.dp).size(20.dp), tint = if (error) Ink.danger else Ink.localD)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(text, fontSize = 13.5.sp, lineHeight = 1.45.em, color = Ink.ink, modifier = Modifier.padding(bottom = if (actions.isEmpty() && progress == null) 6.dp else 0.dp))
            if (progress != null) Progress(progress, Modifier.padding(top = 6.dp, bottom = 8.dp))
            if (actions.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions.forEach { (t, a) -> TextButton(t, onClick = a) } }
        }
    }
}

/** .prog: полоса 6, янтарная. */
@Composable
fun Progress(percent: Int, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Ink.prog)) {
        Box(Modifier.fillMaxWidth((percent / 100f).coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Ink.local))
    }
}

@Composable
fun ScrollPage(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp), content = content)

/** .mform / .mform.canon: страница настроек — поля 16, сверху 12, между разделами 18. */
@Composable
fun FormPage(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp), content = content)

/** Раздел страницы настроек по канону (ui.js, sect): заголовок, карточка, пояснение. */
@Composable
fun PageSection(title: String?, note: String? = null, content: @Composable ColumnScope.() -> Unit) = Column {
    if (title != null) Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink.soft, modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 8.dp))
    SetCard(content = content)
    if (note != null) MNote(note, Modifier.padding(horizontal = 6.dp))
}

/** Строка «Статус» (ui.js, statusRow): точка и одна фраза — проверяется сама при входе на страницу, без плашек. [ok] null — проверяю. */
@Composable
fun StatusItem(ok: Boolean?, text: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 22.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(when (ok) { true -> Ink.ok; false -> Ink.danger; null -> Ink.local }))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(tr(R.string.conn_status), fontSize = 16.sp, color = Ink.ink)
            Text(text, fontSize = 13.sp, color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** «Умеет» — один компонент у всех мозгов (ui.js, capsCard): значок, что, коротко; чего нет — бледно. */
@Composable
fun CapItem(icon: Int, title: String, sub: String, on: Boolean) = Box(Modifier.alpha(if (on) 1f else .45f)) { Item(title, sub, icon = icon) }
