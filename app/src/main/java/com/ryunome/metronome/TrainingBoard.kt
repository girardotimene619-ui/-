package com.ryunome.metronome

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

internal class TrainingBoard(private val host: MainActivity, initial: Settings) : ViewGroup(host) {
    private val art = BoardArt()
    private var config = initial
    private var playing = false
    private var active = -1
    private var landscape = false
    private var scale = 1f
    private var workWidth = 0f
    private var workHeight = 0f
    private var originX = 0f
    private var originY = 0f
    private val trainingPanel = RectF()
    private val tempoPanel = RectF()

    private val beats = List(12) { index -> Beat(index) }
    private val meter = Chip(initial.meter.label, "拍号", host::showMeter)
    private val subdivision = Chip(initial.subdivision.symbol, "节拍细分", host::showSubdivision)
    private val settings = Chip("⚙", "设置", host::showSettings)
    private val minus = StepButton(-1)
    private val plus = StepButton(1)
    private val bpm = BpmReadout()
    private val dial = Dial()
    private val play = Chip("▶", "播放", host::togglePlayback, primary = true)
    private val rates = RateReadout()
    private val left = TapPad(Hand.LEFT)
    private val right = TapPad(Hand.RIGHT)
    private val frame = object : Runnable {
        override fun run() {
            if (!playing || !isAttachedToWindow) return
            setActive(host.activeBeat())
            postOnAnimation(this)
        }
    }

    init {
        setWillNotDraw(false)
        isMotionEventSplittingEnabled = true
        layoutDirection = LAYOUT_DIRECTION_LTR
        (beats + listOf(meter, subdivision, settings, bpm, dial, minus, plus, play, rates, left, right))
            .forEach { addView(it) }
        applySettings(initial)
    }

    private fun setActive(beat: Int) {
        if (active == beat) return
        beats.getOrNull(active)?.invalidate()
        active = beat
        beats.getOrNull(active)?.invalidate()
    }

    fun setPlaying(value: Boolean) {
        playing = value
        play.contentDescription = if (value) "暂停" else "播放"
        play.invalidate()
        removeCallbacks(frame)
        if (value) postOnAnimation(frame) else setActive(-1)
    }

    fun showRates(value: TapRates) = rates.update(value)

