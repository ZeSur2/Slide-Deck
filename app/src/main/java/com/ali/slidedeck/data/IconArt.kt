package com.ali.slidedeck.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Draws the crisp folder icon. Used by the widget (RemoteViews) and the drawer, so both match pixel for pixel. */
object IconArt {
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
