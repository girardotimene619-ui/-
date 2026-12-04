package com.ryunome.metronome

import android.content.SharedPreferences

enum class Meter(val beats: Int, val unit: Int) {
    ONE(1, 4), TWO(2, 4), THREE(3, 4), FOUR(4, 4), FIVE(5, 4),
    SIX(6, 4), SEVEN(7, 4), SIX_EIGHT(6, 8), NINE_EIGHT(9, 8), TWELVE_EIGHT(12, 8);

    val label get() = "$beats/$unit"
    fun defaultAccents() = List(beats) { beat -> if (beat == 0) 3 else 1 }
}

enum class Subdivision(val label: String, val symbol: String, val perBeat: Int) {
    QUARTER("四分音符", "♩", 1), EIGHTH("八分音符", "♪", 2),
    TRIPLET("八分三连音", "♪₃", 3), SIXTEENTH("十六分音符", "♬", 4),
    THIRTY_SECOND("三十二分音符", "♬₈", 8)
}

enum class Tone(val label: String) { DIGITAL("电子"), WOOD("木鱼"), SOFT("柔和") }
enum class Orientation(val label: String) { AUTO("自动"), PORTRAIT("竖屏"), LANDSCAPE("横屏") }

data class Settings(
    val bpm: Int = 120,
    val meter: Meter = Meter.FOUR,
    val subdivision: Subdivision = Subdivision.QUARTER,
    val accents: List<Int> = meter.defaultAccents(),
    val volume: Int = 75,
    val tone: Tone = Tone.DIGITAL,
    val tapSound: Boolean = false,
    val tapFlash: Boolean = true,
    val vibration: Boolean = false,
    val tapWindow: Int = 8,
    val orientation: Orientation = Orientation.AUTO,
    val keepAwake: Boolean = true,
) {
    fun save(prefs: SharedPreferences) {
        prefs.edit().putInt("bpm", bpm).putString("meter", meter.name)
            .putString("subdivision", subdivision.name)
            .putString("accents", accents.joinToString(""))
            .putInt("volume", volume).putString("tone", tone.name)
            .putBoolean("tapSound", tapSound).putBoolean("tapFlash", tapFlash)
            .putBoolean("vibration", vibration).putInt("tapWindow", tapWindow)
            .putString("orientation", orientation.name).putBoolean("keepAwake", keepAwake)
            .apply()
    }

    companion object {
        const val MIN_BPM = 20
        const val MAX_BPM = 1200

        fun load(prefs: SharedPreferences): Settings {
            val meter = prefs.readEnum("meter", Meter.FOUR)
            val accents = prefs.getString("accents", null)
                ?.map { it.digitToIntOrNull() ?: -1 }
                ?.takeIf { it.size == meter.beats && it.all { level -> level in 0..3 } }
            return Settings(
                bpm = prefs.getInt("bpm", 120).coerceIn(MIN_BPM, MAX_BPM),
                meter = meter,
                subdivision = prefs.readEnum("subdivision", Subdivision.QUARTER),
                accents = accents ?: meter.defaultAccents(),
                volume = prefs.getInt("volume", 75).coerceIn(0, 100),
                tone = prefs.readEnum("tone", Tone.DIGITAL),
                tapSound = prefs.getBoolean("tapSound", false),
                tapFlash = prefs.getBoolean("tapFlash", true),
                vibration = prefs.getBoolean("vibration", false),
                tapWindow = prefs.getInt("tapWindow", 8).coerceIn(2, 32),
                orientation = prefs.readEnum("orientation", Orientation.AUTO),
                keepAwake = prefs.getBoolean("keepAwake", true),
            )
        }

        private inline fun <reified T : Enum<T>> SharedPreferences.readEnum(key: String, fallback: T): T =
            enumValues<T>().firstOrNull { it.name == getString(key, null) } ?: fallback
    }
}
