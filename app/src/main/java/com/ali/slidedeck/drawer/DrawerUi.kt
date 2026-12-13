package com.ali.slidedeck.drawer

import android.graphics.Rect
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.Dims
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.data.IconArt
import com.ali.slidedeck.ui.AppIcon
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val OpenSpec = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
private const val CLOSE_FLING = 650f

/** Where everything sits, in screen pixels. */
private class Geo(
    val group: RectF,   // tile (+ handle in App mode)
    val cols: Int,
    val rows: Int,
    val right: Boolean, // drawer grows to the right of the tile; false = to the left
    val up: Boolean,    // extra rows stack upward (widget near the bottom of the screen)
)

private fun computeGeo(
    n: Int, src: Rect?, fromHandle: Boolean, hasHandle: Boolean, dp: Float, w: Float, h: Float,
): Geo {
    val tileW = Dims.TILE * dp
    val handleW = Dims.HANDLE * dp
    val cell = Dims.CELL * dp
    val rowH = Dims.ROW * dp
    val groupW = tileW + if (hasHandle) handleW else 0f
    val margin = 8f * dp
    var cols = min(Dims.COLS, max(n, 1))

    val group = when {
        // Launcher did not report where the widget is: open centred instead of guessing wrong.
        src == null -> {
            val left = max(margin, (w - groupW - cols * cell) / 2f)
            RectF(left, h * 0.36f, left + groupW, h * 0.36f + 86f * dp)
        }
        // Tapped the handle: rebuild the whole tile from the handle's bounds (right edge, full height).
        fromHandle -> RectF(src.right - groupW, src.top.toFloat(), src.right.toFloat(), src.bottom.toFloat())
        else -> RectF(src)
    }

    fun fitsRight(c: Int) = group.right + c * cell <= w - margin
    fun fitsLeft(c: Int) = group.left - c * cell >= margin
    while (cols > 1 && !fitsRight(cols) && !fitsLeft(cols)) cols--
    val right = fitsRight(cols) || !fitsLeft(cols)

    val rows = ((n + cols - 1) / cols).coerceAtLeast(1)
    val boxH = group.height() + (rows - 1) * rowH
    val up = group.top + boxH > h - 24f * dp && group.bottom - boxH >= 0f
    return Geo(group, cols, rows, right, up)
}

/**
 * The drawer. One spring-driven progress value (Spring.StiffnessMediumLow) drives everything in the draw /
 * graphicsLayer phase, so it never recomposes while animating.
 *  - up to 6 sub-apps: one row, the mesh box grows sideways out of the tile
 *  - more: the box grows sideways first, then opens downward (or upward) row by row as one whole box
 */
