package com.ryunome.metronome

import android.content.Context
import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MultitouchTest {
    @Test fun sameTimestampDownsOnBothPadsAreCountedWhilePlaying() {
        runGestureTest { send, start ->
            send.chord(start, "L", "R")
            send.chord(start + 500, "L", "R")
            assertEquals("实时敲击速度，总计 240 BPM，左手 120 BPM，右手 120 BPM", send.rates())
        }
    }

    @Test fun bothPointersOnOnePadAreCountedAndMovesDoNotAddTaps() {
        runGestureTest { send, start ->
            send.chord(start, "L", "L")
            send.event(start + 500, start + 500, MotionEvent.ACTION_DOWN, "L")
            assertEquals("实时敲击速度，总计 240 BPM，左手 240 BPM，右手 -- BPM", send.rates())
            send.event(start + 500, start + 550, MotionEvent.ACTION_MOVE, "L")
            send.event(start + 500, start + 550, MotionEvent.ACTION_UP, "L")
            assertEquals("实时敲击速度，总计 240 BPM，左手 240 BPM，右手 -- BPM", send.rates())
        }
    }

    @Test fun rotationKeepsPlaybackAndTargetBpmAndSettingsSurviveRelaunch() {
        clearSettings()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var original: MainActivity
            scenario.onActivity {
                original = it
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            awaitLayout(scenario, landscape = false)
            scenario.onActivity {
                val input = TouchInput(it)
                input.find("提高 BPM").performClick()
                input.find("播放").performClick()
                input.find("暂停")
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            awaitLayout(scenario, landscape = true)
            scenario.onActivity {
                assertSame(original, it)
                val input = TouchInput(it)
                input.find("暂停")
                input.find("目标 BPM 121")
                val left = input.find("L ")
                val right = input.find("R ")
                assertEquals(left.top, right.top)
                assertTrue(kotlin.math.abs(left.width - right.width) <= 1)
                assertTrue(left.right < right.left)
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { TouchInput(it).find("目标 BPM 121") }
        }
    }

    private fun awaitLayout(scenario: ActivityScenario<MainActivity>, landscape: Boolean) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        do {
            var matches = false
            scenario.onActivity {
                val root = it.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                matches = root.width > 0 && root.height > 0 && (root.width > root.height) == landscape
            }
            if (matches) return
            Thread.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError("Orientation did not reach the requested layout (landscape=$landscape)")
    }

    private fun clearSettings() {
        InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("metronome", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun runGestureTest(block: (TouchInput, Long) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        clearSettings()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val input = TouchInput(activity)
                input.find("播放").performClick()
                input.find("暂停")
                block(input, SystemClock.uptimeMillis() - 600)
                input.find("暂停").performClick()
                input.find("播放")
                input.find("目标 BPM 120")
            }
        }
    }

    private class TouchInput(private val activity: MainActivity) {
        private val board = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup

        fun find(label: String): View = (0 until board.childCount)
            .map(board::getChildAt).first { it.contentDescription?.startsWith(label) == true }

        fun rates() = find("实时敲击速度").contentDescription.toString()

        fun chord(time: Long, first: String, second: String) {
            event(time, time, MotionEvent.ACTION_DOWN, first)
            event(time, time, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), first, second)
            event(time, time + 20, MotionEvent.ACTION_MOVE, first, second)
            event(time, time + 30, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), first, second)
            event(time, time + 30, MotionEvent.ACTION_UP, first)
        }

        fun event(start: Long, time: Long, action: Int, vararg pads: String) {
            val props = Array(pads.size) { index ->
                MotionEvent.PointerProperties().apply {
                    id = index
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                }
            }
            val coords = Array(pads.size) { index ->
                val pad = find(pads[index])
                val location = IntArray(2).also(pad::getLocationInWindow)
                check(pad.width > 0)
                MotionEvent.PointerCoords().apply {
                    x = location[0] + pad.width * if (index == 0) .43f else .57f
                    y = location[1] + pad.height / 2f
                    pressure = 1f
                    size = 1f
                }
            }
            val event = MotionEvent.obtain(start, time, action, pads.size, props, coords,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try {
                activity.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
    }
}