    fun applySettings(value: Settings) {
        val old = config
        config = value
        meter.update(value.meter.label, "拍号 ${value.meter.label}")
        subdivision.update(value.subdivision.symbol, "节拍细分 ${value.subdivision.label}")
        bpm.contentDescription = "目标 BPM ${value.bpm}，点击输入"
        bpm.invalidate()
        dial.invalidate()
        beats.forEachIndexed { index, beat ->
            beat.visibility = if (index < value.meter.beats) VISIBLE else GONE
            beat.refresh()
        }
        if (old.meter != value.meter) {
            setActive(-1)
            requestLayout()
        }
        if (old.tapFlash && !value.tapFlash) {
            left.clearFlash()
            right.clearFlash()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        arrange(width, height) { view, x, y, w, h ->
            val childWidth = ((x + w / 2).roundToInt() - (x - w / 2).roundToInt()).coerceAtLeast(0)
            val childHeight = ((y + h / 2).roundToInt() - (y - h / 2).roundToInt()).coerceAtLeast(0)
            view.measure(MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        arrange(r - l, b - t) { view, x, y, w, h ->
            view.layout((x - w / 2).roundToInt(), (y - h / 2).roundToInt(),
                (x + w / 2).roundToInt(), (y + h / 2).roundToInt())
        }
    }

    private inline fun arrange(width: Int, height: Int,
                               place: (View, Float, Float, Float, Float) -> Unit) {
        workHeight = (height - paddingTop - paddingBottom).coerceAtLeast(1).toFloat()
        val available = (width - paddingLeft - paddingRight).coerceAtLeast(1).toFloat()
        landscape = available > workHeight * 1.18f
        workWidth = if (landscape) available else minOf(available, workHeight * .80f)
        originX = paddingLeft + (available - workWidth) / 2
        originY = paddingTop.toFloat()
        val w = workWidth
        val h = workHeight
        scale = if (landscape) minOf(w / 800, h / 450) else minOf(w / 430, h / 720)

        val leftCenter = if (landscape) .237f else .5f
        val controlY = if (landscape) .345f else .232f
        val controlOffset = if (landscape) .119f else .252f
        val controlWidth = if (landscape) .086f else .165f
        val controlHeight = h * if (landscape) .060f else .048f
        place(meter, originX + w * (leftCenter - controlOffset), originY + h * controlY, w * controlWidth, controlHeight)
        place(subdivision, originX + w * leftCenter, originY + h * controlY, w * controlWidth, controlHeight)
        place(settings, originX + w * (leftCenter + controlOffset), originY + h * controlY, w * controlWidth, controlHeight)

        val count = config.meter.beats
        val rows = if (count > 7) 2 else 1
        val columns = ceil(count.toFloat() / rows).toInt()
        val spread = w * if (landscape) .376f else .856f
        val beatWidth = minOf(spread / columns * .70f, h * if (landscape) .113f else .076f)
        val beatHeight = if (rows == 1) beatWidth else minOf(beatWidth, h * .045f)
        for (index in 0 until count) {
            val row = index / columns
            val inRow = minOf(columns, count - row * columns)
            val spacing = spread / columns
            val atX = leftCenter * w + (index % columns - (inRow - 1) / 2f) * spacing
            val beatY = h * (if (landscape) .222f else .151f) +
                (row - (rows - 1) / 2f) * (beatHeight + scale * 4)
            place(beats[index], originX + atX, originY + beatY, beatWidth, beatHeight)
        }

        if (landscape) {
            tempoPanel.set(.462f * w, .052f * h, .98f * w, .386f * h)
            trainingPanel.set(.017f * w, .412f * h, .983f * w, .858f * h)
            val dialSize = minOf(h * .27f, w * .176f)
            val dialX = w * .751f
            val dialY = h * .225f
            val stepSize = minOf(h * .069f, w * .043f)
            place(bpm, originX + w * .566f, originY + h * .136f, w * .192f, h * .121f)
            place(dial, originX + dialX, originY + dialY, dialSize, dialSize)
            place(minus, originX + dialX - dialSize * .5f - stepSize * .61f, originY + dialY, stepSize, stepSize)
            place(plus, originX + dialX + dialSize * .5f + stepSize * .61f, originY + dialY, stepSize, stepSize)
            place(left, originX + w * .179f, originY + h * .635f, w * .284f, h * .374f)
            place(right, originX + w * .821f, originY + h * .635f, w * .284f, h * .374f)
            place(rates, originX + w / 2, originY + h * .571f, w * .335f, h * .262f)
            place(play, originX + w * .15f, originY + h * .931f, w * .132f, h * .091f)
        } else {
            tempoPanel.setEmpty()
            trainingPanel.set(.027f * w, .676f * h, .973f * w, .98f * h)
            val dialSize = minOf(w * .404f, h * .221f)
            val stepSize = minOf(w * .085f, h * .049f)
            val stepOffset = dialSize * .5f + stepSize * .66f
            place(bpm, originX + w / 2, originY + h * .309f, w * .72f, h * .103f)
            place(dial, originX + w / 2, originY + h * .482f, dialSize, dialSize)
            place(minus, originX + w / 2 - stepOffset, originY + h * .482f, stepSize, stepSize)
            place(plus, originX + w / 2 + stepOffset, originY + h * .482f, stepSize, stepSize)
            place(play, originX + w / 2, originY + h * .63f, w * .25f, h * .058f)
            place(rates, originX + w / 2, originY + h * .753f, w * .86f, h * .142f)
            place(left, originX + w * .274f, originY + h * .898f, w * .417f, h * .131f)
            place(right, originX + w * .726f, originY + h * .898f, w * .417f, h * .131f)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = workWidth
        val h = workHeight
        val s = scale
        val paint = art.fill(Palette.ink)
        paint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(0xff08191b.toInt(), 0xff09252b.toInt(), 0xff07181d.toInt()),
            null, Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
        canvas.save()
        canvas.translate(originX, originY)
        art.glint(canvas, -w * .05f, 0f, w * .11f, h * .10f)
        art.glint(canvas, w * .916f, h * .075f, w * .124f, h * .108f)
        art.glint(canvas, -w * .019f, h * .32f, w * .103f, h * .106f)

        if (landscape) {
            art.panel(canvas, tempoPanel, 17 * s, 1.5f * s)
            art.equalizer(canvas, w * .488f, h * .372f, w * .165f, h * .122f, false)
            art.equalizer(canvas, w * .854f, h * .374f, w * .111f, h * .097f, true)
            canvas.drawLine(w * .05f, h * .932f, w * .93f, h * .932f, art.stroke(0x6551d1c7, s))
            art.glint(canvas, w * .019f, h * .897f, w * .06f, h * .087f)
            art.glint(canvas, w * .905f, h * .907f, w * .068f, h * .069f)
        } else {
            art.equalizer(canvas, w * .030f, h * .475f, w * .182f, h * .107f, false)
            art.equalizer(canvas, w * .788f, h * .479f, w * .182f, h * .102f, true)
            art.glint(canvas, w * .045f, h * .58f, w * .069f, h * .053f)
            art.mascot(canvas, w * .843f, h * .542f, minOf(w * .24f, h * .178f))
            val line = art.stroke(0x5154e3d2, 1.4f * s)
            canvas.drawLine(w * .047f, h * .648f, w * .35f, h * .648f, line)
            canvas.drawLine(w * .65f, h * .648f, w * .953f, h * .648f, line)
        }
        art.panel(canvas, trainingPanel, 19 * s, 1.6f * s)
        if (landscape) art.mascot(canvas, w / 2, h * .715f, minOf(w * .141f, h * .268f))
        drawHeading(canvas, w, h, s)
        canvas.restore()
    }

    private fun drawHeading(canvas: Canvas, w: Float, h: Float, s: Float) {
        val center = w * if (landscape) .237f else .5f
        val y = h * if (landscape) .108f else .073f
        val titleSize = minOf(29 * s, w * if (landscape) .037f else .073f)
        val crest = minOf(s * 65, h * .102f)
        art.mascot(canvas, center, y - titleSize * .55f - crest * .51f, crest)
        val wing = Path()
        for (sign in listOf(-1, 1)) {
            wing.rewind()
            wing.moveTo(center + sign * crest * .42f, y - titleSize * .55f)
            wing.cubicTo(center + sign * titleSize * 2, y - titleSize * .24f,
                center + sign * titleSize * 3, y - titleSize * 2.06f,
                center + sign * titleSize * 4.45f, y - titleSize * .76f)
            canvas.drawPath(wing, art.stroke(0x8e36c6bf.toInt(), 2.2f * s))
        }
        art.text(canvas, "龙娘の节拍器", center, y, titleSize)
        art.wave(canvas, center - titleSize * 3.85f, y, titleSize * .78f)
        art.wave(canvas, center + titleSize * 3.85f, y, titleSize * .78f)
        val toolY = h * if (landscape) .345f else .232f
        val offset = w * if (landscape) .119f else .252f
        art.toolbarRule(canvas, center, offset * .43f, center - offset * .57f, toolY, false)
        art.toolbarRule(canvas, center, offset * .43f, center + offset * .57f, toolY, true)
    }

    private open inner class Control(description: String, click: (() -> Unit)? = null) : View(host) {
        init {
            contentDescription = description
            isFocusable = true
            if (click != null) setOnClickListener { click() }
        }
        override fun getAccessibilityClassName() = android.widget.Button::class.java.name

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            invalidate()
        }
    }

    private open inner class Chip(
        private var label: String,
        description: String,
        click: (() -> Unit)?,
        private val primary: Boolean = false,
    ) : Control(description, click) {
        fun update(text: String, description: String) {
            if (text != label || description != contentDescription) {
                label = text
                contentDescription = description
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val size = minOf(w, h)
            val stroke = maxOf(1.2f, scale * 1.4f)
            val rect = RectF(stroke, stroke, w - stroke, h - stroke)
            val corner = size * if (primary) .48f else .28f
            val p = art.fill(Palette.ink)
            val glowing = isPressed || primary
            p.shader = LinearGradient(0f, 0f, 0f, h,
                if (glowing) 0xff6df4e3.toInt() else 0xff184c51.toInt(),
                if (glowing) 0xff15aca7.toInt() else 0xff0b292f.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(rect, corner, corner, p)
            canvas.drawRoundRect(rect, corner, corner,
                art.stroke(if (isFocused || glowing) Palette.white else Palette.mint, stroke))
            val color = if (glowing) Palette.ink else Palette.white
            when {
                primary -> {
                    val cx = w / 2
                    val cy = h / 2
                    val half = h * .216f
                    if (playing) {
                        canvas.drawRoundRect(cx - half * .9f, cy - half, cx - half * .25f, cy + half, stroke, stroke, art.fill(color))
                        canvas.drawRoundRect(cx + half * .25f, cy - half, cx + half * .9f, cy + half, stroke, stroke, art.fill(color))
                    } else canvas.drawPath(Path().apply {
                        moveTo(cx - half * .65f, cy - half * 1.17f)
                        lineTo(cx + half * 1.25f, cy)
                        lineTo(cx - half * .65f, cy + half * 1.17f)
                        close()
                    }, art.fill(color))
                }
                label == "⚙" -> art.gear(canvas, w / 2, h / 2, size * .29f, color)
                else -> art.text(canvas, label, w / 2, h / 2, minOf(h * .54f, w * .285f), color, slanted = true)
            }
        }
    }

    private inner class StepButton(private val delta: Int) :
        Chip(if (delta < 0) "−" else "+", if (delta < 0) "降低 BPM" else "提高 BPM", null) {
        private var repeats = 0
        private val repeat = object : Runnable {
            override fun run() {
                if (!isPressed || !isAttachedToWindow) return
                host.adjustBpm(delta * if (++repeats > 12) 5 else 1)
                postDelayed(this, 65)
            }
        }

        init { isClickable = true }

        override fun performClick(): Boolean {
            super.performClick()
            host.adjustBpm(delta)
            return true
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isPressed = true
                    repeats = 0
                    postDelayed(repeat, 390)
                }
                MotionEvent.ACTION_MOVE -> if (isPressed &&
                    (event.x < 0 || event.y < 0 || event.x > width || event.y > height)) endPress()
                MotionEvent.ACTION_UP -> {
                    if (isPressed && repeats == 0) performClick()
                    endPress()
                }
                MotionEvent.ACTION_CANCEL -> endPress()
            }
            return true
        }

        override fun onDetachedFromWindow() {
            endPress()
            super.onDetachedFromWindow()
        }

        private fun endPress() {
            isPressed = false
            removeCallbacks(repeat)
        }
    }

    private inner class Beat(private val index: Int) : Control("节拍", { host.cycleAccent(index) }) {
        fun refresh() {
            val accent = config.accents.getOrNull(index) ?: return
            contentDescription = "第 ${index + 1} 拍，${listOf("静音", "普通拍", "重音", "强重音")[accent]}"
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val level = config.accents.getOrNull(index) ?: return
            val w = width.toFloat()
            val h = height.toFloat()
            val margin = minOf(w, h) * .12f
            val rect = RectF(margin, margin, w - margin, h - margin)
            val corner = margin * 1.12f
            val stroke = maxOf(1f, scale * 1.35f)
            val shape = Path().apply { addRoundRect(rect, corner, corner, Path.Direction.CW) }
            canvas.drawPath(shape, art.fill(if (isPressed) 0xff1a666b.toInt() else 0xff0b2428.toInt()))
            canvas.save()
            canvas.clipPath(shape)
            repeat(3) { i ->
                val row = rect.height() / 3
                val y = rect.top + i * row
                if (level > i) canvas.drawRect(rect.left, y, rect.right, y + row - stroke,
                    art.fill(when (i) {
                        0 -> Palette.white
                        1 -> 0xff278b88.toInt()
                        else -> Palette.mint
                    }))
                if (i > 0) canvas.drawLine(rect.left, y - stroke / 2, rect.right, y - stroke / 2,
                    art.stroke(Palette.line, stroke))
            }
            canvas.restore()
            canvas.drawPath(shape, art.stroke(if (level == 0) 0xff477477.toInt() else Palette.line, stroke))
            if (active == index || isFocused) {
                rect.inset(-margin * .48f, -margin * .48f)
                canvas.drawRoundRect(rect, corner, corner, art.stroke(Palette.white, stroke * 1.5f))
            }
        }
    }

    private inner class BpmReadout : Control("目标 BPM", host::showBpm) {
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val font = minOf(h * if (landscape) .74f else .76f, w * if (landscape) .25f else .29f)
            val digit = config.bpm.toString()
            if (landscape) {
                val digitWidth = art.type(font, Palette.white, slanted = true).measureText(digit)
                val labelWidth = font * .90f
                val x = (w - digitWidth - labelWidth) / 2
                art.text(canvas, digit, x + digitWidth / 2, h * .48f, font, slanted = true)
                art.text(canvas, "BPM", x + digitWidth + labelWidth * .58f, h * .62f, font * .38f,
                    Palette.muted, slanted = true, heavy = false)
            } else {
                art.text(canvas, digit, w / 2, h * .36f, font, slanted = true)
                art.text(canvas, "BPM", w / 2, h * .81f, font * .30f, Palette.muted, slanted = true)
                val stroke = art.stroke(Palette.line, scale * 1.4f)
                canvas.drawLine(w * .30f, h * .82f, w * .41f, h * .82f, stroke)
                canvas.drawLine(w * .59f, h * .82f, w * .70f, h * .82f, stroke)
            }
            if (isFocused || isPressed) {
                canvas.drawRoundRect(2f, 2f, w - 2, h - 2, 8 * scale, 8 * scale,
                    art.stroke(Palette.white, scale))
            }
        }
    }

    private inner class Dial : Control("调节 BPM") {
        private var previousAngle = 0.0
        private var previousY = 0f
        private var value = 0.0
        private var pointer = -1

        override fun getAccessibilityClassName() = android.widget.SeekBar::class.java.name

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            val type = AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT
            val min = Settings.MIN_BPM.toFloat()
            val max = Settings.MAX_BPM.toFloat()
            val current = config.bpm.toFloat()
            @Suppress("DEPRECATION")
            info.rangeInfo = if (Build.VERSION.SDK_INT >= 30) AccessibilityNodeInfo.RangeInfo(type, min, max, current)
            else AccessibilityNodeInfo.RangeInfo.obtain(type, min, max, current)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }

        override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
            when (action) {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id -> {
                    val progress = arguments?.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)
                        ?: return false
                    host.setBpm(progress.roundToInt())
                }
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> host.adjustBpm(1)
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> host.adjustBpm(-1)
                else -> return super.performAccessibilityAction(action, arguments)
            }
            return true
        }

