package com.domino.aiassistant.ui.screens

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.domino.aiassistant.capture.CaptureStatus
import com.domino.aiassistant.ui.components.PermissionStatusRow
import com.domino.aiassistant.ui.localization.LocalAppStrings
import com.domino.aiassistant.ui.theme.StatusSuccessColor
import com.domino.aiassistant.ui.viewmodel.MainUiState
import com.example.R
import java.util.Date

@Composable
fun HomeScreen(
    uiState: MainUiState,
    onStartAssistant: () -> Unit,
    onStopAssistant: () -> Unit,
    onToggleOverlayPreview: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onNavigateToAnalysis: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val capture = uiState.captureState
    val isCapturing = capture.status == CaptureStatus.CAPTURING ||
        capture.status == CaptureStatus.STARTING
    val isAnyActive = isCapturing || capture.isOverlayVisible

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
                // Hero Tactical Card
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    tonalElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_domino_logo),
                                contentDescription = strings.appTitle,
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.appTitle,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = strings.appSubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isAnyActive) {
                                StatusSuccessColor.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ) {
                            Text(
                                text = if (isAnyActive) strings.assistantReady else strings.assistantStandby,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isAnyActive) StatusSuccessColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }

                        // Primary Start / Stop Controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = onStartAssistant,
                                enabled = !isCapturing,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("start_assistant_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = strings.startAssistant
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = strings.startAssistant)
                            }

                            OutlinedButton(
                                onClick = onStopAssistant,
                                enabled = isAnyActive,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("stop_assistant_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = strings.stopAssistant
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = strings.stopAssistant)
                            }
                        }

                        // Standalone Floating Overlay test toggle for testing over WePlay
                        FilledTonalButton(
                            onClick = onToggleOverlayPreview,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("toggle_overlay_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureInPictureAlt,
                                contentDescription = strings.testFloatingOverlay
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (capture.isOverlayVisible) {
                                    strings.hideFloatingOverlay
                                } else {
                                    strings.testFloatingOverlay
                                }
                            )
                        }

                        AnimatedVisibility(visible = uiState.statusBannerMessage != null) {
                            uiState.statusBannerMessage?.let { message ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Stage 2 Info Banner
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = strings.stageOneBannerTitle,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = strings.stageOneBannerTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = strings.stageOneBannerBody,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Android Permissions Card
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = strings.permissionsTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        PermissionStatusRow(
                            icon = Icons.Filled.Layers,
                            label = strings.overlayPermissionLabel,
                            statusText = if (uiState.permissionStatus.canDrawOverlays) {
                                strings.granted
                            } else {
                                strings.missing
                            },
                            isGranted = uiState.permissionStatus.canDrawOverlays,
                            actionLabel = strings.grantAction,
                            onActionClick = onRequestOverlayPermission,
                            actionTestTag = "grant_overlay_button"
                        )

                        if (uiState.permissionStatus.notificationsRequired) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            PermissionStatusRow(
                                icon = Icons.Filled.Notifications,
                                label = strings.notificationsPermissionLabel,
                                statusText = if (uiState.permissionStatus.notificationsGranted) {
                                    strings.granted
                                } else {
                                    strings.missing
                                },
                                isGranted = uiState.permissionStatus.notificationsGranted,
                                actionLabel = strings.grantAction,
                                onActionClick = onRequestNotificationPermission,
                                actionTestTag = "grant_notifications_button"
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        PermissionStatusRow(
                            icon = Icons.Filled.ScreenshotMonitor,
                            label = strings.screenCaptureLabel,
                            statusText = if (uiState.permissionStatus.mediaProjectionReady) {
                                strings.granted
                            } else {
                                strings.pendingStageTwo
                            },
                            isGranted = uiState.permissionStatus.mediaProjectionReady,
                            isPendingFutureStage = !uiState.permissionStatus.mediaProjectionReady
                        )
                    }
                }

                // Live Capture, Overlay, Vision, and Last Analysis Card
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = strings.systemStatusTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        val captureText = when (capture.status) {
                            CaptureStatus.CAPTURING -> {
                                val t = capture.telemetry
                                if (t.frameWidth > 0) {
                                    "${strings.captureActive} (${t.frameWidth}x${t.frameHeight} • ${t.frameCount}f)"
                                } else {
                                    strings.captureActive
                                }
                            }
                            CaptureStatus.STARTING -> strings.captureStarting
                            CaptureStatus.ERROR -> capture.errorMessage ?: strings.captureError
                            else -> strings.captureIdle
                        }

                        StatusLineItem(
                            icon = Icons.Filled.ScreenshotMonitor,
                            title = strings.captureStatusLabel,
                            value = captureText
                        )

                        StatusLineItem(
                            icon = Icons.Filled.Layers,
                            title = strings.overlayStatusLabel,
                            value = if (capture.isOverlayVisible) strings.overlayActive else strings.overlayHidden
                        )

                        val vision = uiState.visionState
                        val visionText = when {
                            vision == null -> strings.visionAwaitingStage3
                            vision.isGameScreen -> "${strings.visionDetectedActive}: ${vision.handTiles.size} / ${vision.boardTiles.size} (${vision.processingTimeMs}ms)"
                            else -> strings.visionAwaitingStage3
                        }

                        StatusLineItem(
                            icon = Icons.Outlined.CenterFocusStrong,
                            title = strings.visionStatusLabel,
                            value = visionText
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                        Text(
                            text = strings.lastAnalysisTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )

                        val analysis = uiState.latestAnalysis
                        if (analysis == null) {
                            Text(
                                text = strings.noAnalysisYet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val formattedTime = DateFormat.format("HH:mm:ss", Date(analysis.timestamp))
                            Text(
                                text = "${analysis.summaryText} ($formattedTime • ${analysis.processingTimeMs}ms)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Quick Navigation Row
                Text(
                    text = strings.quickActionsTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onNavigateToAnalysis,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("quick_analysis_button")
                    ) {
                        Icon(Icons.Filled.Analytics, contentDescription = strings.openAnalysis)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.openAnalysis, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onNavigateToHistory,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("quick_history_button")
                    ) {
                        Icon(Icons.Filled.History, contentDescription = strings.openHistory)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.openHistory, maxLines = 1)
                    }
                }
                FilledTonalButton(
                    onClick = onNavigateToSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("quick_settings_button")
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = strings.openSettings)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.openSettings)
                }
            }
        }
    }
}

@Composable
private fun StatusLineItem(
    icon: ImageVector,
    title: String,
    value: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
