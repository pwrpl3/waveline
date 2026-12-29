package com.plauto.waveline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plauto.waveline.R
import com.plauto.waveline.data.EqPreset
import com.plauto.waveline.data.EqualizerSettings
import kotlin.math.roundToInt

@Composable
fun eqPresetLabel(preset: EqPreset): String = when (preset) {
    EqPreset.FLAT -> str(R.string.eq_preset_flat)
    EqPreset.BASS_BOOST -> str(R.string.eq_preset_bass)
    EqPreset.ROCK -> str(R.string.eq_preset_rock)
    EqPreset.POP -> str(R.string.eq_preset_pop)
    EqPreset.VOCAL -> str(R.string.eq_preset_vocal)
    EqPreset.CUSTOM -> str(R.string.eq_preset_custom)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(
    eq: EqualizerSettings,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onChangeBand: (index: Int, db: Int) -> Unit,
    onChangeBassBoost: (Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val bands = eq.normalizedBands()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WaveColors.Surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    str(R.string.eq_title),
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onReset, enabled = eq.enabled) {
                        Text(str(R.string.eq_reset), color = if (eq.enabled) WaveColors.Accent else WaveColors.TextSecondary)
                    }
                    Switch(
                        checked = eq.enabled,
                        onCheckedChange = onToggleEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = WaveColors.Accent,
                            uncheckedThumbColor = WaveColors.TextSecondary,
                            uncheckedTrackColor = WaveColors.SurfaceHigh,
                        ),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Preset chips
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .alpha(if (eq.enabled) 1f else 0.45f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EqPreset.entries.forEach { preset ->
                    val selected = eq.preset == preset
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) WaveColors.Accent else WaveColors.SurfaceHigh)
                            .clickable(enabled = eq.enabled) { onSelectPreset(preset) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            eqPresetLabel(preset),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // 5-band sliders
            Column(Modifier.fillMaxWidth().alpha(if (eq.enabled) 1f else 0.45f)) {
                EqualizerSettings.BAND_LABELS.forEachIndexed { idx, label ->
                    val value = bands[idx]
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            color = WaveColors.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.width(56.dp),
                        )
                        Slider(
                            value = value.toFloat(),
                            onValueChange = { onChangeBand(idx, it.roundToInt()) },
                            valueRange = EqualizerSettings.MIN_DB.toFloat()..EqualizerSettings.MAX_DB.toFloat(),
                            steps = EqualizerSettings.MAX_DB - EqualizerSettings.MIN_DB - 1,
                            enabled = eq.enabled,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = WaveColors.Accent,
                                activeTrackColor = WaveColors.Accent,
                                inactiveTrackColor = WaveColors.SurfaceHigh,
                            ),
                        )
                        Text(
                            if (value > 0) "+$value dB" else "$value dB",
                            color = if (value == 0) WaveColors.TextSecondary else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(52.dp),
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = Color.White.copy(alpha = 0.08f),
                )

                // Bass Boost slider
                val bassPercent = ((eq.bassBoost / EqualizerSettings.MAX_BASS.toFloat()) * 100f).roundToInt()
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        str(R.string.eq_bass_boost),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(96.dp),
                    )
                    Slider(
                        value = eq.bassBoost.toFloat(),
                        onValueChange = { onChangeBassBoost(it.roundToInt()) },
                        valueRange = 0f..EqualizerSettings.MAX_BASS.toFloat(),
                        enabled = eq.enabled,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = WaveColors.Accent,
                            activeTrackColor = WaveColors.Accent,
                            inactiveTrackColor = WaveColors.SurfaceHigh,
                        ),
                    )
                    Text(
                        "$bassPercent%",
                        color = if (bassPercent == 0) WaveColors.TextSecondary else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(44.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
