package com.ryunome.metronome

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs

internal object Palette {
    val ink = Color.rgb(6, 23, 26)
    val white = Color.rgb(233, 255, 252)
    val mint = Color.rgb(92, 244, 222)
    val muted = Color.rgb(142, 198, 196)
    val line = Color.rgb(49, 176, 169)
}

internal class BoardArt {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val italic = Typeface.create("sans-serif", Typeface.BOLD_ITALIC)
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)

    fun fill(color: Int): Paint = paint.apply {
        shader = null
        style = Paint.Style.FILL
        this.color = color
    }

    fun stroke(color: Int, width: Float): Paint = fill(color).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun type(size: Float, color: Int, slanted: Boolean = false, heavy: Boolean = true): Paint =
        fill(color).apply {
            textSize = size
            typeface = if (slanted) italic else if (heavy) bold else regular
            textAlign = Paint.Align.CENTER
        }

    fun text(canvas: Canvas, text: String, x: Float, y: Float, size: Float,
             color: Int = Palette.white, slanted: Boolean = false, heavy: Boolean = true) {
        val pen = type(size, color, slanted, heavy)
        canvas.drawText(text, x, y - (pen.ascent() + pen.descent()) / 2, pen)
    }

    fun panel(canvas: Canvas, rect: RectF, radius: Float, weight: Float) {
        val p = fill(Palette.ink)
        p.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
            Color.rgb(14, 46, 51), Color.rgb(6, 28, 33), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, radius, radius, p)
        canvas.drawRoundRect(rect, radius, radius, stroke(Palette.line, weight))
        val inner = RectF(rect).apply { inset(4 * weight, 4 * weight) }
        canvas.drawRoundRect(inner, radius * .78f, radius * .78f, stroke(0x3741b5ae, weight))
    }

    fun wave(canvas: Canvas, x: Float, y: Float, size: Float, color: Int = Palette.mint) {
        val lengths = floatArrayOf(.14f, .34f, .62f, 1f, .64f, .36f, .15f)
        val p = stroke(color, size * .049f)
        lengths.forEachIndexed { index, length ->
            val at = x + (index - 3) * size * .15f
            canvas.drawLine(at, y - size * length / 2, at, y + size * length / 2, p)
        }
    }

    fun equalizer(canvas: Canvas, x: Float, y: Float, width: Float, height: Float, mirror: Boolean) {
        val bars = intArrayOf(1, 3, 5, 7, 4, 3, 2)
        val gap = width / 48
        val column = (width - (bars.size - 1) * gap) / bars.size
        val step = height / 7
        for (i in bars.indices) {
            for (j in 0 until bars[if (mirror) bars.lastIndex - i else i]) {
                val left = x + i * (column + gap)
                val bottom = y - j * step
                canvas.drawRect(left, bottom - step * .75f, left + column, bottom,
                    fill(Color.argb(17 + j * 8, 56, 192, 185)))
            }
        }
    }

    fun glint(canvas: Canvas, x: Float, y: Float, width: Float, height: Float, flip: Boolean = false) {
        val tip = if (flip) x + width else x
        val tail = if (flip) x else x + width
        val path = Path().apply {
            moveTo(tip, y + height)
            lineTo(tip + (tail - tip) * .27f, y + height * .27f)
            lineTo(tail, y)
            close()
        }
        val p = fill(Palette.mint)
        p.shader = LinearGradient(x, y, x + width, y + height, 0x9d53ede0.toInt(), 0x0641cec8, Shader.TileMode.CLAMP)
        canvas.drawPath(path, p)
    }

    fun mascot(canvas: Canvas, x: Float, y: Float, width: Float) {
        canvas.save()
        canvas.translate(x - width / 2, y)
        canvas.scale(width / 160, width / 160)
        val green = Color.rgb(49, 199, 190)
        val shade = Color.rgb(20, 112, 116)
        val dark = Color.rgb(8, 39, 45)
        val face = Color.rgb(203, 255, 245)
        val pink = Color.rgb(229, 135, 184)
        for (side in 0..1) {
            canvas.save()
            if (side == 1) {
                canvas.translate(160f, 0f)
                canvas.scale(-1f, 1f)
            }
            canvas.drawPath(Path().apply {
                moveTo(52f, 29f)
                cubicTo(30f, 9f, 26f, 45f, 19f, 57f)
                cubicTo(12f, 68f, 8f, 72f, 2f, 76f)
                cubicTo(19f, 79f, 32f, 69f, 38f, 59f)
                cubicTo(35f, 70f, 36f, 74f, 33f, 80f)
                cubicTo(53f, 74f, 57f, 46f, 52f, 29f)
                close()
            }, fill(green))
            canvas.drawPath(Path().apply {
                moveTo(42f, 32f)
                cubicTo(30f, 29f, 38f, 66f, 10f, 73f)
                cubicTo(33f, 68f, 31f, 52f, 42f, 32f)
            }, fill(shade))
            canvas.drawPath(Path().apply {
                moveTo(51f, 28f)
                quadTo(44f, 13f, 51f, 6f)
                quadTo(53f, 15f, 62f, 21f)
                close()
            }, fill(pink))
            canvas.restore()
        }
        canvas.drawOval(44f, 17f, 116f, 80f, fill(dark))
        canvas.drawOval(52f, 30f, 108f, 77f, fill(face))
        canvas.drawPath(Path().apply {
            moveTo(49f, 52f)
            cubicTo(38f, 24f, 69f, 13f, 80f, 18f)
            cubicTo(106f, 15f, 123f, 33f, 110f, 56f)
            lineTo(103f, 53f)
            quadTo(96f, 48f, 95f, 35f)
            quadTo(91f, 49f, 78f, 51f)
            quadTo(80f, 48f, 76f, 42f)
            quadTo(69f, 52f, 62f, 54f)
            lineTo(64f, 43f)
            close()
        }, fill(dark))
        canvas.drawArc(48f, 18f, 112f, 59f, 190f, 151f, false, stroke(green, 2.2f))
        for (side in 0..1) {
            val eye = if (side == 0) 67f else 93f
            canvas.drawLine(eye - 5, 57f, eye, 54f, stroke(dark, 2.2f))
            canvas.drawLine(eye, 54f, eye + 5, 57f, stroke(dark, 2.2f))
            canvas.drawOval(eye - 5, 61f, eye + 4, 64f, fill(pink))
            val cuff = if (side == 0) 49f else 111f
            canvas.drawOval(cuff - 5, 46f, cuff + 5, 62f, fill(shade))
            canvas.drawCircle((cuff + 80) / 2, 76f, 6f, fill(green))
        }
        canvas.drawArc(75f, 60f, 85f, 69f, 0f, 180f, true, fill(dark))
        canvas.restore()
    }

    fun pad(canvas: Canvas, w: Float, h: Float, flash: Float, letter: String, focused: Boolean) {
        val rect = RectF(1.5f, 1.5f, w - 1.5f, h - 1.5f)
        val size = minOf(w, h)
        val corner = size * .18f
        val intensity = (flash * 82).toInt()
        val p = fill(Palette.ink)
        p.shader = LinearGradient(0f, 0f, w * .24f, h,
            intArrayOf(0xff247c7b.toInt(), Color.rgb(9 + intensity / 2, 59 + intensity, 63 + intensity),
                0xff1e7776.toInt()), floatArrayOf(0f, .53f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, corner, corner, p)
        val centerX = w / 2
        val centerY = h / 2
        p.shader = RadialGradient(centerX, centerY, size * .51f,
            intArrayOf(Color.argb(34 + intensity * 2, 117, 255, 236), 0x005cf4de), null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, corner, corner, p)
        repeat(3) { ring ->
            val radius = size * (.25f + ring * .089f)
            canvas.drawCircle(centerX, centerY, radius,
                stroke(Color.argb(68 - ring * 12 + intensity, 102, 240, 221), size * .006f))
        }
        canvas.drawRoundRect(rect, corner, corner, stroke(
            if (focused || flash > .1f) Palette.white else Palette.mint,
            if (focused) 3.5f else maxOf(1.5f, size * .014f)))
        text(canvas, letter, centerX, centerY, size * .53f, slanted = true)
    }

    fun gear(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        val path = Path()
        for (i in 0 until 32) {
            val angle = (i + .5) * Math.PI / 16
            val distance = if (i % 4 == 0 || i % 4 == 3) radius * .79f else radius
            val atX = x + (kotlin.math.cos(angle) * distance).toFloat()
            val atY = y + (kotlin.math.sin(angle) * distance).toFloat()
            if (i == 0) path.moveTo(atX, atY) else path.lineTo(atX, atY)
        }
        path.close()
        val p = stroke(color, radius * .115f)
        canvas.drawPath(path, p)
        canvas.drawCircle(x, y, radius * .34f, p)
    }

    fun toolbarRule(canvas: Canvas, center: Float, x: Float, edge: Float, y: Float, mirrored: Boolean) {
        val from = if (mirrored) center + x else edge
        val to = if (mirrored) edge else center - x
        if (abs(from - to) > 1) canvas.drawLine(from, y, to, y, stroke(0x7451e1d3, 1.4f))
    }
}
