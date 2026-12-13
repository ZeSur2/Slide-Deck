package com.ali.slidedeck.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ali.slidedeck.data.AppCatalog

/** Palette: near-black, soft grey cards, light pills. */
object C {
    val Bg = Color(0xFF0A0A0B)
    val Card = Color(0xFF1B1B1D)
    val Stroke = Color(0xFF2B2B2E)
    val Pill = Color(0xFF2A2A2D)
    val PillOn = Color(0xFF48484C)
    val Light = Color(0xFFF1F1F3)
    val Text = Color(0xFFF3F3F4)
    val Sub = Color(0xFF9B9BA1)
    val Danger = Color(0xFFFF8F85)
}

val Sans: FontFamily = FontFamily.SansSerif

@Composable
fun Txt(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 15.sp,
    color: Color = C.Text,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Start,
    spacing: TextUnit = TextUnit.Unspecified,
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color, fontSize = size, fontWeight = weight, fontFamily = Sans,
            textAlign = align, letterSpacing = spacing,
        ),
    )
}

/** Press feedback: a small squish instead of a ripple. */
@Composable
fun Modifier.tap(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.96f else 1f, label = "tap")
    return this
        .graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun CardBox(
    modifier: Modifier = Modifier,
    pad: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier.fillMaxWidth().background(C.Card, shape).border(1.dp, C.Stroke, shape).padding(pad),
        content = content,
    )
}

@Composable
fun Pill(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    color: Color = C.Text,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(if (selected) C.PillOn else C.Pill, label = "pill")
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(bg, shape)
            .border(if (selected) 2.dp else 0.dp, if (selected) Color(0xFFBDBDC2) else Color.Transparent, shape)
            .tap(enabled, onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(label, size = 15.sp, color = if (enabled) color else C.Sub, maxLines = 1)
    }
}

@Composable
fun FilledButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(if (enabled) C.Light else C.Pill, shape)
            .tap(enabled, onClick)
            .padding(horizontal = 28.dp, vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(label, size = 16.sp, weight = FontWeight.SemiBold, color = if (enabled) Color(0xFF111113) else C.Sub, maxLines = 1)
    }
}

enum class Glyph { Back, Plus, Close, Check, Trash }

@Composable
fun RoundButton(glyph: Glyph, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = C.Text) {
    Box(
        modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(C.Bg, CircleShape)
            .border(1.dp, C.Stroke, CircleShape)
            .tap(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val w = size.width
            val h = size.height
            val sw = 2.2.dp.toPx()
            fun ln(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(tint, Offset(x1 * w, y1 * h), Offset(x2 * w, y2 * h), sw, StrokeCap.Round)
            when (glyph) {
                Glyph.Back -> { ln(.85f, .5f, .15f, .5f); ln(.45f, .2f, .15f, .5f); ln(.45f, .8f, .15f, .5f) }
                Glyph.Plus -> { ln(.5f, .12f, .5f, .88f); ln(.12f, .5f, .88f, .5f) }
                Glyph.Close -> { ln(.2f, .2f, .8f, .8f); ln(.8f, .2f, .2f, .8f) }
                Glyph.Check -> { ln(.16f, .54f, .42f, .78f); ln(.42f, .78f, .86f, .26f) }
                Glyph.Trash -> {
                    ln(.14f, .26f, .86f, .26f); ln(.38f, .26f, .38f, .12f); ln(.38f, .12f, .62f, .12f)
                    ln(.62f, .12f, .62f, .26f); ln(.24f, .26f, .3f, .88f); ln(.76f, .26f, .7f, .88f)
                    ln(.3f, .88f, .7f, .88f)
                }
            }
        }
    }
}

@Composable
fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (checked) 22.dp else 0.dp, label = "toggle")
    Box(
        Modifier
            .size(52.dp, 30.dp)
            .clip(CircleShape)
            .background(if (checked) C.Light else C.PillOn, CircleShape)
            .tap { onChange(!checked) }
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset(x = x)
                .size(24.dp)
                .clip(CircleShape)
                .background(if (checked) Color(0xFF111113) else Color(0xFFBDBDC2), CircleShape)
        )
    }
}

/** Big light title with round buttons above it, like the reference screen. */
@Composable
fun Header(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) RoundButton(Glyph.Back, onBack) else Spacer(Modifier.size(52.dp))
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
        Spacer(Modifier.height(18.dp))
        Txt(title, size = 38.sp, weight = FontWeight.Light, spacing = (-1).sp)
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Txt(subtitle, size = 15.sp, color = C.Sub)
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Txt(text, size = 14.sp, color = C.Sub, weight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp, top = 6.dp))
}

@Composable
fun PillField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .background(C.Pill, RoundedCornerShape(50))
            .padding(horizontal = 20.dp, vertical = 15.dp),
    ) {
        if (value.isEmpty()) Txt(hint, color = C.Sub, size = 16.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = C.Text, fontSize = 16.sp, fontFamily = Sans),
            cursorBrush = SolidColor(C.Text),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun AppIcon(component: String, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(AppCatalog.cachedIcon(component), component) {
        value = AppCatalog.icon(ctx, component)
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        bmp?.let { Image(bitmap = it, contentDescription = null, modifier = Modifier.size(size)) }
    }
}