@Composable
fun DrawerScreen(
    slot: Folder,
    src: Rect?,
    fromHandle: Boolean,
    onLaunch: (String) -> Unit,
    onFinish: () -> Unit,
) {
    val ctx = LocalContext.current
    val d = LocalDensity.current
    val dm = ctx.resources.displayMetrics
    val dp = dm.density
    val hasHandle = slot.isApp
    val geo = remember(slot, src) {
        computeGeo(slot.apps.size, src, fromHandle, hasHandle, dp, dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
    }
    val cell = Dims.CELL * dp
    val rowH = Dims.ROW * dp
    val tileW = Dims.TILE * dp
    val handleW = Dims.HANDLE * dp
    val groupW = geo.group.width()
    val groupH = geo.group.height()
    val wSplit = if (geo.rows == 1) 1f else 0.45f
    val accent = Color(slot.accent)

    val progress = remember { Animatable(0f) }
    val phase = remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }

    val meshColors by produceState(listOf(accent), slot) {
        val comps = listOfNotNull(slot.primary) + slot.apps
        val cols = comps.mapNotNull { AppCatalog.dominantColor(ctx, it) }.map { Color(it) }
        value = cols.ifEmpty { listOf(accent) }
    }

    val iconPx = (Dims.ICON * dp).roundToInt()
    val tileBmp = remember(slot) {
        (if (slot.isApp) AppCatalog.iconSync(ctx, slot.primary!!, iconPx)
        else IconArt.folder(slot.accent.toInt(), slot.apps.size, iconPx))?.asImageBitmap()
    }

    fun collapse() {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, OpenSpec)
            onFinish()
        }
    }

    LaunchedEffect(Unit) { progress.animateTo(1f, OpenSpec) }

    // Slowly drifting mesh nodes while open.
    LaunchedEffect(closing) {
        if (!closing) {
            var last = 0L
            while (true) {
                withFrameNanos { t ->
                    if (last != 0L) phase.floatValue += (t - last) / 1e9f * 0.6f
                    last = t
                }
            }
        }
    }

    BackHandler { collapse() }

    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val pv = progress.value
                if (pv > 0.002f) {
                    val wF = (pv / wSplit).coerceIn(0f, 1.04f)
                    val hF = if (geo.rows == 1) 0f else ((pv - wSplit) / (1f - wSplit)).coerceIn(0f, 1.04f)
                    val bw = groupW + geo.cols * cell * wF
                    val bh = groupH + (geo.rows - 1) * rowH * hF
                    val left = if (geo.right) geo.group.left else geo.group.right - bw
                    val top = if (geo.up) geo.group.bottom - bh else geo.group.top
                    val a = (pv * 2.2f).coerceAtMost(1f)
                    val corner = CornerRadius(2.dp.toPx())
                    val bpx = 1.dp.toPx()
                    translate(left, top) {
                        // #CC121417 dark frosted base
                        drawRoundRect(Color(0xCC121417).copy(alpha = 0.8f * a), Offset.Zero, Size(bw, bh), corner)
                        // dynamic mesh nodes sampled from the icons
                        clipRect(0f, 0f, bw, bh) {
                            val t = phase.floatValue
                            val cols = meshColors
                            for (i in 0 until 4) {
                                val c = cols[i % cols.size]
                                val ang = t + i * 1.57f
                                val cx = bw * (0.5f + 0.42f * cos(ang * 0.8f + i))
                                val cy = bh * (0.5f + 0.38f * sin(ang + i * 1.9f))
                                drawRect(
                                    Brush.radialGradient(
                                        listOf(c.copy(alpha = 0.34f * a), c.copy(alpha = 0f)),
                                        center = Offset(cx, cy),
                                        radius = max(bh, bw * 0.45f),
                                    )
                                )
                            }
                        }
                        // crisp 1dp #33FFFFFF border, 2dp corners
                        drawRoundRect(
                            Color.White.copy(alpha = 0.2f * a),
                            Offset(bpx / 2f, bpx / 2f),
                            Size(bw - bpx, bh - bpx),
                            corner,
                            style = Stroke(bpx),
                        )
                    }
                    if (hasHandle) {
                        // Same pill the widget draws, so the pull handle stays put while the box opens behind it.
                        drawRoundRect(
                            Color.White.copy(alpha = 0.55f * a),
                            Offset(geo.group.right - handleW / 2f - 2.dp.toPx(), geo.group.centerY() - 14.dp.toPx()),
                            Size(4.dp.toPx(), 28.dp.toPx()),
                            CornerRadius(2.dp.toPx()),
                        )
                    }
                }
            }
            // Tap anywhere that is not an icon: collapse.
            .pointerInput(Unit) { detectTapGestures(onTap = { collapse() }) }
            // Swipe back toward the tile: collapse with the same spring.
            .pointerInput(geo) {
                val tracker = VelocityTracker()
                val sign = if (geo.right) -1f else 1f // dx * sign > 0 means "closing"
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        if (!closing) {
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val next = progress.value - (dx * sign) / (geo.cols * cell) * wSplit
                            scope.launch { progress.snapTo(next.coerceIn(0f, 1f)) }
                        }
                    },
                    onDragEnd = {
                        if (!closing) {
                            val v = tracker.calculateVelocity().x * sign
                            if (v > CLOSE_FLING || progress.value < 0.6f) collapse()
                            else scope.launch { progress.animateTo(1f, OpenSpec) }
                        }
                    },
                    onDragCancel = { if (!closing) scope.launch { progress.animateTo(1f, OpenSpec) } },
                )
            },
    ) {
        // ── Tile: identical to the widget underneath ──────────────
        Box(
            Modifier
                .offset { IntOffset(geo.group.left.roundToInt(), geo.group.top.roundToInt()) }
                .size(with(d) { tileW.toDp() }, with(d) { groupH.toDp() })
                .pointerInput(slot) {
                    detectTapGestures(onTap = { if (slot.isApp) onLaunch(slot.primary!!) else collapse() })
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                tileBmp?.let { Image(bitmap = it, contentDescription = null, modifier = Modifier.size(Dims.ICON.dp)) }
                if (slot.showLabel) {
                    Spacer(Modifier.height(2.dp))
                    TileLabel(slot.name, Modifier.width(Dims.TILE.dp))
                }
            }
        }

        // ── Sub-apps ──────────────────────────────────────────────
        slot.apps.forEachIndexed { i, component ->
            val col = i % geo.cols
            val row = i / geo.cols
            val cellH = if (row == 0) groupH else rowH
            val x = if (geo.right) geo.group.right + col * cell else geo.group.left - (col + 1) * cell
            val y = when {
                row == 0 -> geo.group.top
                !geo.up -> geo.group.bottom + (row - 1) * rowH
                else -> geo.group.top - row * rowH
            }
            Box(
                Modifier
                    .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                    .size(with(d) { cell.toDp() }, with(d) { cellH.toDp() })
                    .graphicsLayer {
                        val pv = progress.value
                        val wF = (pv / wSplit).coerceIn(0f, 1f)
                        val hF = if (geo.rows == 1) 0f else ((pv - wSplit) / (1f - wSplit)).coerceIn(0f, 1f)
                        val wR = ((wF * geo.cols * cell - col * cell) / (cell * 1.1f)).coerceIn(0f, 1f)
                        val hR = if (row == 0) 1f
                        else (((hF * (geo.rows - 1) * rowH) - (row - 1) * rowH) / (rowH * 1.1f)).coerceIn(0f, 1f)
                        val a = min(wR, hR)
                        alpha = a
                        translationX = (1f - a) * (if (geo.right) -14f * dp else 14f * dp)
                        translationY = if (row == 0) 0f else (1f - a) * (if (geo.up) 10f * dp else -10f * dp)
                        val s = 0.85f + 0.15f * a
                        scaleX = s
                        scaleY = s
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { if (progress.value > 0.5f && !closing) onLaunch(component) },
                contentAlignment = Alignment.Center,
            ) {
                AppIcon(component, Dims.SUB_ICON.dp)
            }
        }
    }
}

@Composable
private fun TileLabel(text: String, modifier: Modifier) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = Color(0xFFF3F3F4),
            fontSize = 10.sp,
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            shadow = Shadow(Color(0x99000000), Offset(0f, 1f), 4f),
        ),
    )
}
