package com.ali.slidedeck.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.ui.AppIcon
import com.ali.slidedeck.ui.T
import com.ali.slidedeck.ui.TText
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** Normal launcher-size icons (spec: 48–52dp). */
const val ICON_DP = 50f
const val SUB_ICON_DP = 48f
const val CELL_DP = 56f

/** Extra width (dp) the drawer adds to the right of the tile for [appCount] sub-apps. */
fun drawerExtraDp(appCount: Int): Float = if (appCount == 0) 150f else 10f + appCount * CELL_DP

private const val FLING_VELOCITY = 650f
private val OpenSpec = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

/**
 * One slot. Collapsed = a single normal-size icon (folder glyph or primary app).
 * Drag/flick right: the mesh box grows to the right behind the sub-app icons on the same layer.
 * Width and reveal are driven in the draw/graphicsLayer phase, so the spring never recomposes.
 */
@Composable
fun SlotCard(
    slot: Folder,
    slotId: Int,
    tileW: Dp,
    tileH: Dp,
    maxW: Dp,
    expandedId: StateFlow<Int?>,
    onRequestExpand: () -> Unit,
    onSettledCollapsed: () -> Unit,
    onLaunch: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val phase = remember { mutableFloatStateOf(0f) }
    val openId by expandedId.collectAsState()
    val open = openId == slotId
    val accent = Color(slot.accent)

    val tileWPx = with(density) { tileW.toPx() }
    val rangePx = (with(density) { maxW.toPx() } - tileWPx).coerceAtLeast(1f)
    val cellPx = with(density) { CELL_DP.dp.toPx() }
    val borderPx = with(density) { 1.dp.toPx() }
    val radiusPx = with(density) { 2.dp.toPx() }

    // Mesh node colours sampled from the primary / sub-app icons.
    val meshColors by produceState(listOf(accent), slot.primary, slot.apps, slot.accent) {
        val comps = listOfNotNull(slot.primary) + slot.apps
        val cols = comps.mapNotNull { AppCatalog.dominantColor(ctx, it) }.map { Color(it) }
        value = cols.ifEmpty { listOf(accent) }
    }

    fun settle(target: Float, velocity: Float = 0f) {
        if (target > 0f && expandedId.value != slotId) onRequestExpand()
        scope.launch {
            progress.animateTo(target, OpenSpec, initialVelocity = velocity)
            if (target == 0f) onSettledCollapsed()
        }
    }

    // Drives the drifting mesh nodes while open; folds the box when another slot opens / tap outside / launch.
    LaunchedEffect(open) {
        if (open) {
            var last = 0L
            while (true) {
                withFrameNanos { n ->
                    if (last != 0L) phase.floatValue += (n - last) / 1e9f * 0.6f
                    last = n
                }
            }
        } else if (progress.value > 0f || progress.targetValue > 0f) {
            progress.animateTo(0f, OpenSpec)
            onSettledCollapsed()
        }
    }

    val showLabel = slot.showLabel && tileH >= 62.dp
    val iconDp = minOf(ICON_DP.dp, tileH - (if (showLabel) 18.dp else 4.dp), tileW - 4.dp).coerceAtLeast(28.dp)
    val subIconDp = minOf(SUB_ICON_DP.dp, tileH - 4.dp).coerceAtLeast(28.dp)

    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val p = progress.value
                if (p > 0.002f) {
                    val w = tileWPx + rangePx * p
                    val h = size.height
                    val a = (p * 2.2f).coerceAtMost(1f)
                    val corner = CornerRadius(radiusPx)
                    // #CC121417 dark frosted base
                    drawRoundRect(Color(0xCC121417).copy(alpha = 0.8f * a), Offset.Zero, Size(w, h), corner)
                    // dynamic mesh nodes
                    clipRect(0f, 0f, w, h) {
                        val t = phase.floatValue
                        val cols = meshColors
                        for (i in 0 until 4) {
                            val c = cols[i % cols.size]
                            val ang = t + i * 1.57f
                            val cx = w * (0.5f + 0.42f * cos(ang * 0.8f + i))
                            val cy = h * (0.5f + 0.38f * sin(ang + i * 1.9f))
                            drawRect(
                                Brush.radialGradient(
                                    listOf(c.copy(alpha = 0.34f * a), c.copy(alpha = 0f)),
                                    center = Offset(cx, cy),
                                    radius = h * 1.15f,
                                )
                            )
                        }
                    }
                    // crisp 1dp #33FFFFFF border, 2dp corners
                    drawRoundRect(
                        Color.White.copy(alpha = 0.2f * a),
                        Offset(borderPx / 2, borderPx / 2),
                        Size(w - borderPx, h - borderPx),
                        corner,
                        style = Stroke(borderPx),
                    )
                }
            }
            .pointerInput(rangePx, slotId) {
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        if (expandedId.value != slotId) onRequestExpand()
                    },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        scope.launch { progress.snapTo((progress.value + dx / rangePx).coerceIn(0f, 1f)) }
                    },
                    onDragEnd = {
                        val v = tracker.calculateVelocity().x
                        val target = when {
                            v > FLING_VELOCITY -> 1f
                            v < -FLING_VELOCITY -> 0f
                            progress.value > 0.4f -> 1f
                            else -> 0f
                        }
                        settle(target, v / rangePx)
                    },
                    onDragCancel = { settle(if (progress.value > 0.5f) 1f else 0f) },
                )
            },
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            // ── Primary tile: single normal-size icon ──────────────
            Box(
                Modifier
                    .width(tileW)
                    .fillMaxHeight()
                    .pointerInput(slotId, slot.mode, slot.primary) {
                        detectTapGestures(onTap = {
                            if (slot.isApp) onLaunch(slot.primary!!)
                            else settle(if (progress.targetValue > 0.5f) 0f else 1f)
                        })
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (slot.isApp) AppIcon(slot.primary!!, iconDp) else FolderIcon(slot, accent, iconDp)
                    if (showLabel) {
                        Spacer(Modifier.height(2.dp))
                        ShadowLabel(slot.name, Modifier.width(tileW - 4.dp))
                    }
                }
            }

            // ── Sub-apps, revealed as the mesh box passes ──────────
            if (slot.apps.isEmpty()) {
                TText(
                    "∅ empty — add apps in SlideDeck",
                    color = T.Dim, size = 9.sp, maxLines = 2,
                    modifier = Modifier
                        .width(140.dp)
                        .padding(start = 6.dp)
                        .graphicsLayer { alpha = ((progress.value - 0.3f) / 0.4f).coerceIn(0f, 1f) },
                )
            }
            slot.apps.forEachIndexed { i, component ->
                Box(
                    Modifier
                        .size(CELL_DP.dp, tileH)
                        .graphicsLayer {
                            val start = i * cellPx / rangePx
                            val a = ((progress.value - start) / (cellPx / rangePx + 0.08f)).coerceIn(0f, 1f)
                            alpha = a
                            translationX = (1f - a) * -12.dp.toPx()
                            val s = 0.85f + 0.15f * a
                            scaleX = s
                            scaleY = s
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = open,
                        ) { onLaunch(component) },
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(component, subIconDp)
                }
            }
        }
    }
}

