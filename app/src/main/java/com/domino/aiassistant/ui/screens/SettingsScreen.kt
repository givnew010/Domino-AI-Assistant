package com.domino.aiassistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.engine.AssistantSettings
import com.domino.aiassistant.engine.DrawRule
import com.domino.aiassistant.engine.OverlaySize
import com.domino.aiassistant.engine.ThemeMode
import com.domino.aiassistant.ui.components.FloatingOverlayPreviewCard
import com.domino.aiassistant.ui.localization.LocalAppStrings
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AssistantSettings,
    onPlayerCountChange: (Int) -> Unit,
    onInitialTilesChange: (Int) -> Unit,
    onDrawRuleChange: (DrawRule) -> Unit,
    onSimulationCountChange: (Int) -> Unit,
    onFrameRefreshChange: (Long) -> Unit,
    onConfidenceThresholdChange: (Float) -> Unit,
    onOverlaySizeChange: (OverlaySize) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = strings.settingsScreenTitle,
                    style = MaterialTheme.typography.headlineMedium
                )

                // Section 1: Game Rules
                SettingsSectionCard(title = strings.gameRulesSection) {
                    Text(
                        text = "${strings.playerCountLabel}: ${settings.playerCount}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 3, 4).forEach { count ->
                            FilterChip(
                                selected = settings.playerCount == count,
                                onClick = { onPlayerCountChange(count) },
                                label = { Text("$count") },
                                modifier = Modifier.testTag("player_count_$count")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${strings.initialTilesLabel}: ${settings.initialTilesPerPlayer}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = strings.initialTilesHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (5..9).forEach { count ->
                            FilterChip(
                                selected = settings.initialTilesPerPlayer == count,
                                onClick = { onInitialTilesChange(count) },
                                label = { Text("$count") },
                                modifier = Modifier.testTag("initial_tiles_$count")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = strings.drawRuleLabel,
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.drawRule == DrawRule.DRAW_UNTIL_PLAYABLE,
                            onClick = { onDrawRuleChange(DrawRule.DRAW_UNTIL_PLAYABLE) },
                            label = { Text(strings.drawUntilPlayable) },
                            modifier = Modifier.testTag("draw_rule_until_playable")
                        )
                        FilterChip(
                            selected = settings.drawRule == DrawRule.DRAW_ONE,
                            onClick = { onDrawRuleChange(DrawRule.DRAW_ONE) },
                            label = { Text(strings.drawOne) },
                            modifier = Modifier.testTag("draw_rule_one")
                        )
                        FilterChip(
                            selected = settings.drawRule == DrawRule.BLOCK_NO_DRAW,
                            onClick = { onDrawRuleChange(DrawRule.BLOCK_NO_DRAW) },
                            label = { Text(strings.blockNoDraw) },
                            modifier = Modifier.testTag("draw_rule_block")
                        )
                    }
                }

                // Section 2: AI & Capture Tuning
                SettingsSectionCard(title = strings.aiCaptureSection) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(strings.simulationCountLabel, style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${settings.simulationCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.simulationCount.toFloat(),
                        onValueChange = { onSimulationCountChange((it / 100f).roundToInt() * 100) },
                        valueRange = 100f..2000f,
                        steps = 18,
                        modifier = Modifier.testTag("simulation_count_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(strings.frameRefreshLabel, style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${settings.frameRefreshIntervalMs} ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.frameRefreshIntervalMs.toFloat(),
                        onValueChange = {
                            onFrameRefreshChange(((it / 50f).roundToInt() * 50L).coerceIn(250L, 2000L))
                        },
                        valueRange = 250f..2000f,
                        modifier = Modifier.testTag("frame_refresh_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(strings.confidenceThresholdLabel, style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${(settings.recognitionConfidenceThreshold * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = settings.recognitionConfidenceThreshold,
                        onValueChange = {
                            val snapped = ((it * 20f).roundToInt() / 20f).coerceIn(0.50f, 0.95f)
                            onConfidenceThresholdChange(snapped)
                        },
                        valueRange = 0.50f..0.95f,
                        modifier = Modifier.testTag("confidence_threshold_slider")
                    )
                }

                // Section 3: Floating Window & Appearance
                SettingsSectionCard(title = strings.overlayAppearanceSection) {
                    Text(strings.overlaySizeLabel, style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.overlaySize == OverlaySize.COMPACT,
                            onClick = { onOverlaySizeChange(OverlaySize.COMPACT) },
                            label = { Text(strings.sizeCompact) },
                            modifier = Modifier.testTag("overlay_size_compact")
                        )
                        FilterChip(
                            selected = settings.overlaySize == OverlaySize.MEDIUM,
                            onClick = { onOverlaySizeChange(OverlaySize.MEDIUM) },
                            label = { Text(strings.sizeMedium) },
                            modifier = Modifier.testTag("overlay_size_medium")
                        )
                        FilterChip(
                            selected = settings.overlaySize == OverlaySize.EXPANDED,
                            onClick = { onOverlaySizeChange(OverlaySize.EXPANDED) },
                            label = { Text(strings.sizeExpanded) },
                            modifier = Modifier.testTag("overlay_size_expanded")
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = strings.floatingPreviewTitle,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = strings.floatingPreviewSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FloatingOverlayPreviewCard(
                        overlaySize = settings.overlaySize,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(strings.languageLabel, style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.language == AppLanguage.AR,
                            onClick = { onLanguageChange(AppLanguage.AR) },
                            label = { Text("العربية (RTL)") },
                            modifier = Modifier.testTag("language_ar_chip")
                        )
                        FilterChip(
                            selected = settings.language == AppLanguage.EN,
                            onClick = { onLanguageChange(AppLanguage.EN) },
                            label = { Text("English (LTR)") },
                            modifier = Modifier.testTag("language_en_chip")
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(strings.themeLabel, style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.SYSTEM,
                            onClick = { onThemeModeChange(ThemeMode.SYSTEM) },
                            label = { Text(strings.themeSystem) },
                            modifier = Modifier.testTag("theme_system_chip")
                        )
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.LIGHT,
                            onClick = { onThemeModeChange(ThemeMode.LIGHT) },
                            label = { Text(strings.themeLight) },
                            modifier = Modifier.testTag("theme_light_chip")
                        )
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.DARK,
                            onClick = { onThemeModeChange(ThemeMode.DARK) },
                            label = { Text(strings.themeDark) },
                            modifier = Modifier.testTag("theme_dark_chip")
                        )
                    }
                }

                OutlinedButton(
                    onClick = onResetDefaults,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("reset_settings_button")
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = strings.resetDefaults)
                    androidx.compose.foundation.layout.Spacer(
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Text(strings.resetDefaults)
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}
