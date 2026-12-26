package com.example.graphics

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLES20
import android.opengl.GLUtils
import kotlin.random.Random

/**
 * Generates high-resolution procedural textures uploaded directly to GPU memory (zero network dependency):
 * - 1024x2048 weathered runway asphalt with aggregate grain, tire skid arcs, painted runway designators,
 *   piano-key thresholds, touchdown zone bars, aiming blocks, centerline dashes, and shoulder chevrons.
 * - 512x512 organic terrain detail map with fields, subtle canopy/rock variation, and road grids.
 * - 512x512 reflective airport terminal curtain-wall glass with vertical mullions & warm lobby gradient.
 * - 256x256 soft radial aircraft contact shadow sprite.
 */
object ProceduralTextures {

    fun createRunwayTexture(runwayLabel: String = "32L"): Int {
        val w = 1024
        val h = 2048
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(101)

        // Base dark weathered concrete/asphalt with longitudinal track shading
        val baseGrad = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            intArrayOf(
                Color.rgb(34, 38, 45),
                Color.rgb(46, 51, 59),
                Color.rgb(39, 43, 50),
                Color.rgb(46, 51, 59),
                Color.rgb(34, 38, 45)
            ),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
            Shader.TileMode.CLAMP
        )
        p.shader = baseGrad
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        // Fine asphalt aggregate & subtle oil wear speckle
        for (i in 0 until 14000) {
            val sx = rng.nextInt(w).toFloat()
            val sy = rng.nextInt(h).toFloat()
            val v = rng.nextInt(26, 68)
            p.color = Color.argb(120, v, v + 2, v + 6)
            c.drawRect(sx, sy, sx + rng.nextInt(2, 6), sy + rng.nextInt(3, 10), p)
        }

        // Yellow safety shoulder chevrons along edges
        p.color = Color.argb(180, 232, 184, 38)
        p.strokeWidth = 6f
        var sy = 0f
        while (sy < h) {
            c.drawLine(4f, sy, 26f, sy + 24f, p)
            c.drawLine(w - 4f, sy, w - 26f, sy + 24f, p)
            sy += 64f
        }

        // Heavy rubber tire skid marks in both touchdown zones
        for (i in 0 until 260) {
            val xL = w * 0.31f + rng.nextFloat() * w * 0.16f
            val xR = w * 0.53f + rng.nextFloat() * w * 0.16f
            val yTop = h * 0.08f + rng.nextFloat() * h * 0.20f
            val yBot = h * 0.72f + rng.nextFloat() * h * 0.20f
            val len = 60f + rng.nextFloat() * 140f
            p.color = Color.argb(rng.nextInt(18, 56), 14, 16, 20)
            c.drawRect(xL, yTop, xL + 8f, yTop + len, p)
            c.drawRect(xR, yTop, xR + 8f, yTop + len, p)
            c.drawRect(xL, yBot, xL + 8f, yBot + len, p)
            c.drawRect(xR, yBot, xR + 8f, yBot + len, p)
        }

        // Subtle centerline tire oil streak
        p.color = Color.argb(38, 18, 20, 24)
        c.drawRect(w * 0.485f, 0f, w * 0.515f, h.toFloat(), p)

        // Crisp off-white runway markings
        p.color = Color.rgb(234, 238, 244)

        // Edge lines
        c.drawRect(34f, 16f, 60f, h - 16f, p)
        c.drawRect(w - 60f, 16f, w - 34f, h - 16f, p)

        // Threshold piano keys (both ends)
        val barCount = 8
        for (i in 0 until barCount) {
            val x = 92f + i * 108f
            c.drawRect(x, 36f, x + 64f, 188f, p)
            c.drawRect(x, h - 188f, x + 64f, h - 36f, p)
        }

        // Painted runway designator number near landing threshold
        val cleanNum = runwayLabel.replace("RWY ", "").trim()
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(236, 240, 246)
            textSize = 112f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText(cleanNum, w * 0.5f, h - 220f, numPaint)
        c.save()
        c.rotate(180f, w * 0.5f, 250f)
        c.drawText(cleanNum, w * 0.5f, 286f, numPaint)
        c.restore()

        // Aiming point blocks (big white rectangles)
        c.drawRect(164f, 340f, 304f, 510f, p)
        c.drawRect(w - 304f, 340f, w - 164f, 510f, p)
        c.drawRect(164f, h - 510f, 304f, h - 340f, p)
        c.drawRect(w - 304f, h - 510f, w - 164f, h - 340f, p)

