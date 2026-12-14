package com.ali.slidedeck.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ali.slidedeck.data.ACCENTS
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.AppEntry
import com.ali.slidedeck.data.BGS
import com.ali.slidedeck.data.BG_ACCENT
import com.ali.slidedeck.data.Dims
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.data.Genre
import com.ali.slidedeck.data.IconArt
import com.ali.slidedeck.data.OP_MAX
import com.ali.slidedeck.data.OP_MIN
import com.ali.slidedeck.data.SUB_MAX
import com.ali.slidedeck.data.SUB_MIN
import com.ali.slidedeck.data.SlotMode
import com.ali.slidedeck.data.bgArgb
import com.ali.slidedeck.data.gridLen
import com.ali.slidedeck.data.maxSubApps
import com.ali.slidedeck.data.opacity
import com.ali.slidedeck.data.swipeDown
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun SlotEditor(
    initial: Folder,
    isNew: Boolean,
    apps: List<AppEntry>,
    onSave: (Folder) -> Unit,
    onDelete: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initial.name) }
    var mode by remember { mutableStateOf(initial.mode) }
    var primary by remember { mutableStateOf(initial.primary) }
    var accent by remember { mutableStateOf(initial.accent) }
    var subs by remember { mutableStateOf(initial.apps) }
    var showLabel by remember { mutableStateOf(initial.showLabel) }
    var vertical by remember { mutableStateOf(initial.vertical) }
    var swipe by remember { mutableStateOf(initial.swipe) }
    var subSize by remember { mutableIntStateOf(initial.subSize) }
    var bg by remember { mutableIntStateOf(initial.bg) }
    var opacity by remember { mutableIntStateOf(if (initial.bgSolid) 100 else initial.bgOpacity.coerceIn(OP_MIN, OP_MAX)) }
    var swipeDir by remember { mutableIntStateOf(initial.swipeDir) }
    var iconFile by remember { mutableStateOf(initial.iconFile) }
    var tint by remember { mutableIntStateOf(initial.tint) }
    var genre by remember { mutableStateOf<Genre?>(null) }
    var picker by remember { mutableIntStateOf(0) } // 0 none, 1 main app, 2 apps
    var confirmDelete by remember { mutableStateOf(false) }
    val maxSubs = maxSubApps(mode)

    val genreCounts = remember(apps) { apps.groupingBy { it.genre }.eachCount() }
    val genres = remember(genreCounts) { Genre.values().filter { it != Genre.OTHER && (genreCounts[it] ?: 0) > 0 } }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = IconArt.saveCustom(ctx, uri, initial.id)
                if (saved != null) {
                    // A newly picked file replaces an unsaved one picked earlier in this session.
                    if (iconFile != null && iconFile != initial.iconFile) IconArt.deleteCustom(ctx, iconFile)
                    iconFile = saved
                    if (tint == 0) tint = 1
                }
            }
        }
    }

    BackHandler(enabled = picker != 0) { picker = 0 }

    if (picker != 0) {
        AppPicker(
            title = if (picker == 1) "Main app" else "Choose apps",
            apps = apps,
            initial = if (picker == 1) listOfNotNull(primary) else subs,
            max = if (picker == 1) 1 else maxSubs,
            exclude = if (picker == 1) emptySet() else setOfNotNull(primary),
            onDone = { sel ->
                if (picker == 1) {
                    primary = sel.firstOrNull()
                    subs = subs.filter { it != primary }
                } else subs = sel
                picker = 0
            },
            onBack = { picker = 0 },
        )
        return
    }

    val valid = name.isNotBlank() && subs.isNotEmpty() && (mode == SlotMode.FOLDER || primary != null)
    val draft = Folder(
        id = initial.id,
        name = name.trim(),
        mode = mode,
        primary = primary.takeIf { mode == SlotMode.APP },
        accent = accent,
        apps = subs.take(maxSubs),
        showLabel = showLabel,
        vertical = vertical,
        swipe = swipe,
        subSize = subSize,
        bg = bg,
        bgSolid = false,
        bgOpacity = opacity,
        swipeDir = swipeDir,
        iconFile = iconFile,
        tint = tint,
    )

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Header(
                title = if (isNew) "New slot" else "Edit slot",
                subtitle = "Up to 20 apps, six per row",
                onBack = {
                    if (iconFile != initial.iconFile) IconArt.deleteCustom(ctx, iconFile)
                    onBack()
                },
                trailing = {
                    if (onDelete != null) {
                        RoundButton(
                            Glyph.Trash,
                            onClick = {
                                if (confirmDelete) {
                                    IconArt.deleteCustom(ctx, initial.iconFile)
                                    if (iconFile != initial.iconFile) IconArt.deleteCustom(ctx, iconFile)
                                    onDelete()
                                } else confirmDelete = true
                            },
                            tint = if (confirmDelete) C.Danger else C.Text,
                        )
                    }
                },
            )
            if (confirmDelete) Txt("Tap the bin again to delete this slot", color = C.Danger, size = 13.sp)

            LivePreview(draft)

            // ── Quick start: your own apps, scanned and sorted by genre ──────────────
            if (genres.isNotEmpty() && (isNew || subs.isEmpty())) {
                SectionLabel("Quick start from your apps")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(genres) { g ->
                        Pill("${g.label}  ${genreCounts[g] ?: 0}", selected = genre == g) {
                            genre = g
                            name = g.short
                            accent = g.accent
                            // Always replaces the apps, so every genre shows its own apps.
                            subs = apps.filter { it.genre == g && it.component != primary }
                                .map { it.component }
                                .take(maxSubs)
                        }
                    }
                }
            }

            SectionLabel("Name")
            PillField(name, { name = it.uppercase().take(10) }, "e.g. MOVIES")

            SectionLabel("Type")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ModeCard(
                    "Folder", "A folder icon that opens into apps",
                    selected = mode == SlotMode.FOLDER, modifier = Modifier.weight(1f),
                    art = {
                        val px = with(LocalDensity.current) { 40.dp.roundToPx() }
                        val bmp = remember(accent) { IconArt.folder(accent.toInt(), 3, px).asImageBitmap() }
                        Image(bmp, null, Modifier.size(40.dp))
                    },
                ) { mode = SlotMode.FOLDER }
                ModeCard(
                    "App + apps", "Tap launches it, the handle opens more",
                    selected = mode == SlotMode.APP, modifier = Modifier.weight(1f),
                    art = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Color(accent).copy(alpha = 0.85f)))
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.size(4.dp, 22.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.6f)))
                        }
                    },
                ) {
                    mode = SlotMode.APP
                    subs = subs.filter { it != primary }.take(maxSubApps(SlotMode.APP))
                }
            }

            if (mode == SlotMode.APP) {
                SectionLabel("Main app")
                CardBox {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val p = primary
                        if (p != null) {
                            AppIcon(p, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Txt(AppCatalog.label(LocalContext.current, p), size = 17.sp, modifier = Modifier.weight(1f), maxLines = 1)
                        } else {
                            Txt("Not chosen yet", color = C.Sub, modifier = Modifier.weight(1f))
                        }
                        Pill(if (p == null) "Choose" else "Change") { picker = 1 }
                    }
                }
            }

            SectionLabel("Apps  ·  ${subs.size}/$maxSubs")
            CardBox {
                if (subs.isEmpty()) {
                    Txt("No apps yet", color = C.Sub)
                } else {
                    subs.chunked(Dims.COLS).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                            row.forEach { AppIcon(it, 40.dp) }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row { Pill(if (subs.isEmpty()) "Choose apps" else "Edit apps") { picker = 2 } }
            }

            // ── Main icon ─────────────────────────────────────────────────────────────
            SectionLabel("Icon")
            CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val px = with(LocalDensity.current) { 56.dp.roundToPx() }
                    val bmp = remember(iconFile, tint, accent, mode, primary, subs.size) {
                        IconArt.tile(ctx, draft, px)?.asImageBitmap()
                    }
                    if (bmp != null) Image(bmp, null, Modifier.size(56.dp)) else Spacer(Modifier.size(56.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(
                            when {
                                iconFile != null -> "Your image"
                                mode == SlotMode.APP -> "App icon"
                                else -> "Folder icon"
                            },
                            size = 17.sp, weight = FontWeight.Medium,
                        )
                        Txt("Use any picture from your gallery", size = 12.sp, color = C.Sub)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(if (iconFile == null) "Choose image" else "Change") { imagePicker.launch("image/*") }
                    if (iconFile != null) Pill("Remove") { iconFile = null }
                }
                if (iconFile != null || (mode == SlotMode.APP && primary != null)) {
                    Spacer(Modifier.height(16.dp))
                    Txt("Colour filter", size = 13.sp, color = C.Sub)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("None", "Subtle", "Bold").forEachIndexed { i, label ->
                            Pill(label, selected = tint == i) { tint = i }
                        }
                    }
                }
            }

            SectionLabel("Colour")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
                items(ACCENTS) { c ->
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(c), CircleShape)
                            .border(if (c == accent) 3.dp else 0.dp, if (c == accent) Color.White else Color.Transparent, CircleShape)
                            .tap { accent = c }
                    )
                }
            }

            // ── Layout ────────────────────────────────────────────────────────────────
            SectionLabel("Layout")
            CardBox {
                Txt("Opens", size = 13.sp, color = C.Sub)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Horizontal", selected = !vertical) { vertical = false }
                    Pill("Vertical", selected = vertical) { vertical = true }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(Modifier.height(18.dp))
                    Txt("Open by", size = 13.sp, color = C.Sub)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Swipe or tap", selected = swipe) { swipe = true }
                        Pill("Tap only", selected = !swipe) { swipe = false }
                    }
                    Spacer(Modifier.height(6.dp))
                    Txt(
                        if (swipe) "Swipe the tile ${if (draft.swipeDown()) "down" else "right"}, or just tap it. Home-page swipes won't start on the tile."
                        else "Tap only. Home-page swipes pass straight through the tile.",
                        size = 12.sp, color = C.Sub,
                    )
                    if (swipe) {
                        Spacer(Modifier.height(18.dp))
                        Txt("Swipe direction", size = 13.sp, color = C.Sub)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Auto", selected = swipeDir == -1) { swipeDir = -1 }
                            Pill("Right", selected = swipeDir == 0) { swipeDir = 0 }
                            Pill("Down", selected = swipeDir == 1) { swipeDir = 1 }
                        }
                        Spacer(Modifier.height(6.dp))
                        Txt(
                            "Auto follows the layout. If swiping sideways does nothing in your launcher (Smart Launcher pages sideways), try Down.",
                            size = 12.sp, color = C.Sub,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt("App size", size = 13.sp, color = C.Sub, modifier = Modifier.weight(1f))
                    Txt("${subSize}dp", size = 13.sp, color = C.Text)
                }
                StepSlider(subSize, SUB_MIN, SUB_MAX, 2) { subSize = it }
            }

            // ── Background ────────────────────────────────────────────────────────────
            SectionLabel("Background")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
                items(BGS.indices.toList()) { i ->
                    BgSwatch(i, accent, selected = bg == i) { bg = i }
                }
            }
            CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("Opacity", size = 16.sp)
                        Txt("Lower it to see more of your wallpaper through the box", size = 12.sp, color = C.Sub)
                    }
                    Txt("$opacity%", size = 13.sp, color = C.Text)
                }
                StepSlider(opacity, OP_MIN, OP_MAX, 5) { opacity = it }
            }

            CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt("Show name under the icon", size = 16.sp, modifier = Modifier.weight(1f))
                    Toggle(showLabel) { showLabel = it }
                }
            }

            if (!valid) {
                Txt(
                    if (mode == SlotMode.APP && primary == null) "Choose the main app and at least one more app."
                    else "Give it a name and choose at least one app.",
                    color = C.Sub, size = 13.sp,
                )
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, C.Bg)))
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 16.dp),
        ) {
            FilledButton("Save", Modifier.fillMaxWidth(), enabled = valid) {
                if (initial.iconFile != null && initial.iconFile != iconFile) IconArt.deleteCustom(ctx, initial.iconFile)
                onSave(draft)
            }
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    desc: String,
    selected: Boolean,
    modifier: Modifier,
    art: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) C.PillOn else C.Card, shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Color(0xFFBDBDC2) else C.Stroke, shape)
            .tap(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.height(44.dp), contentAlignment = Alignment.CenterStart) { art() }
        Txt(title, size = 17.sp, weight = FontWeight.SemiBold)
        Txt(desc, size = 12.sp, color = C.Sub)
    }
}

