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
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.ui.graphics.StrokeCap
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
import com.ali.slidedeck.data.bgArgb
import com.ali.slidedeck.data.cellDp
import com.ali.slidedeck.data.rowDp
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
    val group: RectF,    // tile (+ handle in App mode)
    val vertical: Boolean,
    val perLine: Int,    // apps along the opening direction: per row (horizontal) / per column (vertical)
    val lines: Int,      // rows (horizontal) / columns (vertical)
    val right: Boolean,  // x direction: horizontal = the drawer grows right (false = left); vertical = extra columns go right
    val up: Boolean,     // y direction: horizontal = extra rows stack upward; vertical = the drawer grows upward
)

private fun computeGeo(
    f: Folder, src: Rect?, fromHandle: Boolean, hasHandle: Boolean, dp: Float, w: Float, h: Float,
): Geo {
    val n = f.apps.size
    val count = max(n, 1)
    val tileW = Dims.TILE * dp
    val handleW = Dims.HANDLE * dp
    val cell = cellDp(f.subSize) * dp
    val rowH = rowDp(f.subSize) * dp
    val groupW = tileW + if (hasHandle) handleW else 0f
    val margin = 8f * dp

    val group = when {
        // Launcher did not report where the widget is: open centred instead of guessing wrong.
        src == null -> {
            if (f.vertical) {
                val left = (w - groupW) / 2f
                RectF(left, h * 0.30f, left + groupW, h * 0.30f + Dims.TILE_H * dp)
            } else {
                val left = max(margin, (w - groupW - min(Dims.COLS, count) * cell) / 2f)
                RectF(left, h * 0.36f, left + groupW, h * 0.36f + Dims.TILE_H * dp)
            }
        }
        // Touched the handle: rebuild the whole tile from the handle's bounds (right edge, full height).
        fromHandle -> RectF(src.right - groupW, src.top.toFloat(), src.right.toFloat(), src.bottom.toFloat())
        else -> RectF(src)
    }

    if (!f.vertical) {
        var cols = min(Dims.COLS, count)
        fun fitsRight(c: Int) = group.right + c * cell <= w - margin
        fun fitsLeft(c: Int) = group.left - c * cell >= margin
        while (cols > 1 && !fitsRight(cols) && !fitsLeft(cols)) cols--
        val right = fitsRight(cols) || !fitsLeft(cols)
        val rows = ((n + cols - 1) / cols).coerceAtLeast(1)
        val boxH = group.height() + (rows - 1) * rowH
        val up = group.top + boxH > h - 24f * dp && group.bottom - boxH >= 0f
        return Geo(group, false, cols, rows, right, up)
    }

    // Vertical: a column of up to six under (or above) the tile, more columns open sideways.
    var perCol = min(Dims.COLS, count)
    fun fitsDown(c: Int) = group.bottom + c * rowH <= h - margin
    fun fitsUp(c: Int) = group.top - c * rowH >= margin
    while (perCol > 1 && !fitsDown(perCol) && !fitsUp(perCol)) perCol--
    val up = !fitsDown(perCol) && fitsUp(perCol)
    val columns = ((n + perCol - 1) / perCol).coerceAtLeast(1)
    val cx = group.left + tileW / 2f
    fun fitsRightC(c: Int) = max(group.right, cx + cell / 2f + (c - 1) * cell) <= w - margin
    fun fitsLeftC(c: Int) = min(group.left, cx - cell / 2f - (c - 1) * cell) >= margin
    val right = fitsRightC(columns) || !fitsLeftC(columns)
    return Geo(group, true, perCol, columns, right, up)
}

