package com.ali.slidedeck.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ali.slidedeck.data.ACCENTS
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.AppEntry
import com.ali.slidedeck.data.Dims
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.data.IconArt
import com.ali.slidedeck.data.SlotMode
import com.ali.slidedeck.data.maxSubApps

/** Quick start: fills the name, colour and any installed apps that match. */
private class Preset(val label: String, val name: String, val accent: Long, val keys: List<String>)

private val PRESETS = listOf(
    Preset("Movies", "MOVIES", ACCENTS[2], listOf("stremio", "nuvio", "netflix", "primevideo", "hotstar", "jiocinema", "vlc", "mxtech", "plex")),
    Preset("Anime", "ANIME", ACCENTS[4], listOf("crunchyroll", "aniyomi", "animepahe", "anime", "hidive")),
    Preset("Manga", "MANGA", ACCENTS[1], listOf("mihon", "tachiyomi", "komikku", "mangadex", "manga", "webtoon")),
    Preset("Music", "MUSIC", ACCENTS[5], listOf("spotify", "musicolet", "bitchord", "auris", "youtube.music", "soundcloud", "namida")),
    Preset("Social", "SOCIAL", ACCENTS[3], listOf("instagram", "whatsapp", "telegram", "reddit", "discord", "twitter", "threads")),
    Preset("Tools", "TOOLS", ACCENTS[0], listOf("termux", "github", "calculator", "notepad")),
)

@Composable
fun SlotEditor(
    initial: Folder,
    isNew: Boolean,
    apps: List<AppEntry>,
    onSave: (Folder) -> Unit,
    onDelete: (() -> Unit)?,
    onBack: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var mode by remember { mutableStateOf(initial.mode) }
    var primary by remember { mutableStateOf(initial.primary) }
    var accent by remember { mutableStateOf(initial.accent) }
    var subs by remember { mutableStateOf(initial.apps) }
    var showLabel by remember { mutableStateOf(initial.showLabel) }
    var picker by remember { mutableIntStateOf(0) } // 0 none, 1 main app, 2 apps
    var confirmDelete by remember { mutableStateOf(false) }
    val maxSubs = maxSubApps(mode)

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
                onBack = onBack,
                trailing = {
                    if (onDelete != null) {
                        RoundButton(
                            Glyph.Trash,
                            onClick = { if (confirmDelete) onDelete() else confirmDelete = true },
                            tint = if (confirmDelete) C.Danger else C.Text,
                        )
                    }
                },
            )
            if (confirmDelete) Txt("Tap the bin again to delete this slot", color = C.Danger, size = 13.sp)

            LivePreview(mode, primary, Color(accent), subs, name, showLabel)

            if (isNew) {
                SectionLabel("Quick start")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PRESETS) { p ->
                        Pill(p.label, selected = name == p.name) {
                            name = p.name
                            accent = p.accent
                            val hits = apps.filter { a ->
                                p.keys.any { k ->
                                    a.packageName.contains(k, ignoreCase = true) || a.label.contains(k, ignoreCase = true)
                                }
                            }.map { it.component }.filter { it != primary }
                            if (hits.isNotEmpty()) subs = hits.take(maxSubs)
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

            SectionLabel("Colour")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) {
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
                onSave(
                    initial.copy(
                        name = name.trim(),
                        mode = mode,
                        primary = primary.takeIf { mode == SlotMode.APP },
                        accent = accent,
                        apps = subs.take(maxSubs),
                        showLabel = showLabel,
                    )
                )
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

/** Shows the tile and the six-per-row layout with the mesh behind it, updating as you edit. */
@Composable
private fun LivePreview(
    mode: SlotMode,
    primary: String?,
    accent: Color,
    subs: List<String>,
    name: String,
    showLabel: Boolean,
) {
    val ctx = LocalContext.current
    val d = LocalDensity.current
    val px = with(d) { Dims.ICON.dp.roundToPx() }
    val tile = remember(mode, primary, accent, subs.size) {
        (if (mode == SlotMode.APP && primary != null) AppCatalog.iconSync(ctx, primary, px)
        else IconArt.folder(accent.toArgb(), subs.size, px))?.asImageBitmap()
    }
    val colors by produceState(listOf(accent), primary, subs, accent) {
        val comps = listOfNotNull(primary) + subs
        val cols = comps.mapNotNull { AppCatalog.dominantColor(ctx, it) }.map { Color(it) }
        value = cols.ifEmpty { listOf(accent) }
    }
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF0F1012), shape)
            .border(1.dp, C.Stroke, shape)
            .drawBehind {
                val cs = colors
                for (i in 0 until 4) {
                    val c = cs[i % cs.size]
                    drawRect(
                        Brush.radialGradient(
                            listOf(c.copy(alpha = 0.30f), c.copy(alpha = 0f)),
                            center = Offset(size.width * (0.12f + 0.26f * i), size.height * (if (i % 2 == 0) 0.25f else 0.85f)),
                            radius = size.height * 1.15f,
                        )
                    )
                }
            }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (tile != null) Image(tile, null, Modifier.size(Dims.ICON.dp)) else Spacer(Modifier.size(Dims.ICON.dp))
                if (showLabel) {
                    Spacer(Modifier.height(2.dp))
                    Txt(name.ifBlank { "NAME" }, size = 10.sp, weight = FontWeight.Medium, maxLines = 1, align = TextAlign.Center)
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (subs.isEmpty()) {
                    Txt("Pick apps to preview", color = C.Sub, modifier = Modifier.padding(top = 14.dp))
                } else {
                    subs.chunked(Dims.COLS).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { row.forEach { AppIcon(it, 36.dp) } }
                    }
                }
            }
        }
    }
}

/** Grid picker: tap to select, numbers show the order they will appear in. */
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
    val pool = remember(apps, exclude) { apps.filter { it.component !in exclude } }
    val shown = remember(pool, query) {
        if (query.isBlank()) pool else pool.filter { it.label.contains(query, ignoreCase = true) }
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
