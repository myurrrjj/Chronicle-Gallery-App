package com.myurrrjj.chronicle.presentation.settings.indexing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.presentation.settings.SettingsBadge
import com.myurrrjj.chronicle.presentation.settings.SettingsGroupTitle
import com.myurrrjj.chronicle.presentation.settings.settingsRowShape

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IndexingHowItWorksSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                IndexingSheetHeader(
                    icon = Icons.Rounded.Info,
                    title = "How indexing works",
                    description = "Chronicle reads your photos and videos on this phone so it can group people and answer Smart Search. Nothing leaves the device."
                )
                SettingsGroupTitle("In the background")
                InfoBlock(
                    first = true,
                    icon = Icons.Rounded.Schedule,
                    title = "It runs by itself",
                    text = "A few times a day, in short bursts. While the screen is on it works gently on photos; when the screen is off it runs faster and also reads videos."
                )
                InfoBlock(
                    last = true,
                    icon = Icons.Rounded.BatterySaver,
                    title = "It stays out of your way",
                    text = "It pauses while you scroll or search, when the phone gets warm, and while another indexing job is running."
                )
                Spacer(Modifier.height(14.dp))
                SettingsGroupTitle("Controls & storage")
                InfoBlock(
                    first = true,
                    icon = Icons.Rounded.Tune,
                    title = "Your three switches",
                    text = "Pause when battery is low and Pause when storage is low stop the work until the phone is ready. Boost while charging runs the fast profile while plugged in, even if the screen is on."
                )
                InfoBlock(
                    icon = Icons.Rounded.Bolt,
                    title = "Super Boost",
                    text = "Runs everything at full speed right now. It uses every CPU core and the GPU, keeps the screen awake, and stops the moment you leave Chronicle."
                )
                InfoBlock(
                    last = true,
                    icon = Icons.Rounded.Lock,
                    title = "What it costs",
                    text = "Nothing is uploaded. About 388 MB once for Smart Search, plus a few kilobytes for face thumbnails. Each burst continues from where the last one stopped."
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                shapes = ButtonDefaults.shapes()
            ) { Text("Got it", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
internal fun IndexingSheetHeader(icon: ImageVector, title: String, description: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsBadge(icon)
            Text(
                text = title,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun InfoBlock(
    icon: ImageVector,
    title: String,
    text: String,
    first: Boolean = false,
    last: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                settingsRowShape(first, last)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}