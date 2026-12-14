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
import com.ali.slidedeck.data.gridLen
import com.ali.slidedeck.data.handleDown
import com.ali.slidedeck.data.opacity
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

/** Where everything sits, in screen pixels. The tile is cell 0 of a packed grid, so the box has no dead area. */
private class Geo(
    val group: RectF,    // tile (+ handle in App mode)
    val vertical: Boolean,
    val len: Int,        // cells along the opening direction, tile included (columns when horizontal, rows when vertical)
    val lines: Int,      // rows (horizontal) / columns (vertical)
    val right: Boolean,  // x direction: horizontal = the drawer grows right (false = left); vertical = extra columns go right
    val up: Boolean,     // y direction: horizontal = extra rows stack upward; vertical = the drawer grows upward
    val base: RectF,     // the box when closed: the tile, widened a touch if the first cells under/over it are wider
    val full: RectF,     // the box when fully open
) {
    val span: Int get() = max(len - 1, 1) // app cells along the opening direction
}

private fun computeGeo(
    f: Folder, src: Rect?, fromHandle: Boolean, hasHandle: Boolean, dp: Float, w: Float, h: Float,
): Geo {
    val n = f.apps.size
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
                val left = max(margin, (w - groupW - min(Dims.COLS, max(n, 1)) * cell) / 2f)
                RectF(left, h * 0.36f, left + groupW, h * 0.36f + Dims.TILE_H * dp)
            }
        }
        // Touched the handle: rebuild the whole tile from the handle's bounds (right edge, full height).
        fromHandle -> RectF(src.right - groupW, src.top.toFloat(), src.right.toFloat(), src.bottom.toFloat())
        else -> RectF(src)
    }
    val x0 = group.centerX() - cell / 2f // the cell directly under / over the tile icon
    val groupH = group.height()

    if (!f.vertical) {
        // cells that fit along the opening direction (tile included), whichever side has more room
        val capR = ((w - margin - group.right) / cell).toInt() + 1
        val capL = ((group.left - margin) / cell).toInt() + 1
        val len = gridLen(n, max(capR, capL))
        val lines = ((n + 1 + len - 1) / len).coerceAtLeast(1)
        val right = group.right + (len - 1) * cell <= w - margin || group.left - (len - 1) * cell < margin
        val boxH = groupH + (lines - 1) * rowH
        val up = group.top + boxH > h - 24f * dp && group.bottom - boxH >= 0f
        val base = RectF(group)
        if (lines > 1) { base.left = min(base.left, x0); base.right = max(base.right, x0 + cell) }
        val full = RectF(base)
        if (len > 1) {
            if (right) full.right = max(base.right, group.right + (len - 1) * cell)
            else full.left = min(base.left, group.left - (len - 1) * cell)
        }
        if (up) full.top = group.top - (lines - 1) * rowH else full.bottom = group.bottom + (lines - 1) * rowH
        return Geo(group, false, len, lines, right, up, base, full)
    }

    // Vertical: the tile heads the first column; more columns open sideways.
    val capD = ((h - margin - group.bottom) / rowH).toInt() + 1
    val capU = ((group.top - margin) / rowH).toInt() + 1
    val len = gridLen(n, max(capD, capU))
    val lines = ((n + 1 + len - 1) / len).coerceAtLeast(1)
    val fitsDown = group.bottom + (len - 1) * rowH <= h - margin
    val fitsUp = group.top - (len - 1) * rowH >= margin
    val up = !fitsDown && fitsUp
    val right = group.right + (lines - 1) * cell <= w - margin || group.left - (lines - 1) * cell < margin
    val base = RectF(group)
    if (len > 1) { base.left = min(base.left, x0); base.right = max(base.right, x0 + cell) }
    val full = RectF(base)
    if (lines > 1) {
        if (right) full.right = max(base.right, group.right + (lines - 1) * cell)
        else full.left = min(base.left, group.left - (lines - 1) * cell)
    }
    if (len > 1) {
        if (up) full.top = group.top - (len - 1) * rowH else full.bottom = group.bottom + (len - 1) * rowH
    }
    return Geo(group, true, len, lines, right, up, base, full)
}

