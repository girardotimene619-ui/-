package com.ryunome.metronome

enum class Hand { LEFT, RIGHT }

data class TapRates(val total: Double?, val left: Double?, val right: Double?)

class TapTempo(window: Int = 8) {
    var windowSize = window.coerceIn(2, 32)
        set(value) { field = value.coerceIn(2, 32) }

    private val total = Stream()
    private val left = Stream()
    private val right = Stream()

    fun record(hand: Hand, timeNanos: Long) {
        total.record(timeNanos)
        (if (hand == Hand.LEFT) left else right).record(timeNanos)
    }

    fun rates(nowNanos: Long) = TapRates(
        total.rate(nowNanos, windowSize),
        left.rate(nowNanos, windowSize),
        right.rate(nowNanos, windowSize),
    )

    private class Stream {
        private data class TapGroup(val time: Long, var count: Int = 1)

        private val groups = ArrayDeque<TapGroup>()

        fun record(time: Long) {
            expire(time)
            val previous = groups.lastOrNull()
            if (previous != null && time <= previous.time) {
                previous.count++
                return
            }
            groups.addLast(TapGroup(time))
            if (groups.size > 33) groups.removeFirst()
        }

        fun rate(now: Long, window: Int): Double? {
            expire(now)
            var samples = 0
            var duration = 0.0
            // A simultaneous group contributes its full tap count across the
            // next positive span. Split that span evenly when the window ends inside it.
            for (index in groups.lastIndex - 1 downTo 0) {
                val group = groups[index]
                val used = minOf(window - samples, group.count)
                duration += (groups[index + 1].time - group.time) * (used.toDouble() / group.count)
                samples += used
                if (samples == window) break
            }
            return if (samples == 0) null else 60_000_000_000.0 * samples / duration
        }

        private fun expire(now: Long) {
            val last = groups.lastOrNull() ?: return
            if (now - last.time >= 3_500_000_000L) groups.clear()
        }
    }
}
