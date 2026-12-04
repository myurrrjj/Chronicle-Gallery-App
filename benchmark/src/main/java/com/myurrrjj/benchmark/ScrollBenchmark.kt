package com.myurrrjj.benchmark

import android.os.Build
import android.os.SystemClock
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.MemoryUsageMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TARGET_PACKAGE = "com.myurrrjj.chronicle.testRelease"
private const val MODE_SWITCH_ACTION = "com.myurrrjj.chronicle.benchmark.CHANGE_VIEW_MODE"

private const val FIND_TIMEOUT_MS = 5_000L
private const val SWIPE_STEPS = 20
private const val FLING_STEPS = 4
private const val FLING_CHAIN_DELAY_MS = 60L

private const val MODE_TIMEOUT_MS = 30_000L
private const val MODE_STABLE_MS = 1_200L
private const val MODE_POLL_MS = 100L

private const val IDLE_TIMEOUT_MS = 1_000L

private fun MacrobenchmarkScope.grantMediaPermissions() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        device.executeShellCommand(
            "pm grant $packageName android.permission.READ_MEDIA_IMAGES"
        )
        device.executeShellCommand(
            "pm grant $packageName android.permission.READ_MEDIA_VIDEO"
        )
    } else {
        device.executeShellCommand(
            "pm grant $packageName android.permission.READ_EXTERNAL_STORAGE"
        )
    }
}

private fun MacrobenchmarkScope.waitForUi() {
    device.waitForIdle(IDLE_TIMEOUT_MS)
}

private fun MacrobenchmarkScope.galleryNode(): UiObject2 = checkNotNull(
    device.wait(
        Until.findObject(By.pkg(TARGET_PACKAGE)), FIND_TIMEOUT_MS
    )
) {
    "No accessibility node found for $TARGET_PACKAGE within ${FIND_TIMEOUT_MS}ms"
}

private fun MacrobenchmarkScope.waitForSettledMode(mode: String) {
    val selector = By.res("gallery_grid_$mode")
    val deadline = SystemClock.elapsedRealtime() + MODE_TIMEOUT_MS
    var stableSince: Long? = null

    while (SystemClock.elapsedRealtime() < deadline) {
        val ready = device.hasObject(selector)
        val now = SystemClock.elapsedRealtime()

        if (ready) {
            val start = stableSince ?: now.also { stableSince = it }
            if (now - start >= MODE_STABLE_MS && now < deadline) return
        } else {
            stableSince = null
        }

        SystemClock.sleep(MODE_POLL_MS)
    }

    val visibleModes = listOf("DAY", "MONTH", "YEAR").flatMap {
        listOf(
            "gallery_grid_$it",
            "gallery_grid_${it}_busy"
        )
    }.filter { device.hasObject(By.res(it)) }

    throw AssertionError(
        "$mode grid did not settle within ${MODE_TIMEOUT_MS}ms. Visible: $visibleModes"
    )
}

private fun MacrobenchmarkScope.launchGallery(
    mode: String, pipeline: String = "native"
) {
    startActivityAndWait {
        it.putExtra("gallery_view_mode", mode)
        it.putExtra("thumbnail_pipeline", pipeline)
    }

    waitForSettledMode(mode)
}

private fun MacrobenchmarkScope.switchMode(
    from: String, to: String
) {
    waitForSettledMode(from)

    device.executeShellCommand(
        "am broadcast --receiver-foreground -a $MODE_SWITCH_ACTION " + "-p $TARGET_PACKAGE --es gallery_view_mode $to"
    )

    waitForSettledMode(to)
}

private fun MacrobenchmarkScope.scrollVerticalCycle(
    upSwipes: Int, downSwipes: Int
) {
    galleryNode()

    val centerX = device.displayWidth / 2
    val bottomY = (device.displayHeight * 0.78f).toInt()
    val topY = (device.displayHeight * 0.25f).toInt()

    repeat(upSwipes) {
        device.swipe(
            centerX, bottomY, centerX, topY, SWIPE_STEPS
        )

        waitForUi()
    }

    repeat(downSwipes) {
        device.swipe(
            centerX, topY, centerX, bottomY, SWIPE_STEPS
        )

        waitForUi()
    }
}

private fun MacrobenchmarkScope.sustainedFling(
    up: Boolean, bursts: Int
) {
    galleryNode()

    val centerX = device.displayWidth / 2

    val startY = if (up) {
        (device.displayHeight * 0.78f).toInt()
    } else {
        (device.displayHeight * 0.22f).toInt()
    }

    val endY = if (up) {
        (device.displayHeight * 0.22f).toInt()
    } else {
        (device.displayHeight * 0.78f).toInt()
    }

    repeat(bursts) {
        device.swipe(
            centerX, startY, centerX, endY, FLING_STEPS
        )

        SystemClock.sleep(FLING_CHAIN_DELAY_MS)
    }

    device.waitForIdle(2_000L)
}

