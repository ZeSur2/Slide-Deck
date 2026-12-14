package com.ali.slidedeck.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Geometry contract shared by the widget layout (res/layout/widget_slot.xml), the widget provider
 * and the drawer. All values are dp.
 */
object Dims {
    const val ICON = 50f      // main icon (spec: normal launcher size, 48–52dp)
    const val SUB_ICON = 48f  // sub-app icons
    const val TILE = 56f      // icon area of the widget (width)
    const val TILE_H = 72f    // icon area of the widget (height, fixed so the drawer can anchor exactly)
    const val HANDLE = 20f    // pull handle (App + sub-apps mode)
    const val CELL = 56f      // one sub-app cell, width
    const val ROW = 60f       // height of rows after the first
    const val COLS = 6        // sub-apps per row
}

/** 20 apps per slot in total, the main app (App mode) included. */
const val MAX_TOTAL = 20

fun maxSubApps(mode: SlotMode): Int = if (mode == SlotMode.APP) MAX_TOTAL - 1 else MAX_TOTAL

/** Sub-app cell = icon + breathing room. At the default 40dp icon this is the old 56 x 60dp cell. */
fun cellDp(subSize: Int): Float = subSize + 16f
fun rowDp(subSize: Int): Float = subSize + 20f

const val SUB_MIN = 28
const val SUB_MAX = 52

/** FOLDER: a folder icon that opens into apps. APP: a primary app (tap = launch) with a handle that opens sub-apps. */
@Serializable
enum class SlotMode { FOLDER, APP }

@Serializable
data class Folder(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "FOLDER",
    val mode: SlotMode = SlotMode.FOLDER,
    val primary: String? = null,
    val accent: Long = 0xFF8FA3B8,
    val apps: List<String> = emptyList(),
    val showLabel: Boolean = true,
    val vertical: Boolean = false,   // drawer opens downward/upward in columns instead of sideways in rows
    val swipe: Boolean = true,       // swipe (or tap) the tile; false = tap only, home-page swipes pass through
    val subSize: Int = 40,           // sub-app icon size in dp
    val bg: Int = 0,                 // 0 = mesh from the app icons, otherwise an index into BGS
    val bgSolid: Boolean = false,    // legacy: true = fully opaque (the editor now uses bgOpacity)
    val bgOpacity: Int = 80,         // background opacity in percent (10..100)
    val swipeDir: Int = -1,          // swipe direction: 0 right, 1 down, -1 follows the layout
    val iconFile: String? = null,    // custom main icon picked from the gallery (file in app storage)
    val tint: Int = 0,               // colour filter on the main icon: 0 none, 1 subtle, 2 bold
) {
    val isApp: Boolean get() = mode == SlotMode.APP && primary != null
}

const val OP_MIN = 10
const val OP_MAX = 100

fun Folder.swipeActive(): Boolean = swipe && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
fun Folder.swipeDown(): Boolean = if (swipeDir >= 0) swipeDir == 1 else vertical
/** The pull indicator on the handle points down when the slot is opened by a downward swipe (or opens vertically). */
fun Folder.handleDown(): Boolean = if (swipeActive()) swipeDown() else vertical
fun Folder.opacity(): Float = if (bgSolid) 1f else bgOpacity.coerceIn(OP_MIN, OP_MAX) / 100f

/**
 * Cells along the opening direction, tile included. The tile is cell 0 of the grid and the apps fill the rest,
 * so the box has no empty corner under (or beside) the main icon. Up to 6 apps stay in one line.
 */
fun gridLen(n: Int, cap: Int): Int {
    val c = maxOf(cap, 2)
    if (n + 1 <= minOf(7, c)) return n + 1
    val total = n + 1
    val hi = minOf(6, c)
    val lo = maxOf(2, minOf(4, c))
    var best = hi
    var bestEmpty = Int.MAX_VALUE
    for (l in hi downTo lo) {
        val empty = l * ((total + l - 1) / l) - total
        if (empty < bestEmpty) { bestEmpty = empty; best = l }
    }
    return best
}