/**
 * The drawer. One spring-driven progress value (Spring.StiffnessMediumLow) drives everything in the draw /
 * graphicsLayer phase, so it never recomposes while animating.
 *  - horizontal: up to 6 apps in a row growing sideways out of the tile, more rows open as one whole box
 *  - vertical: a column of up to 6 growing down (or up) from the tile, more columns open sideways
 *  - background: animated mesh from the icons, or a solid colour (glass or opaque)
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
        computeGeo(slot, src, fromHandle, hasHandle, dp, dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
    }
    val cell = cellDp(slot.subSize) * dp
    val rowH = rowDp(slot.subSize) * dp
    val tileW = Dims.TILE * dp
    val handleW = Dims.HANDLE * dp
    val groupW = geo.group.width()
    val groupH = geo.group.height()
    val wSplit = if (geo.lines == 1) 1f else 0.45f
    val accent = Color(slot.accent)
    val solid = bgArgb(slot)                      // null = animated mesh
    val baseAlpha = if (slot.bgSolid) 1f else 0.8f
    val cx = geo.group.left + tileW / 2f          // vertical mode: column 0 is centred under the tile icon
    // Vertical mode: width of the box once every column is open.
    val fullW = if (!geo.vertical) groupW else if (geo.right) {
        max(groupW, cx + cell / 2f + (geo.lines - 1) * cell - geo.group.left)
    } else {
        max(groupW, geo.group.right - (cx - cell / 2f - (geo.lines - 1) * cell))
    }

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
    val tileBmp = remember(slot) { IconArt.tile(ctx, slot, iconPx)?.asImageBitmap() }

    fun collapse() {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, OpenSpec)
            onFinish()
        }
    }

    LaunchedEffect(Unit) { progress.animateTo(1f, OpenSpec) }

    // Slowly drifting mesh nodes while open (only the mesh background animates; solid colours stay still).
    LaunchedEffect(closing) {
        if (!closing && solid == null) {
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
                    val mF = (pv / wSplit).coerceIn(0f, 1.04f)
                    val cF = if (geo.lines == 1) 0f else ((pv - wSplit) / (1f - wSplit)).coerceIn(0f, 1.04f)
                    val bw: Float
                    val bh: Float
                    if (!geo.vertical) {
                        bw = groupW + geo.perLine * cell * mF
                        bh = groupH + (geo.lines - 1) * rowH * cF
                    } else {
                        bh = groupH + geo.perLine * rowH * mF
                        bw = groupW + (fullW - groupW) * cF
                    }
                    val left = if (geo.right) geo.group.left else geo.group.right - bw
                    val top = if (geo.up) geo.group.bottom - bh else geo.group.top
                    val a = (pv * 2.2f).coerceAtMost(1f)
                    val corner = CornerRadius(2.dp.toPx())
                    val bpx = 1.dp.toPx()
                    translate(left, top) {
                        // base: #121417 frosted glass for the mesh, or the chosen solid colour
                        val base = if (solid == null) Color(0xFF121417) else Color(solid)
                        drawRoundRect(base.copy(alpha = baseAlpha * a), Offset.Zero, Size(bw, bh), corner)
                        clipRect(0f, 0f, bw, bh) {
                            if (solid == null) {
                                // dynamic mesh nodes sampled from the icons
                                val t = phase.floatValue
                                val cols = meshColors
                                for (i in 0 until 4) {
                                    val c = cols[i % cols.size]
                                    val ang = t + i * 1.57f
                                    val mx = bw * (0.5f + 0.42f * cos(ang * 0.8f + i))
                                    val my = bh * (0.5f + 0.38f * sin(ang + i * 1.9f))
                                    drawRect(
                                        Brush.radialGradient(
                                            listOf(c.copy(alpha = 0.34f * a), c.copy(alpha = 0f)),
                                            center = Offset(mx, my),
                                            radius = max(bh, bw * 0.45f),
                                        )
                                    )
                                }
                            } else {
                                // quiet top-light so a flat colour still has depth
                                drawRect(
                                    Brush.verticalGradient(
                                        listOf(Color.White.copy(alpha = 0.06f * a), Color.Transparent),
                                        startY = 0f, endY = bh,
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
                        // Same indicator the widget draws, so the handle stays put while the box opens behind it.
                        val hx = geo.group.right - handleW / 2f
                        val hy = geo.group.centerY()
                        val col = Color.White.copy(alpha = 0.55f * a)
                        if (!geo.vertical) {
                            drawRoundRect(
                                col,
                                Offset(hx - 2.dp.toPx(), hy - 14.dp.toPx()),
                                Size(4.dp.toPx(), 28.dp.toPx()),
                                CornerRadius(2.dp.toPx()),
                            )
                        } else {
                            val sw = 2.dp.toPx()
                            drawLine(col, Offset(hx - 5.dp.toPx(), hy - 2.5.dp.toPx()), Offset(hx, hy + 2.5.dp.toPx()), sw, StrokeCap.Round)
                            drawLine(col, Offset(hx + 5.dp.toPx(), hy - 2.5.dp.toPx()), Offset(hx, hy + 2.5.dp.toPx()), sw, StrokeCap.Round)
                        }
                    }
                }
            }
            // Tap anywhere that is not an icon: collapse.
            .pointerInput(Unit) { detectTapGestures(onTap = { collapse() }) }
            // Swipe back toward the tile: collapse with the same spring.
            .pointerInput(geo) {
                val tracker = VelocityTracker()
                if (!geo.vertical) {
                    val sign = if (geo.right) -1f else 1f // dx * sign > 0 means "closing"
                    detectHorizontalDragGestures(
                        onDragStart = { tracker.resetTracking() },
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            if (!closing) {
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val next = progress.value - (dx * sign) / (geo.perLine * cell) * wSplit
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
                } else {
                    val sign = if (geo.up) 1f else -1f // dy * sign > 0 means "closing"
                    detectVerticalDragGestures(
                        onDragStart = { tracker.resetTracking() },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            if (!closing) {
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val next = progress.value - (dy * sign) / (geo.perLine * rowH) * wSplit
                                scope.launch { progress.snapTo(next.coerceIn(0f, 1f)) }
                            }
                        },
                        onDragEnd = {
                            if (!closing) {
                                val v = tracker.calculateVelocity().y * sign
                                if (v > CLOSE_FLING || progress.value < 0.6f) collapse()
                                else scope.launch { progress.animateTo(1f, OpenSpec) }
                            }
                        },
                        onDragCancel = { if (!closing) scope.launch { progress.animateTo(1f, OpenSpec) } },
                    )
                }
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
            val line = i / geo.perLine // row (horizontal) / column (vertical)
            val pos = i % geo.perLine  // column (horizontal) / row (vertical)
            val x: Float
            val y: Float
            val ch: Float
            if (!geo.vertical) {
                ch = if (line == 0) groupH else rowH
                x = if (geo.right) geo.group.right + pos * cell else geo.group.left - (pos + 1) * cell
                y = when {
                    line == 0 -> geo.group.top
                    !geo.up -> geo.group.bottom + (line - 1) * rowH
                    else -> geo.group.top - line * rowH
                }
            } else {
                ch = rowH
                x = cx - cell / 2f + (if (geo.right) line * cell else -line * cell)
                y = if (!geo.up) geo.group.bottom + pos * rowH else geo.group.top - (pos + 1) * rowH
            }
            Box(
                Modifier
                    .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                    .size(with(d) { cell.toDp() }, with(d) { ch.toDp() })
                    .graphicsLayer {
                        val pv = progress.value
                        val mF = (pv / wSplit).coerceIn(0f, 1f)
                        val cF = if (geo.lines == 1) 0f else ((pv - wSplit) / (1f - wSplit)).coerceIn(0f, 1f)
                        val a: Float
                        if (!geo.vertical) {
                            val wR = ((mF * geo.perLine * cell - pos * cell) / (cell * 1.1f)).coerceIn(0f, 1f)
                            val hR = if (line == 0) 1f
                            else (((cF * (geo.lines - 1) * rowH) - (line - 1) * rowH) / (rowH * 1.1f)).coerceIn(0f, 1f)
                            a = min(wR, hR)
                            translationX = (1f - a) * (if (geo.right) -14f * dp else 14f * dp)
                            translationY = if (line == 0) 0f else (1f - a) * (if (geo.up) 10f * dp else -10f * dp)
                        } else {
                            val rR = ((mF * geo.perLine * rowH - pos * rowH) / (rowH * 1.1f)).coerceIn(0f, 1f)
                            val cR = if (line == 0) 1f
                            else (((cF * (geo.lines - 1) * cell) - (line - 1) * cell) / (cell * 1.1f)).coerceIn(0f, 1f)
                            a = min(rR, cR)
                            translationY = (1f - a) * (if (geo.up) 14f * dp else -14f * dp)
                            translationX = if (line == 0) 0f else (1f - a) * (if (geo.right) -10f * dp else 10f * dp)
                        }
                        alpha = a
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
                AppIcon(component, slot.subSize.dp)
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
