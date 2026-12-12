package com.ali.slidedeck.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ali.slidedeck.data.AppCatalog

/** Shared terminal palette + primitives. */
object T {
    val Bg = Color(0xFF0B0C0E)
    val Glass = Color(0xCC121417)
    val Surface = Color(0xFF121417)
    val Line = Color(0x33FFFFFF)
    val LineSoft = Color(0x1AFFFFFF)
    val Text = Color(0xFFD6DCE2)
    val Dim = Color(0xFF7A848E)
    val Ok = Color(0xFF7FD48A)
    val Warn = Color(0xFFE0A458)
    val Bad = Color(0xFFD9706B)
    val Shape = RoundedCornerShape(2.dp)
    val Mono = FontFamily.Monospace
}

@Composable
fun TText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = T.Text,
    size: TextUnit = 13.sp,
    bold: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color,
            fontSize = size,
            fontFamily = T.Mono,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            letterSpacing = 0.5.sp,
        ),
    )
}

/** Bracketed terminal button: [ LABEL ] */
@Composable
fun TButton(
    label: String,
    modifier: Modifier = Modifier,
    color: Color = T.Text,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .border(1.dp, if (enabled) color.copy(alpha = 0.55f) else T.LineSoft, T.Shape)
            .background(if (enabled) color.copy(alpha = 0.08f) else Color.Transparent, T.Shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        TText("[ $label ]", color = if (enabled) color else T.Dim, size = 12.sp, bold = true, maxLines = 1)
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