/** One background choice: the mesh, or a solid colour. */
@Composable
private fun BgSwatch(index: Int, accent: Long, selected: Boolean, onClick: () -> Unit) {
    val fill: Brush = if (index == 0) {
        Brush.linearGradient(listOf(Color(0xFFE8837A), Color(0xFFA48FD9), Color(0xFF6BC5D9)))
    } else {
        val c = bgArgb(Folder(bg = index, accent = accent)) ?: BGS[index].color
        Brush.linearGradient(listOf(Color(c), Color(c)))
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(58.dp).tap(onClick = onClick)) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(fill, CircleShape)
                .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color(0x33FFFFFF), CircleShape)
        )
        Spacer(Modifier.height(6.dp))
        Txt(
            if (index == BG_ACCENT) "Colour" else BGS[index].name,
            size = 11.sp, color = if (selected) C.Text else C.Sub, maxLines = 1, align = TextAlign.Center,
        )
    }
}

/** A draggable value slider: min..max in whole steps. */
@Composable
private fun StepSlider(value: Int, min: Int, max: Int, step: Int, onChange: (Int) -> Unit) {
    val current by rememberUpdatedState(onChange)
    val frac = (value - min).toFloat() / (max - min)
    fun at(x: Float, w: Float, pad: Float): Int {
        val f = ((x - pad) / (w - 2 * pad)).coerceIn(0f, 1f)
        return (min + (f * (max - min) / step).roundToInt() * step).coerceIn(min, max)
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .pointerInput(Unit) {
                detectTapGestures { o -> current(at(o.x, size.width.toFloat(), 16.dp.toPx())) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    current(at(change.position.x, size.width.toFloat(), 16.dp.toPx()))
                }
            }
    ) {
        val pad = 16.dp.toPx()
        val cy = size.height / 2f
        val x = pad + (size.width - 2 * pad) * frac
        drawLine(C.PillOn, Offset(pad, cy), Offset(size.width - pad, cy), 5.dp.toPx(), StrokeCap.Round)
        drawLine(C.Light, Offset(pad, cy), Offset(x, cy), 5.dp.toPx(), StrokeCap.Round)
        drawCircle(Color.White, 11.dp.toPx(), Offset(x, cy))
    }
}