@RunWith(AndroidJUnit4::class)
class GalleryCombinedPerformanceBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun scrollAndSwitchFullJourney() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(
            FrameTimingMetric(), MemoryUsageMetric(
                mode = MemoryUsageMetric.Mode.Max
            )
        ),
        compilationMode = CompilationMode.Partial(),
        startupMode = null,
        iterations = 5,
        setupBlock = {
            killProcess()
            pressHome()
            grantMediaPermissions()
            launchGallery("DAY")
        }) {
        scrollVerticalCycle(3, 3)
        switchMode("DAY", "MONTH")
        switchMode("MONTH", "YEAR")
        scrollVerticalCycle(2, 2)
        switchMode("YEAR", "MONTH")
        switchMode("MONTH", "DAY")
    }

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun scrollMonthOnly() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(
            FrameTimingMetric(), MemoryUsageMetric(
                mode = MemoryUsageMetric.Mode.Max
            )
        ),
        compilationMode = CompilationMode.Partial(),
        startupMode = null,
        iterations = 5,
        setupBlock = {
            killProcess()
            pressHome()
            grantMediaPermissions()
            launchGallery("MONTH")
        }) {
        scrollVerticalCycle(4, 4)
    }

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun scrollYearCold() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(
            FrameTimingMetric(), MemoryUsageMetric(
                mode = MemoryUsageMetric.Mode.Max
            )
        ),
        compilationMode = CompilationMode.Partial(),
        startupMode = null,
        iterations = 5,
        setupBlock = {
            killProcess()
            pressHome()
            grantMediaPermissions()
            launchGallery("YEAR")
        }) {
        scrollVerticalCycle(
            upSwipes = 5, downSwipes = 5
        )
    }

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun scrollYearAfterDay() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(
            FrameTimingMetric(), MemoryUsageMetric(
                mode = MemoryUsageMetric.Mode.Max
            )
        ),
        compilationMode = CompilationMode.Partial(),
        startupMode = null,
        iterations = 5,
        setupBlock = {
            killProcess()
            pressHome()
            grantMediaPermissions()
            launchGallery("DAY")
            scrollVerticalCycle(3, 3)
            switchMode("DAY", "MONTH")
            switchMode("MONTH", "YEAR")
        }) {
        scrollVerticalCycle(5, 5)
    }

    @Test
    fun sustainedFlingYearUp() = benchmarkGrid(
        mode = "YEAR", pipeline = "native"
    )

    @Test
    fun sustainedFlingYearRawUp() = benchmarkGrid(
        mode = "YEAR", pipeline = "raw"
    )

    @Test
    fun sustainedFlingMonthUp() = benchmarkGrid(
        mode = "MONTH", pipeline = "native"
    )

    @Test
    fun sustainedFlingMonthRawUp() = benchmarkGrid(
        mode = "MONTH", pipeline = "raw"
    )

    @Test
    fun viewModeTransitions() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(),
        startupMode = null,
        iterations = 5,
        setupBlock = {
            killProcess()
            pressHome()
            grantMediaPermissions()
            launchGallery("DAY")
        }) {
        switchMode("DAY", "MONTH")
        switchMode("MONTH", "YEAR")
        switchMode("YEAR", "MONTH")
        switchMode("MONTH", "DAY")
    }

    @OptIn(ExperimentalMetricApi::class)
    private fun benchmarkGrid(
        mode: String, pipeline: String
    ) {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(
                FrameTimingMetric(), MemoryUsageMetric(
                    mode = MemoryUsageMetric.Mode.Max
                )
            ),
            compilationMode = CompilationMode.Partial(),
            startupMode = null,
            iterations = 5,
            setupBlock = {
                killProcess()
                pressHome()
                grantMediaPermissions()

                launchGallery(
                    mode = mode, pipeline = pipeline
                )
            }) {
            sustainedFling(
                up = true, bursts = 8
            )

            sustainedFling(
                up = false, bursts = 8
            )
        }
    }


    @Test
    fun detailTransitionsDay() = benchmarkDetailTransitions("DAY")

    @Test
    fun detailTransitionsMonth() = benchmarkDetailTransitions("MONTH")

    @Test
    fun detailTransitionsYear() = benchmarkDetailTransitions("YEAR")

    @OptIn(ExperimentalMetricApi::class)
    private fun benchmarkDetailTransitions(mode: String) {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(
                FrameTimingMetric(), MemoryUsageMetric(
                    mode = MemoryUsageMetric.Mode.Max
                )
            ),
            compilationMode = CompilationMode.Partial(),
            startupMode = null,
            iterations = 5,
            setupBlock = {
                killProcess()
                pressHome()
                grantMediaPermissions()

                launchGallery(
                    mode = mode, pipeline = "raw"
                )
            }) {
            repeat(3) {
                val photo = checkNotNull(
                    device.wait(
                        Until.findObject(
                            By.res("gallery_photo")
                        ), FIND_TIMEOUT_MS
                    )
                )

                photo.click()

                check(
                    device.wait(
                        Until.hasObject(
                            By.res("gallery_detail_ready")
                        ), 10_000L
                    )
                ) {
                    "Detail image failed to load"
                }

                device.pressBack()

                waitForSettledMode(mode)
            }
        }
    }
}