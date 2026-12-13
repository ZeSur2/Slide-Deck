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

/**
 * Geometry contract shared by the widget layout (res/layout/widget_slot.xml), the widget provider
 * and the drawer. All values are dp.
 */
object Dims {
    const val ICON = 50f      // main icon (spec: normal launcher size, 48–52dp)
    const val SUB_ICON = 48f  // sub-app icons
    const val TILE = 56f      // icon area of the widget
    const val HANDLE = 20f    // pull handle (App + sub-apps mode)
    const val CELL = 56f      // one sub-app cell, width
    const val ROW = 60f       // height of rows after the first
    const val COLS = 6        // sub-apps per row
}

/** 20 apps per slot in total, the main app (App mode) included. */
const val MAX_TOTAL = 20

fun maxSubApps(mode: SlotMode): Int = if (mode == SlotMode.APP) MAX_TOTAL - 1 else MAX_TOTAL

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
) {
    val isApp: Boolean get() = mode == SlotMode.APP && primary != null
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