/** Shows the tile and the six-per-row (or per-column) layout on its background, updating as you edit. */
@Composable
private fun LivePreview(f: Folder) {
    val ctx = LocalContext.current
    val d = LocalDensity.current
    val px = with(d) { Dims.ICON.dp.roundToPx() }
    val accent = Color(f.accent)
    val tile = remember(f.iconFile, f.tint, f.accent, f.mode, f.primary, f.apps.size) {
        IconArt.tile(ctx, f, px)?.asImageBitmap()
    }
    val colors by produceState(listOf(accent), f.primary, f.apps, f.accent) {
        val comps = listOfNotNull(f.primary) + f.apps
        val cols = comps.mapNotNull { AppCatalog.dominantColor(ctx, it) }.map { Color(it) }
        value = cols.ifEmpty { listOf(accent) }
    }
    val solid = bgArgb(f)
    val op = f.opacity()
    val shape = RoundedCornerShape(28.dp)
    val icon = (f.subSize * 0.8f).dp

    @Composable
    fun TileCol() {
        Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (tile != null) Image(tile, null, Modifier.size(Dims.ICON.dp)) else Spacer(Modifier.size(Dims.ICON.dp))
            if (f.showLabel) {
                Spacer(Modifier.height(2.dp))
                Txt(f.name.ifBlank { "NAME" }, size = 10.sp, weight = FontWeight.Medium, maxLines = 1, align = TextAlign.Center)
            }
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            // a stand-in wallpaper, so the opacity setting is visible
            .background(Brush.linearGradient(listOf(Color(0xFF1FA2A6), Color(0xFF7B4FD1), Color(0xFFE0734A))), shape)
            .background(Color(solid ?: 0xFF0F1012).copy(alpha = op), shape)
            .border(1.dp, C.Stroke, shape)
            .drawBehind {
                if (solid == null) {
                    val cs = colors
                    for (i in 0 until 4) {
                        val c = cs[i % cs.size]
                        drawRect(
                            Brush.radialGradient(
                                listOf(c.copy(alpha = 0.30f * min(1f, op / 0.8f)), c.copy(alpha = 0f)),
                                center = Offset(size.width * (0.12f + 0.26f * i), size.height * (if (i % 2 == 0) 0.25f else 0.85f)),
                                radius = size.height * 1.15f,
                            )
                        )
                    }
                } else {
                    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Transparent), endY = size.height))
                }
            }
            .padding(16.dp),
    ) {
        if (f.apps.isEmpty()) {
            Row(verticalAlignment = Alignment.Top) {
                TileCol()
                Txt("Pick apps to preview", color = C.Sub, modifier = Modifier.padding(start = 8.dp, top = 14.dp))
            }
        } else {
            // Same packed grid the drawer uses: the tile is cell 0, the box has no empty corner.
            val len = gridLen(f.apps.size, 7)
            val cells = listOf<String?>(null) + f.apps // null = the tile
            val groups = cells.chunked(len)
            if (!f.vertical) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    groups.forEachIndexed { q, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            row.forEachIndexed { m, c ->
                                when {
                                    c == null -> TileCol()
                                    m == 0 -> Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) { AppIcon(c, icon) }
                                    else -> AppIcon(c, icon)
                                }
                            }
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    groups.forEachIndexed { q, col ->
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = if (q == 0) Modifier.width(56.dp) else Modifier,
                        ) {
                            col.forEach { c -> if (c == null) TileCol() else AppIcon(c, icon) }
                        }
                    }
                }
            }
        }
    }
}

