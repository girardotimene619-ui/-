package com.ryunome.metronome

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class MetronomeAudio(initial: Settings, private val onFailure: () -> Unit) {
    @Volatile var settings = initial
    @Volatile private var active: Session? = null
    private val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "Metronome PCM") }
    private val mainHandler = Handler(Looper.getMainLooper())

    private data class Marker(val frame: Long, val beat: Int, val meter: Meter)
    private class Session {
        @Volatile var head: Long = 0
        val markers = ConcurrentLinkedQueue<Marker>()
        var audible: Marker? = null
    }

    val playing get() = active != null

    fun start() {
        if (playing) return
        val session = Session()
        active = session
        executor.execute {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                render(session)
            } catch (_: Exception) {
                mainHandler.post { if (active === session) onFailure() }
            }
        }
    }

    fun stop() { active = null }

    fun close() {
        stop()
        executor.shutdown()
    }

    fun currentBeat(meter: Meter): Int {
        val session = active ?: return -1
        while (true) {
            val next = session.markers.peek() ?: break
            if (next.frame > session.head) break
            session.audible = session.markers.poll()
        }
        return session.audible?.takeIf { it.meter == meter }?.beat ?: -1
    }

    private fun render(session: Session) {
        if (active !== session) return
        val sampleRate = AudioTrack.getNativeOutputSampleRate(android.media.AudioManager.STREAM_MUSIC)
            .takeIf { it in 32_000..192_000 } ?: 48_000
        val channel = AudioFormat.CHANNEL_OUT_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBytes = AudioTrack.getMinBufferSize(sampleRate, channel, encoding)
        check(minBytes > 0)
        val chunk = ShortArray(sampleRate / 200)
        val clicks = makeClicks(sampleRate)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(encoding)
                .setSampleRate(sampleRate).setChannelMask(channel).build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(maxOf(minBytes, chunk.size * 4))
            .build()
        try {
            check(track.state == AudioTrack.STATE_INITIALIZED)
            var frame = 0L
            var phase = 1.0
            var pulse = 0
            var clip = FloatArray(0)
            var clipIndex = 0
            var meter = settings.meter
            var division = settings.subdivision
            track.play()
            while (active === session) {
                val config = settings
                if (meter != config.meter || division != config.subdivision) {
                    meter = config.meter
                    division = config.subdivision
                    pulse = 0
                    phase = 1.0
                }
                val step = config.bpm * division.perBeat / (60.0 * sampleRate)
                val gain = config.volume * (32767f / 100)
                for (index in chunk.indices) {
                    if (phase >= 1) {
                        phase -= 1
                        val beat = pulse / division.perBeat
                        val mainBeat = pulse % division.perBeat == 0
                        val accent = config.accents[beat]
                        if (mainBeat) {
                            session.markers.add(Marker(frame, beat, meter))
                        }
                        val click = when {
                            accent == 0 -> 0
                            mainBeat -> accent + 1
                            else -> 1
                        }
                        clip = clicks[config.tone.ordinal][click]
                        clipIndex = 0
                        pulse = (pulse + 1) % (meter.beats * division.perBeat)
                    }
                    chunk[index] = if (clipIndex < clip.size) (clip[clipIndex++] * gain).toInt().toShort() else 0
                    phase += step
                    frame++
                }
                var written = 0
                while (written < chunk.size && active === session) {
                    val count = track.write(chunk, written, chunk.size - written, AudioTrack.WRITE_BLOCKING)
                    check(count > 0)
                    written += count
                }
                val head = track.playbackHeadPosition.toLong() and 0xffffffffL
                // The playback head is an unsigned 32-bit frame counter.
                val previous = session.head
                session.head = (previous and -0x100000000L) + head +
                    if (head < (previous and 0xffffffffL)) 0x100000000L else 0
            }
        } finally {
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                track.pause()
                track.flush()
            }
            track.release()
        }
    }

    private fun makeClicks(rate: Int): List<List<FloatArray>> = Tone.entries.map { tone ->
        val base = when (tone) {
            Tone.DIGITAL -> 1100.0
            Tone.WOOD -> 780.0
            Tone.SOFT -> 540.0
        }
        val lengths = doubleArrayOf(0.0, 0.005, 0.012, 0.015, 0.018)
        val pitch = doubleArrayOf(0.0, 0.78, 1.0, 1.36, 1.78)
        val amplitudes = doubleArrayOf(0.0, 0.22, 0.43, 0.63, 0.86)
        lengths.indices.map { level ->
            val length = (rate * lengths[level]).toInt()
            FloatArray(length) { index ->
                val time = index.toDouble() / rate
                val progress = index.toDouble() / length
                val angle = 2 * PI * time * base * pitch[level]
                val wave = when (tone) {
                    Tone.DIGITAL -> 0.79 * sin(angle) + 0.21 * sin(angle * 2.08)
                    Tone.WOOD -> 0.64 * sin(angle) + 0.36 * sin(angle * 2.76) * exp(-11 * progress)
                    Tone.SOFT -> sin(angle)
                }
                val envelope = (time * 4400).coerceAtMost(1.0) * exp(-4.2 * progress) * (1 - progress)
                (amplitudes[level] * wave * envelope).toFloat()
            }
        }
    }
}