/** Crisp folder glyph; the four notches show how many sub-apps are inside. */
@Composable
private fun FolderIcon(slot: Folder, accent: Color, iconDp: Dp) {
    val count = slot.apps.size.coerceIn(0, 4)
    Canvas(Modifier.size(iconDp)) {
        val w = size.width
        val h = size.height
        val sw = 1.6.dp.toPx()
        val tabTL = Offset(0.06f * w, 0.18f * h); val tabSz = Size(0.36f * w, 0.14f * h)
        val bodyTL = Offset(0.06f * w, 0.30f * h); val bodySz = Size(0.88f * w, 0.52f * h)
        drawRect(accent.copy(alpha = 0.16f), tabTL, tabSz)
        drawRect(accent.copy(alpha = 0.16f), bodyTL, bodySz)
        drawRect(accent, tabTL, tabSz, style = Stroke(sw))
        drawRect(accent, bodyTL, bodySz, style = Stroke(sw))
        for (i in 0 until 4) {
            val tl = Offset((0.16f + i * 0.19f) * w, 0.48f * h)
            val sz = Size(0.13f * w, 0.13f * w)
            if (i < count) drawRect(accent, tl, sz)
            else drawRect(accent.copy(alpha = 0.35f), tl, sz, style = Stroke(1.dp.toPx()))
        }
    }
}

@Composable
private fun ShadowLabel(text: String, modifier: Modifier) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = T.Text,
            fontSize = 9.sp,
            fontFamily = T.Mono,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            shadow = Shadow(Color.Black, Offset(0f, 1f), 4f),
        ),
    )
}