/** Grid picker: tap to select, numbers show the order they will appear in. Genre chips filter your scanned apps. */
@Composable
fun AppPicker(
    title: String,
    apps: List<AppEntry>,
    initial: List<String>,
    max: Int,
    exclude: Set<String>,
    onDone: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(initial) }
    var genre by remember { mutableStateOf<Genre?>(null) }
    val pool = remember(apps, exclude) { apps.filter { it.component !in exclude } }
    val counts = remember(pool) { pool.groupingBy { it.genre }.eachCount() }
    val genres = remember(counts) { Genre.values().filter { (counts[it] ?: 0) > 0 } }
    val shown = remember(pool, query, genre) {
        pool.filter { a ->
            (genre == null || a.genre == genre) && (query.isBlank() || a.label.contains(query, ignoreCase = true))
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Header(
            title = title,
            subtitle = if (max > 1) "Tap in the order you want them" else "Tap an app",
            onBack = onBack,
            trailing = { if (max > 1) Pill("${selected.size}/$max", selected = selected.size >= max) {} },
        )

        if (max > 1 && selected.isNotEmpty()) {
            LazyRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(selected, key = { _, c -> c }) { idx, comp ->
                    Box(
                        Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(C.Pill, RoundedCornerShape(16.dp))
                            .tap { selected = selected - comp },
                        contentAlignment = Alignment.Center,
                    ) {
                        AppIcon(comp, 40.dp)
                        Txt("${idx + 1}", size = 10.sp, color = C.Sub, modifier = Modifier.align(Alignment.TopStart).padding(start = 5.dp, top = 2.dp))
                    }
                }
            }
        }

        PillField(query, { query = it }, "Search apps")
        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Pill("All  ${pool.size}", selected = genre == null) { genre = null } }
            items(genres) { g -> Pill("${g.label}  ${counts[g] ?: 0}", selected = genre == g) { genre = g } }
        }

        if (max > 1 && (genre != null || selected.isNotEmpty())) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (genre != null) {
                    val fresh = shown.map { it.component }.filter { it !in selected }
                    if (fresh.isNotEmpty() && selected.size < max) {
                        Pill("Add all ${minOf(fresh.size, max - selected.size)}") {
                            selected = (selected + fresh).take(max)
                        }
                    }
                }
                if (selected.isNotEmpty()) Pill("Clear") { selected = emptyList() }
            }
        }
        Spacer(Modifier.height(10.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            gridItems(shown, key = { it.component }) { app ->
                val idx = selected.indexOf(app.component)
                val on = idx >= 0
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (on) C.PillOn else Color.Transparent, RoundedCornerShape(18.dp))
                        .tap {
                            if (max == 1) onDone(listOf(app.component))
                            else selected = when {
                                on -> selected - app.component
                                selected.size < max -> selected + app.component
                                else -> selected
                            }
                        }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                        AppIcon(app.component, 48.dp)
                        if (on && max > 1) {
                            Box(
                                Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(C.Light, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Txt("${idx + 1}", size = 12.sp, weight = FontWeight.SemiBold, color = Color(0xFF111113)) }
                        }
                    }
                    Txt(
                        app.label, size = 11.sp, color = if (on) C.Text else C.Sub, maxLines = 1,
                        align = TextAlign.Center, modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }

        if (max > 1) {
            FilledButton(
                "Done  ·  ${selected.size}", Modifier.fillMaxWidth().padding(vertical = 14.dp),
                enabled = selected.isNotEmpty(),
            ) { onDone(selected) }
        }
    }
}