        // Touchdown zone pairs
        for (row in 0..2) {
            val yTop = 560f + row * 124f
            val yBot = h - 560f - row * 124f - 82f
            c.drawRect(196f, yTop, 240f, yTop + 82f, p)
            c.drawRect(256f, yTop, 300f, yTop + 82f, p)
            c.drawRect(w - 300f, yTop, w - 256f, yTop + 82f, p)
            c.drawRect(w - 240f, yTop, w - 196f, yTop + 82f, p)

            c.drawRect(196f, yBot, 240f, yBot + 82f, p)
            c.drawRect(256f, yBot, 300f, yBot + 82f, p)
            c.drawRect(w - 300f, yBot, w - 256f, yBot + 82f, p)
            c.drawRect(w - 240f, yBot, w - 196f, yBot + 82f, p)
        }

        // Centerline dashes
        var cy = 330f
        while (cy < h - 360f) {
            c.drawRect(w * 0.5f - 16f, cy, w * 0.5f + 16f, cy + 92f, p)
            cy += 172f
        }

        return uploadTexture(bmp, repeat = false)
    }

    fun createGroundDetailTexture(): Int {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(77)

        c.drawColor(Color.rgb(212, 214, 210))

        // Organic layered landscape patches (fields, groves, ridges)
        for (i in 0 until 85) {
            val sx = rng.nextInt(size).toFloat()
            val sy = rng.nextInt(size).toFloat()
            val sw = 48f + rng.nextFloat() * 120f
            val sh = 42f + rng.nextFloat() * 110f
            val shade = rng.nextInt(178, 236)
            p.color = Color.argb(115, shade - 4, shade + 2, shade - 8)
            c.drawRect(sx, sy, sx + sw, sy + sh, p)
        }

        // Fine natural texture grain / micro-vegetation clusters
        for (i in 0 until 5500) {
            val sx = rng.nextInt(size).toFloat()
            val sy = rng.nextInt(size).toFloat()
            val shade = rng.nextInt(148, 248)
            p.color = Color.argb(95, shade, shade + 2, shade - 2)
            c.drawCircle(sx, sy, rng.nextFloat() * 4.5f + 1.5f, p)
        }

        // Subtle road/field grid lines for rich low-altitude speed perception
        p.color = Color.argb(42, 74, 82, 76)
        p.strokeWidth = 3f
        c.drawLine(0f, 256f, 512f, 256f, p)
        c.drawLine(256f, 0f, 256f, 512f, p)
        p.color = Color.argb(24, 96, 102, 92)
        p.strokeWidth = 1.5f
        c.drawLine(0f, 128f, 512f, 128f, p)
        c.drawLine(0f, 384f, 512f, 384f, p)
        c.drawLine(128f, 0f, 128f, 512f, p)
        c.drawLine(384f, 0f, 384f, 512f, p)

        return uploadTexture(bmp, repeat = true)
    }

    fun createTerminalGlassTexture(): Int {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Reflective architectural facade base
        p.shader = LinearGradient(
            0f, 0f, 0f, size.toFloat(),
            Color.rgb(66, 94, 128),
            Color.rgb(122, 160, 198),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        p.shader = null

        // Curtain wall window bays with warm interior lighting variation
        val rows = 10
        val cols = 12
        val cw = size / cols.toFloat()
        val ch = size / rows.toFloat()
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val x = col * cw + 4f
                val y = row * ch + 5f
                val hash = (row * 17 + col * 31) % 7
                p.color = when {
                    hash == 0 || hash == 2 -> Color.rgb(252, 224, 152) // warm lit office/lounge
                    hash == 4 -> Color.rgb(198, 228, 248) // cool bright terminal bay
                    else -> Color.rgb(52, 84, 118) // dark tinted glass
                }
                c.drawRect(x, y, x + cw - 8f, y + ch - 10f, p)
            }
            // Floor slab spandrel band
            p.color = Color.rgb(34, 44, 58)
            c.drawRect(0f, row * ch, size.toFloat(), row * ch + 4f, p)
        }
        return uploadTexture(bmp, repeat = true)
    }

    fun createContactShadowTexture(): Int {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val grad = RadialGradient(
            size * 0.5f, size * 0.5f, size * 0.48f,
            intArrayOf(
                Color.argb(190, 4, 8, 16),
                Color.argb(120, 6, 10, 18),
                Color.argb(38, 6, 10, 18),
                Color.argb(0, 6, 10, 18)
            ),
            floatArrayOf(0f, 0.38f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        p.shader = grad
        c.drawCircle(size * 0.5f, size * 0.5f, size * 0.48f, p)
        return uploadTexture(bmp, repeat = false)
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
