package com.plauto.waveline.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.R
import com.plauto.waveline.data.DuplicateFinder
import com.plauto.waveline.data.Track

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesSheet(
    library: List<Track>,
    onDeleteSelected: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val groups = remember(library) { DuplicateFinder.find(library) }
    var selected by remember(groups) {
        mutableStateOf(groups.flatMap { it.recommendedRemovals }.toSet())
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WaveColors.Surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Text(
                str(R.string.duplicates_title),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))

            if (groups.isEmpty()) {
                Text(
                    str(R.string.duplicates_none),
                    color = WaveColors.TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                Text(
                    str(R.string.duplicates_subtitle, groups.size),
                    color = WaveColors.TextSecondary,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    groups.forEachIndexed { groupIdx, group ->
                        if (groupIdx > 0) {
                            item(key = "div-${group.key}") {
                                HorizontalDivider(
                                    color = Color.White.copy(alpha = 0.08f),
                                    modifier = Modifier.padding(vertical = 6.dp),
                                )
                            }
                        }
                        items(group.tracks, key = { it.id }) { track ->
                            val checked = track.id in selected
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selected = if (checked) selected - track.id else selected + track.id
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selected = if (it) selected + track.id else selected - track.id
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = WaveColors.Accent,
                                        uncheckedColor = WaveColors.TextSecondary,
                                    ),
                                )
                                CoverArt(track.coverPath, Modifier.size(44.dp), cornerDp = 6, targetPx = 120)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        track.title,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val detail = buildString {
                                        append(track.artist)
                                        if (track.album.isNotBlank()) {
                                            append(" \u00B7 ")
                                            append(track.album)
                                        }
                                        if (track.durationMs > 0) {
                                            append(" \u00B7 ")
                                            append(formatTime(track.durationMs))
                                        }
                                    }
                                    Text(
                                        detail,
                                        color = WaveColors.TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { onDeleteSelected(selected.toList()) },
                    enabled = selected.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = WaveColors.Accent),
                ) {
                    Text(str(R.string.duplicates_remove_count, selected.size), color = Color.White)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
