package com.domino.aiassistant.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.domino.aiassistant.engine.DominoMove
import com.domino.aiassistant.engine.DrawRule
import com.domino.aiassistant.engine.PlaySide
import com.domino.aiassistant.engine.SessionStatus
import com.domino.aiassistant.strategy.StrategyExplanationFormatter
import com.domino.aiassistant.strategy.StrategyRecommendation
import com.domino.aiassistant.ui.components.DominoTileCanvas
import com.domino.aiassistant.ui.components.MetricStatTile
import com.domino.aiassistant.ui.localization.LocalAppStrings
import com.domino.aiassistant.ui.theme.StatusSuccessColor
import com.domino.aiassistant.ui.theme.StatusWarningColor
import com.domino.aiassistant.ui.viewmodel.MainUiState
import com.domino.aiassistant.vision.DetectedDominoTile
import com.domino.aiassistant.vision.ManualTileCorrection
import com.domino.aiassistant.vision.TileOrientation
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameAnalysisScreen(
    uiState: MainUiState,
    onAnalyzeScreenshot: (android.net.Uri) -> Unit,
    onCorrectTile: (ManualTileCorrection) -> Unit,
    onAdjustOpponentCount: (Int) -> Unit = {},
    onResetRound: () -> Unit = {},
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val vision = uiState.visionState
    val threshold = uiState.settings.recognitionConfidenceThreshold

    var editingTile by remember { mutableStateOf<DetectedDominoTile?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAnalyzeScreenshot(uri)
        }
    }

    val gameState = uiState.gameState
    val playableMoves = uiState.playableMoves
    val leftOpenEnd = gameState?.leftOpenEnd ?: vision?.leftOpenEnd ?: uiState.latestAnalysis?.leftOpenEnd
    val rightOpenEnd = gameState?.rightOpenEnd ?: vision?.rightOpenEnd ?: uiState.latestAnalysis?.rightOpenEnd
    val handTiles = vision?.handTiles ?: emptyList()
    val boardTiles = vision?.boardTiles ?: emptyList()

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.analysisScreenTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    if (vision != null) {
                        TextButton(
                            onClick = onResetRound,
                            modifier = Modifier.testTag("reset_round_button")
                        ) {
                            Text(strings.resetRoundAction)
                        }
                    }
                }

                // Zero-permission Photo Picker for testing Vision + Game Engine on real WePlay screenshots
                Button(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("analyze_screenshot_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = strings.analyzeScreenshotAction)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.analyzeScreenshotAction)
                }

                // Open Ends & Tile Count Telemetry Grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricStatTile(
                        title = strings.leftOpenEnd,
                        value = leftOpenEnd?.toString() ?: "—",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricStatTile(
                        title = strings.rightOpenEnd,
                        value = rightOpenEnd?.toString() ?: "—",
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricStatTile(
                        title = strings.playerTilesCount,
                        value = if (gameState != null) "${gameState.playerHand.size} (${gameState.playerPoints}p)"
                        else if (vision != null) handTiles.size.toString() else "—",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricStatTile(
                        title = strings.boardTilesTitle,
                        value = if (gameState != null) gameState.boardTiles.size.toString()
                        else if (vision != null) boardTiles.size.toString() else "—",
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (gameState != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricStatTile(
                            title = strings.opponentTilesCount,
                            value = gameState.opponentTileCount.toString(),
                            accentColor = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f)
                        )
                        MetricStatTile(
                            title = strings.marketTilesCount,
                            value = gameState.marketTileCount.toString(),
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Single-snapshot opponent tile calibrator
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.adjustOpponentTilesHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalIconButton(
                                    onClick = { onAdjustOpponentCount(-1) },
                                    enabled = gameState.opponentTileCount > 0,
                                    modifier = Modifier.size(48.dp).testTag("opponent_count_minus")
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "-")
                                }
                                Text(
                                    text = "${gameState.opponentTileCount}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                FilledTonalIconButton(
                                    onClick = { onAdjustOpponentCount(1) },
                                    enabled = gameState.opponentTileCount < gameState.unknownTiles.size,
                                    modifier = Modifier.size(48.dp).testTag("opponent_count_plus")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "+")
                                }
                            }
                        }
                    }

                    if (gameState.status != SessionStatus.ACTIVE) {
                        val endTitle = when (gameState.status) {
                            SessionStatus.WON -> strings.roundEndedWon
                            SessionStatus.LOST -> strings.roundEndedLost
                            else -> strings.roundEndedDraw
                        }
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            modifier = Modifier.testTag("game_end_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = endTitle,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "$endTitle • ${strings.playerPointsLabel}: ${gameState.playerPoints}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    val recommendation = uiState.recommendation
                    if (recommendation != null) {
                        StrategyRecommendationCard(
                            recommendation = recommendation,
                            strings = strings,
                            language = uiState.settings.language
                        )

                        OpponentProbabilityCard(
                            recommendation = recommendation,
                            leftOpenEnd = leftOpenEnd,
                            rightOpenEnd = rightOpenEnd,
                            strings = strings
                        )
                    }

                    // Playable Moves Card
                    PlayableMovesCard(
                        title = "${strings.playableMovesTitle} (${playableMoves.count { it.isPlayTile }})",
                        moves = playableMoves,
                        strings = strings
                    )

                    // Unknown / Remaining Tiles Card
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier.testTag("unknown_tiles_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "${strings.unknownTilesTitle} (${gameState.unknownTiles.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                gameState.unknownTiles.forEach { tile ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    ) {
                                        Text(
                                            text = tile.id,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Low-confidence alert card
                if (vision != null && vision.lowConfidenceTiles.isNotEmpty()) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = StatusWarningColor.copy(alpha = 0.14f)
                        ),
                        border = BorderStroke(1.dp, StatusWarningColor),
                        modifier = Modifier.testTag("low_confidence_warning_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = strings.lowConfidenceWarningTitle,
                                tint = StatusWarningColor
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${strings.lowConfidenceWarningTitle} (${vision.lowConfidenceTiles.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = strings.lowConfidenceWarningBody,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                // Inconsistency alert card (duplicates / mismatched chain)
                if (vision != null && vision.hasInconsistency) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("inconsistency_warning_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = strings.inconsistencyWarningTitle,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = strings.inconsistencyWarningTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = vision.inconsistencyReason ?: "",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                if (vision == null) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GridView,
                                contentDescription = strings.analysisEmptyTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = strings.analysisEmptyTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = strings.analysisEmptyBody,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    // Hand Tiles Section
                    DetectedTileGroupCard(
                        title = "${strings.handTilesTitle} (${handTiles.size})",
                        hint = strings.tapTileToCorrectHint,
                        tiles = handTiles,
                        threshold = threshold,
                        correctedLabel = strings.manuallyCorrectedBadge,
                        onTileClick = { editingTile = it }
                    )

                    // Board Tiles Section
                    DetectedTileGroupCard(
                        title = "${strings.boardTilesTitle} (${boardTiles.size})",
                        hint = "${vision.processingTimeMs}ms • ${vision.frameWidth}x${vision.frameHeight}",
                        tiles = boardTiles,
                        threshold = threshold,
                        correctedLabel = strings.manuallyCorrectedBadge,
                        onTileClick = { editingTile = it }
                    )
                }

                // Active Rule Configuration Summary Card
                val drawRuleLabel = when (uiState.settings.drawRule) {
                    DrawRule.DRAW_UNTIL_PLAYABLE -> strings.drawUntilPlayable
                    DrawRule.DRAW_ONE -> strings.drawOne
                    DrawRule.BLOCK_NO_DRAW -> strings.blockNoDraw
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.configuredRulesSummary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${strings.playerCountLabel}: ${uiState.settings.playerCount}  •  " +
                                "${strings.initialTilesLabel}: ${uiState.settings.initialTilesPerPlayer}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${strings.drawRuleLabel}: $drawRuleLabel  •  " +
                                "${strings.simulationCountLabel}: ${uiState.settings.simulationCount}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        FilledTonalButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("analysis_open_settings_button")
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = strings.openSettings)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.openSettings,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }

    editingTile?.let { target ->
        ManualTileCorrectionDialog(
            detection = target,
            onDismiss = { editingTile = null },
            onConfirm = { newLeft, newRight ->
                onCorrectTile(
                    ManualTileCorrection(
                        detectionId = target.detectionId,
                        newLeftPip = newLeft,
                        newRightPip = newRight
                    )
                )
                editingTile = null
            },
            onRemove = {
                onCorrectTile(
                    ManualTileCorrection(
                        detectionId = target.detectionId,
                        removeDetection = true
                    )
                )
                editingTile = null
            }
        )
    }
}

@Composable
private fun StrategyRecommendationCard(
    recommendation: StrategyRecommendation,
    strings: com.domino.aiassistant.ui.localization.AppStrings,
    language: com.domino.aiassistant.engine.AppLanguage
) {
    val best = recommendation.bestMove ?: return
    val winPct = (best.winProbability * 100f).roundToInt()
    val confPct = (recommendation.confidence * 100f).roundToInt()
    val sideLabel = StrategyExplanationFormatter.formatSideShort(best.move.side, language)
    val modeLabel = StrategyExplanationFormatter.formatModeLabel(recommendation.mode, language)
    val reasonsText = StrategyExplanationFormatter.formatReasons(best.reasons, language)

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        ),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.testTag("best_recommendation_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.bestRecommendationTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "$modeLabel • ${recommendation.computationTimeMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                best.move.tile?.let { tile ->
                    DominoTileCanvas(
                        leftPip = tile.left,
                        rightPip = tile.right,
                        vertical = true,
                        tileWidth = 42.dp,
                        highlightBorder = StatusSuccessColor
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (best.move.tile != null) "${best.move.tile.id} • $sideLabel" else sideLabel,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${strings.winProbabilityLabel}: $winPct%  •  ${strings.confidenceLabel}: $confPct%",
                        style = MaterialTheme.typography.labelLarge,
                        color = StatusSuccessColor,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (reasonsText.isNotEmpty()) {
                        Text(
                            text = reasonsText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (recommendation.alternatives.isNotEmpty()) {
                Text(
                    text = strings.alternativesTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                recommendation.alternatives.forEach { alt ->
                    val altSide = StrategyExplanationFormatter.formatSideShort(alt.move.side, language)
                    val altWin = (alt.winProbability * 100f).roundToInt()
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${alt.move.tile?.id ?: altSide} • $altSide",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${strings.winProbabilityLabel}: $altWin%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpponentProbabilityCard(
    recommendation: StrategyRecommendation,
    leftOpenEnd: Int?,
    rightOpenEnd: Int?,
    strings: com.domino.aiassistant.ui.localization.AppStrings
) {
    val profile = recommendation.opponentProfile
    val leftPct = ((profile.opponentPlayableOnLeftProb) * 100.0).roundToInt()
    val rightPct = ((profile.opponentPlayableOnRightProb) * 100.0).roundToInt()
    val estPts = profile.estimatedOpponentTotalPoints.roundToInt()

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.testTag("opponent_probability_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = strings.opponentAnalysisTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${strings.estimatedOppPointsLabel}: $estPts",
                style = MaterialTheme.typography.bodyMedium
            )
            if (leftOpenEnd != null) {
                Text(
                    text = "${strings.oppMatchLeftLabel} ($leftOpenEnd): $leftPct%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (rightOpenEnd != null) {
                Text(
                    text = "${strings.oppMatchRightLabel} ($rightOpenEnd): $rightPct%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val missing = profile.estimatedMissingPips.sorted()
            Text(
                text = "${strings.missingPipsLabel}: ${if (missing.isEmpty()) "—" else missing.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlayableMovesCard(
    title: String,
    moves: List<DominoMove>,
    strings: com.domino.aiassistant.ui.localization.AppStrings
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.testTag("playable_moves_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            if (moves.isEmpty()) {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                moves.forEach { move ->
                    val sideText = when (move.side) {
                        PlaySide.LEFT -> strings.sideLeftLabel
                        PlaySide.RIGHT -> strings.sideRightLabel
                        PlaySide.CENTER -> strings.sideCenterLabel
                        PlaySide.DRAW -> strings.actionDrawLabel
                        PlaySide.PASS -> strings.actionPassLabel
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (move.isPlayTile) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            StatusWarningColor.copy(alpha = 0.14f)
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val tile = move.tile
                            if (tile != null) {
                                DominoTileCanvas(
                                    leftPip = tile.left,
                                    rightPip = tile.right,
                                    vertical = true,
                                    tileWidth = 28.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${tile.id} • $sideText",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${strings.resultingEndsPrefix} [${move.resultingLeftOpenEnd ?: "—"} | ${move.resultingRightOpenEnd ?: "—"}]",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.noPlayableTilesHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = sideText,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = StatusWarningColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetectedTileGroupCard(
    title: String,
    hint: String,
    tiles: List<DetectedDominoTile>,
    threshold: Float,
    correctedLabel: String,
    onTileClick: (DetectedDominoTile) -> Unit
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (tiles.isEmpty()) {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    tiles.forEach { det ->
                        val isLow = !det.isManuallyCorrected && det.confidence < threshold
                        val borderColor = when {
                            isLow -> StatusWarningColor
                            det.isManuallyCorrected -> StatusSuccessColor
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(if (isLow) 2.dp else 1.dp, borderColor),
                            modifier = Modifier
                                .clickable { onTileClick(det) }
                                .testTag("detected_tile_${det.detectionId}")
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                DominoTileCanvas(
                                    leftPip = det.tile.left,
                                    rightPip = det.tile.right,
                                    vertical = det.orientation != TileOrientation.HORIZONTAL,
                                    tileWidth = if (det.orientation == TileOrientation.HORIZONTAL) 24.dp else 32.dp,
                                    highlightBorder = if (isLow) StatusWarningColor else null
                                )
                                Text(
                                    text = "${det.tile.left}|${det.tile.right}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (det.isManuallyCorrected) {
                                        correctedLabel
                                    } else {
                                        "${(det.confidence * 100).roundToInt()}%"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isLow) StatusWarningColor else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualTileCorrectionDialog(
    detection: DetectedDominoTile,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
    onRemove: () -> Unit
) {
    val strings = LocalAppStrings.current
    var leftPip by remember(detection) { mutableIntStateOf(detection.tile.left) }
    var rightPip by remember(detection) { mutableIntStateOf(detection.tile.right) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.correctTileDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    DominoTileCanvas(
                        leftPip = leftPip,
                        rightPip = rightPip,
                        vertical = true,
                        tileWidth = 44.dp
                    )
                }

                Text(strings.leftPipLabel, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..6).forEach { value ->
                        FilterChip(
                            selected = leftPip == value,
                            onClick = { leftPip = value },
                            label = { Text("$value") },
                            modifier = Modifier.testTag("manual_left_pip_$value")
                        )
                    }
                }

                Text(strings.rightPipLabel, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..6).forEach { value ->
                        FilterChip(
                            selected = rightPip == value,
                            onClick = { rightPip = value },
                            label = { Text("$value") },
                            modifier = Modifier.testTag("manual_right_pip_$value")
                        )
                    }
                }

                TextButton(
                    onClick = onRemove,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("remove_detected_tile_button")
                ) {
                    Text(strings.removeDetection)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(leftPip, rightPip) },
                modifier = Modifier.testTag("confirm_tile_correction_button")
            ) {
                Text(strings.confirmCorrection)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}
