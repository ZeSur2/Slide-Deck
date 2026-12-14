package com.ali.slidedeck.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppEntry(val label: String, val component: String, val genre: Genre = Genre.OTHER) {
    val packageName: String get() = component.substringBefore('/')
}

/** Launchable apps + icon caches shared by the editor, the widget and the drawer. */
object AppCatalog {
    private val iconCache = LruCache<String, ImageBitmap>(128)
    private val bitmapCache = LruCache<String, Bitmap>(64)
    private val colorCache = LruCache<String, Int>(128)
    private val labelCache = HashMap<String, String>()

    suspend fun launchable(context: Context): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0)
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .map { ri ->
                val cn = ComponentName(ri.activityInfo.packageName, ri.activityInfo.name)
                val label = ri.loadLabel(pm).toString()
                AppEntry(
                    label,
                    cn.flattenToShortString(),
                    Genres.classify(cn.packageName, label, ri.activityInfo.applicationInfo.category),
                )
            }
            .distinctBy { it.component }
            .sortedBy { it.label.lowercase() }
            .toList()
            .also { list -> synchronized(labelCache) { list.forEach { labelCache[it.component] = it.label } } }
    }

    fun label(context: Context, component: String): String {
        synchronized(labelCache) { labelCache[component]?.let { return it } }
        val cn = ComponentName.unflattenFromString(component) ?: return component
        return runCatching {
            context.packageManager.getActivityInfo(cn, 0).loadLabel(context.packageManager).toString()
        }.getOrDefault(cn.packageName).also { synchronized(labelCache) { labelCache[component] = it } }
    }

    fun cachedIcon(component: String): ImageBitmap? = iconCache.get(component)

    /** Async icon for Compose lists (144px). */
    suspend fun icon(context: Context, component: String, sizePx: Int = 144): ImageBitmap? {
        iconCache.get(component)?.let { return it }
        return withContext(Dispatchers.IO) {
            iconSync(context, component, sizePx)?.asImageBitmap()?.also { iconCache.put(component, it) }
        }
    }

    /** Exact-size icon bitmap. The widget and the drawer both use this so the tile looks identical in both. */
    fun iconSync(context: Context, component: String, px: Int): Bitmap? {
        val key = "$component@$px"
        bitmapCache.get(key)?.let { return it }
        val pm = context.packageManager
        val cn = ComponentName.unflattenFromString(component) ?: return null
        val drawable = runCatching { pm.getActivityIcon(cn) }
            .recoverCatching { pm.getApplicationIcon(cn.packageName) }
            .getOrNull() ?: return null
        return drawable.toBitmap(px, px).also { bitmapCache.put(key, it) }
    }

    /** Dominant vivid colour of an app icon (ARGB); tints the mesh nodes. */
    suspend fun dominantColor(context: Context, component: String): Int? {
        colorCache.get(component)?.let { return it }
        val img = icon(context, component) ?: return null
        return withContext(Dispatchers.Default) {
            val small = Bitmap.createScaledBitmap(
                img.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false), 12, 12, true
            )
            val hsv = FloatArray(3)
            val weight = FloatArray(12)
            val sumR = FloatArray(12); val sumG = FloatArray(12); val sumB = FloatArray(12)
            for (y in 0 until 12) for (x in 0 until 12) {
                val c = small.getPixel(x, y)
                if (android.graphics.Color.alpha(c) < 128) continue
                android.graphics.Color.colorToHSV(c, hsv)
                val w = hsv[1] * hsv[2]
                if (w < 0.08f) continue
                val bucket = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                weight[bucket] += w
                sumR[bucket] += android.graphics.Color.red(c) * w
                sumG[bucket] += android.graphics.Color.green(c) * w
                sumB[bucket] += android.graphics.Color.blue(c) * w
            }
            val best = weight.indices.maxByOrNull { weight[it] }
            val color = if (best == null || weight[best] <= 0f) {
                0xFF8FA3B8.toInt()
            } else {
                val w = weight[best]
                android.graphics.Color.rgb((sumR[best] / w).toInt(), (sumG[best] / w).toInt(), (sumB[best] / w).toInt())
            }
            colorCache.put(component, color)
            color
        }
    }

    /** Launch intent for a stored component, falling back to the package's default. */
    fun launchIntent(context: Context, component: String): Intent? {
        val cn = ComponentName.unflattenFromString(component)
        val direct = cn?.let {
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(it)
        }
        val resolved = direct?.takeIf { context.packageManager.resolveActivity(it, 0) != null }
            ?: context.packageManager.getLaunchIntentForPackage(component.substringBefore('/'))
        return resolved?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }
}
