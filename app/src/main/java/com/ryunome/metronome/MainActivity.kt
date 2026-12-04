package com.ryunome.metronome

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.AdapterView
import android.widget.Toast
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("metronome", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var board: TrainingBoard
    private lateinit var tempo: TapTempo
    private lateinit var audio: MetronomeAudio
    private lateinit var audioManager: AudioManager
    private lateinit var focus: AudioFocusRequest
    private lateinit var sounds: SoundPool
    private var tapSoundId = 0
    private var tapSoundReady = false
    private var playing = false
    private var config = Settings()
    private val save = Runnable { config.save(prefs) }
    private val updateRates = object : Runnable {
        override fun run() {
            refreshRates()
            handler.postDelayed(this, 200)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = Settings.load(prefs)
        tempo = TapTempo(config.tapWindow)
        audio = MetronomeAudio(config) {
            if (playing && !isDestroyed) {
                stop()
                Toast.makeText(this, "音频输出中断，请重新播放。", Toast.LENGTH_SHORT).show()
            }
        }
        audioManager = getSystemService(AudioManager::class.java)
        volumeControlStream = AudioManager.STREAM_MUSIC
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ change -> if (change < 0) stop() }, handler).build()
        sounds = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attributes).build()
        sounds.setOnLoadCompleteListener { _, id, status ->
            if (id == tapSoundId && status == 0) tapSoundReady = true
        }
        tapSoundId = sounds.load(this, R.raw.tap, 1)

        board = TrainingBoard(this, config)
        setContentView(board)
        board.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val safe = insets.getInsets(WindowInsets.Type.displayCutout() or WindowInsets.Type.systemBars())
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            }
            insets
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
        applyWindowSettings()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        board.requestApplyInsets()
        board.requestLayout()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.apply {
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsets.Type.systemBars())
            }
        }
    }

    override fun onStart() {
        super.onStart()
        handler.post(updateRates)
    }

    override fun onStop() {
        stop()
        handler.removeCallbacks(updateRates)
        handler.removeCallbacks(save)
        save.run()
        super.onStop()
    }

    override fun onDestroy() {
        audio.close()
        sounds.release()
        super.onDestroy()
    }

    private fun applyWindowSettings() {
        val orientation = when (config.orientation) {
            Orientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            Orientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            Orientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        if (requestedOrientation != orientation) requestedOrientation = orientation
        if (config.keepAwake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun update(newConfig: Settings) {
        if (config == newConfig) return
        val previous = config
        config = newConfig
        audio.settings = newConfig
        tempo.windowSize = newConfig.tapWindow
        if (previous.orientation != config.orientation || previous.keepAwake != config.keepAwake) {
            applyWindowSettings()
        }
        if (previous.tapWindow != config.tapWindow) refreshRates()
        board.applySettings(newConfig)
        handler.removeCallbacks(save)
        handler.postDelayed(save, 200)
    }

    fun setBpm(bpm: Int) = update(config.copy(bpm = bpm.coerceIn(Settings.MIN_BPM, Settings.MAX_BPM)))
    fun adjustBpm(delta: Int) = setBpm(config.bpm + delta)

    fun cycleAccent(beat: Int) {
        val accents = config.accents.toMutableList()
        accents[beat] = (accents[beat] + 1) % 4
        update(config.copy(accents = accents))
    }

    fun activeBeat(): Int = audio.currentBeat(config.meter)

    fun togglePlayback() {
        if (playing) {
            stop()
        } else if (audioManager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            playing = true
            audio.start()
            board.setPlaying(true)
        } else {
            Toast.makeText(this, "暂时无法获取音频输出。", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stop() {
        if (!playing) return
        playing = false
        audio.stop()
        audioManager.abandonAudioFocusRequest(focus)
        board.setPlaying(false)
    }

    fun tap(hand: Hand, eventTime: Long) {
        tempo.record(hand, eventTime)
        if (config.tapSound && tapSoundReady) sounds.play(tapSoundId, .6f, .6f, 1, 0, 1f)
        refreshRates()
    }

    fun vibration(view: android.view.View) {
        if (config.vibration) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun refreshRates() = board.showRates(tempo.rates(uptimeNanos()))

    fun showBpm() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE
            setSingleLine()
            setText(config.bpm.toString())
            selectAll()
        }
        val dialog = AlertDialog.Builder(this).setTitle("目标 BPM")
            .setView(LinearLayout(this).apply {
                val side = dp(24)
                setPadding(side, 0, side, 0)
                addView(input, LinearLayout.LayoutParams(-1, -2))
            })
            .setNegativeButton("取消", null).setPositiveButton("确定", null).create()
        fun submit() {
            val value = input.text.toString().toIntOrNull()
            if (value == null || value !in Settings.MIN_BPM..Settings.MAX_BPM) {
                input.error = "请输入 20～1200 之间的整数"
            } else {
                setBpm(value)
                dialog.dismiss()
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { submit() }
            input.setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_DONE) false else { submit(); true }
            }
        }
        input.requestFocus()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
    }

    fun showMeter() {
        val values = Meter.entries
        AlertDialog.Builder(this).setTitle("拍号")
            .setSingleChoiceItems(values.map { it.label }.toTypedArray(), config.meter.ordinal) { dialog, which ->
                val newMeter = values[which]
                if (newMeter != config.meter) update(config.copy(meter = newMeter, accents = newMeter.defaultAccents()))
                dialog.dismiss()
            }.setNegativeButton("取消", null).show()
    }

    fun showSubdivision() {
        val values = Subdivision.entries
        AlertDialog.Builder(this).setTitle("节拍细分")
            .setSingleChoiceItems(values.map { it.label }.toTypedArray(), config.subdivision.ordinal) { dialog, which ->
                update(config.copy(subdivision = values[which]))
                dialog.dismiss()
            }.setNegativeButton("取消", null).show()
    }

    fun showSettings() {
        val settings = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(4), dp(24), dp(8))
        }

        fun title(text: String) = TextView(this).apply {
            this.text = text
            textSize = 16f
            setPadding(0, dp(10), 0, dp(4))
            settings.addView(this)
        }

        fun slider(label: String, min: Int, max: Int, value: Int, suffix: String, change: (Int) -> Unit) {
            val caption = title("$label  $value$suffix")
            settings.addView(SeekBar(this).apply {
                contentDescription = label
                this.max = max - min
                progress = value - min
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                        caption.text = "$label  ${progress + min}$suffix"
                        if (fromUser) change(progress + min)
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                })
            }, LinearLayout.LayoutParams(-1, dp(48)))
        }

        fun select(label: String, options: List<String>, selected: Int, change: (Int) -> Unit) {
            title(label)
            settings.addView(Spinner(this).apply {
                contentDescription = label
                adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, options)
                setSelection(selected)
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>, view: android.view.View?, position: Int, id: Long) {
                        change(position)
                    }
                    override fun onNothingSelected(parent: AdapterView<*>) = Unit
                }
            }, LinearLayout.LayoutParams(-1, dp(48)))
        }

        fun toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
            settings.addView(Switch(this).apply {
                text = label
                textSize = 16f
                isChecked = value
                setOnCheckedChangeListener { _, checked -> change(checked) }
            }, LinearLayout.LayoutParams(-1, dp(48)))
        }

        slider("节拍器音量", 0, 100, config.volume, "%") { update(config.copy(volume = it)) }
        select("节拍器音色", Tone.entries.map { it.label }, config.tone.ordinal) {
            update(config.copy(tone = Tone.entries[it]))
        }
        toggle("敲击音效", config.tapSound) { update(config.copy(tapSound = it)) }
        toggle("敲击视觉反馈", config.tapFlash) { update(config.copy(tapFlash = it)) }
        toggle("敲击震动反馈", config.vibration) { update(config.copy(vibration = it)) }
        slider("实时 BPM 窗口", 2, 32, config.tapWindow, " 个间隔") { update(config.copy(tapWindow = it)) }
        select("屏幕方向", listOf("自动", "竖屏", "横屏"), config.orientation.ordinal) {
            update(config.copy(orientation = Orientation.entries[it]))
        }
        toggle("保持屏幕常亮", config.keepAwake) { update(config.copy(keepAwake = it)) }

        AlertDialog.Builder(this).setTitle("设置")
            .setView(ScrollView(this).apply { addView(settings) })
            .setNeutralButton("恢复默认") { _, _ ->
                AlertDialog.Builder(this).setTitle("恢复默认设置？")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("恢复") { _, _ -> update(Settings()); showSettings() }.show()
            }.setPositiveButton("完成", null).show()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}

internal fun uptimeNanos(): Long = if (Build.VERSION.SDK_INT >= 35) SystemClock.uptimeNanos()
else SystemClock.uptimeMillis() * 1_000_000L