/**
 * The drawer. One spring-driven progress value (Spring.StiffnessMediumLow) drives everything in the draw /
 * graphicsLayer phase, so it never recomposes while animating.
 *  - horizontal: the tile heads a packed grid growing sideways (up to 6 apps in one row, more rows when needed)
 *  - vertical: the tile heads a packed column growing down (or up), more columns open sideways
 *  - the box always hugs the cells: no empty area beside or under the main icon
 *  - background: animated mesh from the icons, or a solid colour, at the chosen opacity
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
    val groupH = geo.group.height()
    val x0 = geo.group.centerX() - cell / 2f
    val wSplit = if (geo.lines == 1) 1f else 0.45f
    val accent = Color(slot.accent)
    val solid = bgArgb(slot)                      // null = animated mesh
    val baseAlpha = slot.opacity()
    val meshAlpha = 0.34f * min(1f, baseAlpha / 0.8f) // the colour wash fades with the glass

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
                    val fx = if (!geo.vertical) mF else cF // horizontal growth
                    val fy = if (!geo.vertical) cF else mF // vertical growth
                    val left = geo.base.left + (geo.full.left - geo.base.left) * fx
                    val right = geo.base.right + (geo.full.right - geo.base.right) * fx
                    val top = geo.base.top + (geo.full.top - geo.base.top) * fy
                    val bottom = geo.base.bottom + (geo.full.bottom - geo.base.bottom) * fy
                    val bw = right - left
                    val bh = bottom - top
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
                                            listOf(c.copy(alpha = meshAlpha * a), c.copy(alpha = 0f)),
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
                        if (!slot.handleDown()) {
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
                                val next = progress.value - (dx * sign) / (geo.span * cell) * wSplit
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
                                val next = progress.value - (dy * sign) / (geo.span * rowH) * wSplit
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
            val k = i + 1               // the tile is cell 0
            val m = k % geo.len         // position along the opening direction
            val q = k / geo.len         // row (horizontal) / column (vertical)
            val x: Float
            val y: Float
            val ch: Float
            if (!geo.vertical) {
                val ax = if (geo.right) geo.group.right + (m - 1) * cell else geo.group.left - m * cell
                x = if (m == 0) x0 else ax
                y = when {
                    q == 0 -> geo.group.top
                    !geo.up -> geo.group.bottom + (q - 1) * rowH
                    else -> geo.group.top - q * rowH
                }
                ch = if (q == 0) groupH else rowH
            } else {
                val ay = if (!geo.up) geo.group.bottom + (m - 1) * rowH else geo.group.top - m * rowH
                x = when {
                    q == 0 -> x0
                    geo.right -> geo.group.right + (q - 1) * cell
                    else -> geo.group.left - q * cell
                }
                y = if (m == 0) geo.group.top else ay
                ch = if (m == 0) groupH else rowH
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
                            val wR = if (m == 0) 1f
                            else ((mF * geo.span * cell - (m - 1) * cell) / (cell * 1.1f)).coerceIn(0f, 1f)
                            val hR = if (q == 0) 1f
                            else (((cF * (geo.lines - 1) * rowH) - (q - 1) * rowH) / (rowH * 1.1f)).coerceIn(0f, 1f)
                            a = min(wR, hR)
                            translationX = if (m == 0) 0f else (1f - a) * (if (geo.right) -14f * dp else 14f * dp)
                            translationY = if (q == 0) 0f else (1f - a) * (if (geo.up) 10f * dp else -10f * dp)
                        } else {
                            val rR = if (m == 0) 1f
                            else ((mF * geo.span * rowH - (m - 1) * rowH) / (rowH * 1.1f)).coerceIn(0f, 1f)
                            val cR = if (q == 0) 1f
                            else (((cF * (geo.lines - 1) * cell) - (q - 1) * cell) / (cell * 1.1f)).coerceIn(0f, 1f)
                            a = min(rR, cR)
                            translationY = if (m == 0) 0f else (1f - a) * (if (geo.up) 14f * dp else -14f * dp)
                            translationX = if (q == 0) 0f else (1f - a) * (if (geo.right) -10f * dp else 10f * dp)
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
