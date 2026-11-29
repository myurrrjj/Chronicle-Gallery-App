
package com.myurrrjj.chronicle

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.myurrrjj.chronicle.core.util.YearThumbnailExperiment
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import com.myurrrjj.chronicle.presentation.navigation.GalleryNavGraph
import com.yourname.gallery.core.presentation.theme.JetpackComposeGalleryAppTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Provider

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var mediaRepositoryProvider: Provider<MediaRepository>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                Color.TRANSPARENT,
                Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                lightScrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT
            )
        )

        val experimentMode = if (packageName.endsWith(".testRelease")) {
            intent.getStringExtra("year_thumbnail_mode")
        } else {
            null
        }

        val benchmarkViewMode = if (packageName.endsWith(".testRelease")) {
            GalleryViewMode.entries.firstOrNull {
                it.name == intent.getStringExtra("gallery_view_mode")
            }
        } else {
            null
        }

        YearThumbnailExperiment.configure(
            context = this,
            enabled = experimentMode in setOf(
                "read",
                "read_raw",
                "read_raw_subset",
                "read_ram"
            ),
            viewMode = benchmarkViewMode,
            raw = experimentMode in setOf(
                "read_raw",
                "read_raw_subset",
                "read_ram",
                "prepare_raw_subset"
            ),
            subset = experimentMode in setOf(
                "read_raw_subset",
                "read_ram",
                "prepare_raw_subset"
            ),
            ram = experimentMode == "read_ram"
        )

        if (experimentMode in setOf(
                "prepare",
                "prepare_raw",
                "prepare_raw_subset"
            )
        ) {
            prepareYearCache(raw = experimentMode != "prepare")
            return
        }

        setContent {
            JetpackComposeGalleryAppTheme {
                GalleryNavGraph()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun prepareYearCache(raw: Boolean = false) {
        var status by mutableStateOf("Preparing Year thumbnails...")

        setContent {
            JetpackComposeGalleryAppTheme {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = status,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
        }

        lifecycleScope.launch {
            try {
                val media = YearThumbnailExperiment.limitMedia(
                    mediaRepositoryProvider.get()
                        .getAllMedia(forceRefresh = true)
                        .first()
                )

                val start = SystemClock.elapsedRealtime()

                val bytes = YearThumbnailExperiment.prepare(
                    context = applicationContext,
                    media = media,
                    raw = raw
                )

                val elapsed = SystemClock.elapsedRealtime() - start

                Log.i(
                    "YearThumbExperiment",
                    "Generated ${media.size} thumbnails, " +
                            "$bytes bytes, ${elapsed}ms"
                )

                status = "YEAR CACHE READY"

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("YearThumbExperiment", "Preparation failed", e)
                status = "YEAR CACHE ERROR: ${e.message}"
            }
        }
    }
}
