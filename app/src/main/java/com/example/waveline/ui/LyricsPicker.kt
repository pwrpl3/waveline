package com.example.waveline.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.waveline.data.LyricsMatch

/** The LRCLIB records that could be this song. [chosenId] is null while Waveline picks by itself. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsPickerSheet(
    picker: LyricsPickerUi,
    chosenId: Long?,
    onPick: (LyricsMatch) -> Unit,
    onAutomatic: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = WaveColors.Surface,
        contentColor = Color.White,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Text(
                "Choose lyrics",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Text(
                picker.track.title + " \u00B7 " + formatTime(picker.track.durationMs),
                color = WaveColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            LazyColumn {
                item(key = "automatic") {
                    MatchRow("Automatic", "Waveline picks the best match", chosenId == null, onAutomatic)
                }
                if (picker.loading) {
                    item(key = "loading") {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp))
                    }
                }
                picker.error?.let { message ->
                    item(key = "error") {
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                        )
                    }
                }
                if (!picker.loading && picker.error == null && picker.matches.isEmpty()) {
                    item(key = "none") {
                        EmptyHint("LRCLIB has nothing for this title and artist. Edit details on the song to correct them.")
                    }
                }
                items(picker.matches, key = { it.id }) { match ->
                    val kind = when {
                        match.synced != null -> "Synced"
                        match.plain != null -> "Plain"
                        else -> "Instrumental"
                    }
                    MatchRow(
                        title = match.title,
                        subtitle = "${match.artist} \u00B7 ${formatTime((match.durationSec * 1000).toLong())} \u00B7 $kind",
                        selected = match.id == chosenId,
                        onClick = { onPick(match) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MatchRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = WaveColors.TextSecondary, fontSize = 13.sp, maxLines = 2)
        }
        if (selected) Icon(Icons.Rounded.Check, contentDescription = "In use", tint = WaveColors.Accent)
    }
}