class BgOption(val name: String, val color: Long)

/** Index 0 is the animated mesh; the last entry follows the slot colour. */
val BGS: List<BgOption> = listOf(
    BgOption("Mesh", 0xFF121417),
    BgOption("Black", 0xFF050506),
    BgOption("Graphite", 0xFF17181B),
    BgOption("Grey", 0xFF2C2D31),
    BgOption("Slate", 0xFF1E2630),
    BgOption("Midnight", 0xFF0E1424),
    BgOption("Wine", 0xFF24121A),
    BgOption("Forest", 0xFF10201A),
    BgOption("Colour", 0xFF121417),
)
const val BG_ACCENT = 8

/** Solid background colour of a slot, or null when it uses the animated mesh. */
fun bgArgb(f: Folder): Long? {
    if (f.bg <= 0 || f.bg >= BGS.size) return null
    if (f.bg == BG_ACCENT) {
        val a = f.accent
        val r = ((a shr 16) and 0xFF) * 0.28f
        val g = ((a shr 8) and 0xFF) * 0.28f
        val b = (a and 0xFF) * 0.28f
        return 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }
    return BGS[f.bg].color
}

@Serializable
data class DeckConfig(
    val folders: List<Folder> = emptyList(),
    val bindings: Map<Int, String> = emptyMap(),
) {
    fun folderFor(widgetId: Int): Folder? =
        bindings[widgetId]?.let { fid -> folders.firstOrNull { it.id == fid } }
}

val ACCENTS: List<Long> = listOf(
    0xFF8FA3B8, // steel
    0xFF8BD6A0, // mint
    0xFFE0A458, // amber
    0xFFE8837A, // coral
    0xFFA48FD9, // violet
    0xFF6BC5D9, // sky
    0xFFE59BC2, // rose
    0xFFD6DCE2, // bone
)

private val Context.deckDataStore: DataStore<Preferences> by preferencesDataStore(name = "slidedeck")

object DeckStore {
    private val KEY = stringPreferencesKey("config_json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(folder: Folder): String = json.encodeToString(Folder.serializer(), folder)

    fun decode(raw: String?): Folder? =
        raw?.let { runCatching { json.decodeFromString(Folder.serializer(), it) }.getOrNull() }

    private fun decodeConfig(raw: String?): DeckConfig =
        raw?.let { runCatching { json.decodeFromString(DeckConfig.serializer(), it) }.getOrNull() }
            ?: DeckConfig()

    fun flow(context: Context): Flow<DeckConfig> =
        context.applicationContext.deckDataStore.data
            .map { decodeConfig(it[KEY]) }
            .distinctUntilChanged()

    suspend fun get(context: Context): DeckConfig = flow(context).first()

    suspend fun update(context: Context, transform: (DeckConfig) -> DeckConfig) {
        context.applicationContext.deckDataStore.edit { prefs ->
            val next = transform(decodeConfig(prefs[KEY]))
            prefs[KEY] = json.encodeToString(DeckConfig.serializer(), next)
        }
    }

    suspend fun upsertFolder(context: Context, folder: Folder) = update(context) { cfg ->
        val exists = cfg.folders.any { it.id == folder.id }
        cfg.copy(
            folders = if (exists) cfg.folders.map { if (it.id == folder.id) folder else it }
            else cfg.folders + folder
        )
    }

    suspend fun deleteFolder(context: Context, folderId: String) = update(context) { cfg ->
        cfg.copy(
            folders = cfg.folders.filterNot { it.id == folderId },
            bindings = cfg.bindings.filterValues { it != folderId },
        )
    }

    suspend fun bind(context: Context, widgetId: Int, folderId: String) = update(context) { cfg ->
        cfg.copy(bindings = cfg.bindings + (widgetId to folderId))
    }

    suspend fun unbind(context: Context, widgetIds: IntArray) = update(context) { cfg ->
        cfg.copy(bindings = cfg.bindings - widgetIds.toSet())
    }
}
