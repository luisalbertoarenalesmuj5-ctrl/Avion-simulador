package com.example.graphics

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLUtils
import kotlin.random.Random

/**
 * Generates crisp procedural textures uploaded directly to GPU memory (zero network dependency):
 * - Weathered runway asphalt with piano-key thresholds, touchdown zone bars, aiming points, centerline dashes, and tire skid marks.
 * - Brushed metallic fuselage/wing grain with panel seams.
 * - Soft radial cloud puff sprite.
 */
object ProceduralTextures {

    fun createRunwayTexture(): Int {
        val w = 512
        val h = 1024
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(101)

        // Base dark weathered asphalt
        c.drawColor(Color.rgb(42, 46, 54))

        // Asphalt aggregate speckle & subtle longitudinal wear bands
        for (i in 0 until 4500) {
            val sx = rng.nextInt(w).toFloat()
            val sy = rng.nextInt(h).toFloat()
            val v = rng.nextInt(32, 66)
            p.color = Color.rgb(v, v + 2, v + 6)
            c.drawRect(sx, sy, sx + 3f, sy + 5f, p)
        }

        // Rubber tire skid marks around touchdown zones
        p.color = Color.argb(65, 18, 20, 24)
        c.drawRect(w * 0.34f, h * 0.10f, w * 0.45f, h * 0.28f, p)
        c.drawRect(w * 0.55f, h * 0.10f, w * 0.66f, h * 0.28f, p)
        c.drawRect(w * 0.34f, h * 0.72f, w * 0.45f, h * 0.90f, p)
        c.drawRect(w * 0.55f, h * 0.72f, w * 0.66f, h * 0.90f, p)

        // Crisp white runway markings
        p.color = Color.rgb(232, 236, 242)

        // Edge lines
        c.drawRect(14f, 8f, 28f, h - 8f, p)
        c.drawRect(w - 28f, 8f, w - 14f, h - 8f, p)

        // Threshold piano keys (both ends)
        val barCount = 8
        for (i in 0 until barCount) {
            val x = 44f + i * 54f
            c.drawRect(x, 18f, x + 32f, 92f, p)
            c.drawRect(x, h - 92f, x + 32f, h - 18f, p)
        }

        // Aiming point blocks (big white rectangles)
        c.drawRect(82f, 165f, 152f, 248f, p)
        c.drawRect(w - 152f, 165f, w - 82f, 248f, p)
        c.drawRect(82f, h - 248f, 152f, h - 165f, p)
        c.drawRect(w - 152f, h - 248f, w - 82f, h - 165f, p)

        // Touchdown zone pairs
        for (row in 0..1) {
            val yTop = 278f + row * 68f
            val yBot = h - 278f - row * 68f - 40f
            c.drawRect(98f, yTop, 120f, yTop + 40f, p)
            c.drawRect(128f, yTop, 150f, yTop + 40f, p)
            c.drawRect(w - 150f, yTop, w - 128f, yTop + 40f, p)
            c.drawRect(w - 120f, yTop, w - 98f, yTop + 40f, p)

            c.drawRect(98f, yBot, 120f, yBot + 40f, p)
            c.drawRect(128f, yBot, 150f, yBot + 40f, p)
            c.drawRect(w - 150f, yBot, w - 128f, yBot + 40f, p)
            c.drawRect(w - 120f, yBot, w - 98f, yBot + 40f, p)
        }

        // Centerline dashes
        var cy = 128f
        while (cy < h - 140f) {
            c.drawRect(w * 0.5f - 8f, cy, w * 0.5f + 8f, cy + 44f, p)
            cy += 84f
        }

        return uploadTexture(bmp, repeat = false)
    }

    fun createGroundDetailTexture(): Int {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        val rng = Random(77)

        c.drawColor(Color.rgb(215, 215, 215))
        for (i in 0 until 2200) {
            val sx = rng.nextInt(size).toFloat()
            val sy = rng.nextInt(size).toFloat()
            val shade = rng.nextInt(175, 245)
            p.color = Color.rgb(shade, shade, shade)
            c.drawRect(sx, sy, sx + rng.nextInt(4, 14), sy + rng.nextInt(4, 14), p)
        }
        // Subtle agricultural / urban grid lines for crisp motion perception
        p.color = Color.argb(30, 80, 90, 80)
        p.strokeWidth = 2f
        c.drawLine(0f, 128f, 256f, 128f, p)
        c.drawLine(128f, 0f, 128f, 256f, p)

        return uploadTexture(bmp, repeat = true)
    }

    fun createTerminalGlassTexture(): Int {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()

        c.drawColor(Color.rgb(180, 200, 220))
        // Curtain wall window bays
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val x = col * 32f + 4f
                val y = row * 32f + 4f
                val lit = (row * 7 + col * 13) % 3 != 0
                p.color = if (lit) Color.rgb(248, 225, 165) else Color.rgb(88, 126, 162)
                c.drawRect(x, y, x + 24f, y + 22f, p)
            }
        }
        return uploadTexture(bmp, repeat = true)
    }

    private fun uploadTexture(bmp: Bitmap, repeat: Boolean): Int {
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val id = texIds[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bmp.recycle()
        return id
    }
}