        override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PLUS -> host.adjustBpm(1)
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MINUS -> host.adjustBpm(-1)
                else -> return super.onKeyDown(keyCode, event)
            }
            return true
        }

        private fun angle(x: Float, y: Float) = atan2((y - height / 2f).toDouble(), (x - width / 2f).toDouble())

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointer = event.getPointerId(0)
                    previousAngle = angle(event.x, event.y)
                    previousY = event.y
                    value = config.bpm.toDouble()
                    isPressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    val i = event.findPointerIndex(pointer)
                    if (i < 0) return true
                    val x = event.getX(i)
                    val y = event.getY(i)
                    val at = angle(x, y)
                    var delta = at - previousAngle
                    if (delta > PI) delta -= 2 * PI
                    if (delta < -PI) delta += 2 * PI
                    val centerDistance = kotlin.math.hypot(x - width / 2f, y - height / 2f)
                    val change = if (centerDistance < width * .15f) {
                        (previousY - y) * 420.0 / width
                    } else delta * 1180 / (PI * 1.5)
                    value = (value + change).coerceIn(Settings.MIN_BPM.toDouble(), Settings.MAX_BPM.toDouble())
                    previousAngle = at
                    previousY = y
                    host.setBpm(value.roundToInt())
                }
                MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == pointer) {
                    val next = if (event.actionIndex == 0) 1 else 0
                    pointer = event.getPointerId(next)
                    previousAngle = angle(event.getX(next), event.getY(next))
                    previousY = event.getY(next)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pointer = -1
                    isPressed = false
                }
            }
            return true
        }

        override fun onDraw(canvas: Canvas) {
            val x = width / 2f
            val y = height / 2f
            val radius = minOf(x, y) * .94f
            if (radius <= 0) return
            val p = art.fill(Palette.mint)
            p.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
                0xffb8fff5.toInt(), 0xff05a29b.toInt(), Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, radius, p)
            canvas.drawCircle(x, y, radius * .934f, art.fill(0xff092428.toInt()))
            val progress = (config.bpm - Settings.MIN_BPM) / (Settings.MAX_BPM - Settings.MIN_BPM).toFloat()
            for (i in 0..60) {
                val angle = (135 + i * 4.5) * PI / 180
                val dx = cos(angle).toFloat()
                val dy = sin(angle).toFloat()
                val inner = radius * if (i % 5 == 0) .806f else .85f
                canvas.drawLine(x + dx * inner, y + dy * inner, x + dx * radius * .896f, y + dy * radius * .896f,
                    art.stroke(if (i / 60f <= progress) Palette.mint else 0xff376f71.toInt(), maxOf(1f, radius * .012f)))
            }
            p.shader = RadialGradient(x - radius * .33f, y - radius * .32f, radius * 1.09f,
                intArrayOf(0xff397478.toInt(), 0xff1c434a.toInt(), 0xff092327.toInt()),
                null, Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, radius * .753f, p)
            canvas.drawCircle(x, y, radius * .753f, art.stroke(0xff326166.toInt(), radius * .015f))
            art.wave(canvas, x, y, radius * .35f)
            val angle = (135 + 270 * progress) * PI / 180
            canvas.drawCircle(x + cos(angle).toFloat() * radius * .651f,
                y + sin(angle).toFloat() * radius * .651f, radius * .059f, art.fill(Palette.white))
            if (isFocused || isPressed) canvas.drawCircle(x, y, radius,
                art.stroke(Palette.white, radius * .019f))
        }
    }

    private inner class TapPad(private val hand: Hand) : Control(if (hand == Hand.LEFT) "L 左手敲击" else "R 右手敲击") {
        private var lastFlash = -1L
        private val letter = if (hand == Hand.LEFT) "L" else "R"

        init { isClickable = true }

        fun clearFlash() {
            lastFlash = -1L
            invalidate()
        }

        private fun record(timestamp: Long) {
            host.tap(hand, timestamp)
            host.vibration(this)
            if (config.tapFlash) {
                lastFlash = android.os.SystemClock.uptimeMillis()
                postInvalidateOnAnimation()
            }
        }

        override fun performClick(): Boolean {
            super.performClick()
            record(uptimeNanos())
            return true
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                val index = event.actionIndex
                if (event.getX(index) in 0f..width.toFloat() && event.getY(index) in 0f..height.toFloat()) {
                    val time = if (Build.VERSION.SDK_INT >= 34) event.eventTimeNanos else event.eventTime * 1_000_000L
                    record(time)
                }
            }
            return true
        }

        override fun onDraw(canvas: Canvas) {
            val flash = if (lastFlash < 0) 0f else
                (1f - (android.os.SystemClock.uptimeMillis() - lastFlash) / 140f).coerceIn(0f, 1f)
            art.pad(canvas, width.toFloat(), height.toFloat(), flash, letter, isFocused)
            if (flash > 0f) postInvalidateOnAnimation()
        }
    }

    private inner class RateReadout : View(host) {
        private var total = "--"
        private var left = "--"
        private var right = "--"

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            announceRates()
        }

        private fun format(rate: Double?): String = rate?.let {
            val rounded = floor(it + .5).toLong()
            if (rounded < 1_000_000) rounded.toString() else
                java.lang.String.format(java.util.Locale.ROOT, "%.1g", it)
        } ?: "--"

        fun update(value: TapRates) {
            val nextTotal = format(value.total)
            val nextLeft = format(value.left)
            val nextRight = format(value.right)
            if (total == nextTotal && left == nextLeft && right == nextRight) return
            total = nextTotal
            left = nextLeft
            right = nextRight
            announceRates()
            invalidate()
        }

        private fun announceRates() {
            contentDescription = "实时敲击速度，总计 $total BPM，左手 $left BPM，右手 $right BPM"
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val heading = minOf(h * .177f, w * .063f)
            val headingY = h * .14f
            art.text(canvas, "实时敲击速度", w / 2, headingY, heading)
            art.wave(canvas, w / 2 - heading * 4.1f, headingY, heading * .95f)
            art.wave(canvas, w / 2 + heading * 4.1f, headingY, heading * .95f)
            val font = minOf(h * .48f, w * (if (total.length > 4) .16f else .214f))
            val digit = art.type(font, Palette.mint, slanted = true).measureText(total)
            val label = font * .94f
            val start = (w - digit - label) / 2
            art.text(canvas, total, start + digit / 2, h * .51f, font, Palette.mint, slanted = true)
            art.text(canvas, "BPM", start + digit + label * .60f, h * .58f, font * .40f,
                Palette.muted, slanted = true, heavy = false)
            val band = RectF(w * .06f, h * .763f, w * .94f, h * .98f)
            canvas.drawRoundRect(band, band.height() / 2, band.height() / 2, art.stroke(0x956ebfba.toInt(), scale))
            val cellWidth = band.width() / 3
            val labels = listOf("总计" to total, "左手" to left, "右手" to right)
            labels.forEachIndexed { i, (name, value) ->
                val edge = band.left + i * cellWidth
                if (i > 0) canvas.drawLine(edge, band.top + band.height() * .23f, edge, band.bottom - band.height() * .23f,
                    art.stroke(0x956ebfba.toInt(), scale))
                val size = minOf(band.height() * .53f, cellWidth / (value.length * .65f + 2.7f))
                val labelWidth = art.type(size, Palette.white, heavy = false).measureText(name)
                val valueWidth = art.type(size, Palette.mint, slanted = true).measureText(value)
                val gap = size * .31f
                val at = edge + (cellWidth - labelWidth - gap - valueWidth) / 2
                art.text(canvas, name, at + labelWidth / 2, band.centerY(), size, heavy = false)
                art.text(canvas, value, at + labelWidth + gap + valueWidth / 2, band.centerY(), size, Palette.mint, slanted = true)
            }
        }
    }
}
