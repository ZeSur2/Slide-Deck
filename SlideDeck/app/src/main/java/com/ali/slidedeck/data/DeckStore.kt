package com.ali.slidedeck.data

import android.content.Context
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

/** FOLDER: a folder icon that slides open. APP: a primary app icon (tap = launch) that slides open. */
@Serializable
enum class SlotMode { FOLDER, APP }

/**
 * One slot definition. [apps] = sub-apps revealed on slide (flattened ComponentNames, max 4).
 * [primary] is the main app in [SlotMode.APP].
 */
@Serializable
data class Folder(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "FOLDER",
    val mode: SlotMode = SlotMode.FOLDER,
    val primary: String? = null,
    val accent: Long = 0xFF8FA3B8,
    val glyph: String = "■",
    val apps: List<String> = emptyList(),
    val showLabel: Boolean = true,
) {
    val isApp: Boolean get() = mode == SlotMode.APP && primary != null
}

/** Whole persisted state: slot definitions + which widget instance shows which one. */
@Serializable
data class DeckConfig(
    val folders: List<Folder> = emptyList(),
    val bindings: Map<Int, String> = emptyMap(),
    /** Tap-calibrated widget bounds [l,t,r,b] (fallback engine only; Shizuku finds them live). */
    val slotBounds: Map<Int, List<Int>> = emptyMap(),
) {
    fun folderFor(widgetId: Int): Folder? =
        bindings[widgetId]?.let { fid -> folders.firstOrNull { it.id == fid } }
}

const val MAX_APPS = 4

val ACCENTS: List<Long> = listOf(
    0xFF8FA3B8, // steel
    0xFF7FD48A, // phosphor green
    0xFFE0A458, // amber
    0xFFD9706B, // rust
    0xFFA48FD9, // violet
    0xFF6BC5D9, // cyan
    0xFFD6DCE2, // bone
)

val GLYPHS: List<String> = listOf("■", "▶", "◆", "●", "★", "♪", "✦", "▲", "≡", "#", "@", "λ")

private val Context.deckDataStore: DataStore<Preferences> by preferencesDataStore(name = "slidedeck")

object DeckStore {
    private val KEY = stringPreferencesKey("config_json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun decode(raw: String?): DeckConfig =
        raw?.let { runCatching { json.decodeFromString(DeckConfig.serializer(), it) }.getOrNull() }
            ?: DeckConfig()

    fun flow(context: Context): Flow<DeckConfig> =
        context.applicationContext.deckDataStore.data
            .map { decode(it[KEY]) }
            .distinctUntilChanged()

    suspend fun get(context: Context): DeckConfig = flow(context).first()

    suspend fun update(context: Context, transform: (DeckConfig) -> DeckConfig) {
        context.applicationContext.deckDataStore.edit { prefs ->
            val next = transform(decode(prefs[KEY]))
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
        val ids = widgetIds.toSet()
        cfg.copy(bindings = cfg.bindings - ids, slotBounds = cfg.slotBounds - ids)
    }

    suspend fun saveBounds(context: Context, widgetId: Int, l: Int, t: Int, r: Int, b: Int) =
        update(context) { cfg -> cfg.copy(slotBounds = cfg.slotBounds + (widgetId to listOf(l, t, r, b))) }

    suspend fun seedDefaults(context: Context) = update(context) { cfg ->
        if (cfg.folders.isNotEmpty()) cfg else cfg.copy(
            folders = listOf(
                Folder(name = "MOVIES", glyph = "▶", accent = ACCENTS[2]),
                Folder(name = "ANIME", glyph = "✦", accent = ACCENTS[4]),
                Folder(name = "MANGA", glyph = "≡", accent = ACCENTS[1]),
            )
        )
    }
}
