package com.ali.slidedeck.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** Draws the crisp folder icon. Used by the widget (RemoteViews) and the drawer, so both match pixel for pixel. */
object IconArt {
    private val customCache = LruCache<String, Bitmap>(16)

    /**
     * The main icon of a slot, exactly as the widget and the drawer show it:
     * custom gallery image, else the primary app's icon (App mode), else the folder glyph,
     * with the optional colour filter on top of the first two.
     */
    fun tile(context: Context, f: Folder, px: Int): Bitmap? {
        val base = f.iconFile?.let { loadCustom(context, it, px) }
            ?: if (f.isApp) AppCatalog.iconSync(context, f.primary!!, px) else null
        if (base == null) return folder(f.accent.toInt(), f.apps.size, px)
        return if (f.tint == 0) base else tinted(base, f.accent.toInt(), f.tint)
    }

    private fun tinted(src: Bitmap, accent: Int, level: Int): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = PorterDuffColorFilter(withAlpha(accent, if (level == 1) 0.28f else 0.55f), PorterDuff.Mode.SRC_ATOP)
        Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun iconDir(context: Context) = File(context.filesDir, "icons").apply { mkdirs() }

    /** Square, rounded-corner version of a saved gallery image at exactly [px]. */
    fun loadCustom(context: Context, name: String, px: Int): Bitmap? {
        val key = "$name@$px"
        customCache.get(key)?.let { return it }
        val file = File(iconDir(context), name)
        if (!file.exists()) return null
        val src = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return null
        val scaled = Bitmap.createScaledBitmap(src, px, px, true)
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val r = px * 0.22f
        Canvas(out).drawRoundRect(RectF(0f, 0f, px.toFloat(), px.toFloat()), r, r, paint)
        customCache.put(key, out)
        return out
    }

    /** Copies a picked image into app storage as a centre-cropped 256px square. Returns the file name. */
    suspend fun saveCustom(context: Context, uri: Uri, folderId: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 512) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val src = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return@runCatching null
            val side = minOf(src.width, src.height)
            val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val out = Bitmap.createScaledBitmap(square, 256, 256, true)
            val name = "ic_${folderId}_${System.currentTimeMillis()}.png"
            File(iconDir(context), name).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
            name
        }.getOrNull()
    }

    fun deleteCustom(context: Context, name: String?) {
        if (name == null) return
        runCatching { File(iconDir(context), name).delete() }
    }

    fun folder(accent: Int, appCount: Int, px: Int): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = px.toFloat()
        val stroke = s * 0.036f
        val r = s * 0.035f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = withAlpha(accent, 0.18f) }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; color = accent }
        val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = accent }
        val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke * 0.6f; color = withAlpha(accent, 0.4f)
        }

        val tab = RectF(0.06f * s, 0.18f * s, 0.42f * s, 0.34f * s)
        val body = RectF(0.06f * s, 0.30f * s, 0.94f * s, 0.82f * s)
        c.drawRoundRect(tab, r, r, fill); c.drawRoundRect(tab, r, r, line)
        c.drawRoundRect(body, r, r, fill); c.drawRoundRect(body, r, r, line)

        // Four notches: filled = apps inside (up to 4 shown).
        val shown = appCount.coerceIn(0, 4)
        for (i in 0 until 4) {
            val x = (0.17f + i * 0.19f) * s
            val cell = RectF(x, 0.48f * s, x + 0.13f * s, 0.48f * s + 0.13f * s)
            if (i < shown) c.drawRoundRect(cell, r * 0.6f, r * 0.6f, solid) else c.drawRoundRect(cell, r * 0.6f, r * 0.6f, dim)
        }
        return bmp
    }

    private fun withAlpha(color: Int, a: Float): Int =
        (color and 0x00FFFFFF) or ((a * 255f).toInt().coerceIn(0, 255) shl 24)
}
