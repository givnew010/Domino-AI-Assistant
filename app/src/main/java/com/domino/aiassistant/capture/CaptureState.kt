package com.domino.aiassistant.capture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class CaptureStatus {
    IDLE,
    STARTING,
    CAPTURING,
    STOPPED,
    ERROR
}

data class FrameTelemetry(
    val frameCount: Long = 0L,
    val skippedUnchangedCount: Long = 0L,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val lastFrameTimestampMs: Long = 0L,
    val lastProcessingDurationMs: Long = 0L,
    val lastFrameChanged: Boolean = false
)

data class CaptureRuntimeState(
    val status: CaptureStatus = CaptureStatus.IDLE,
    val isOverlayVisible: Boolean = false,
    val telemetry: FrameTelemetry = FrameTelemetry(),
    val errorMessage: String? = null
)

/**
 * Process-local reactive state holder shared between ScreenCaptureService,
 * FloatingService, and MainViewModel.
 */
object CaptureStateHolder {
    private val _state = MutableStateFlow(CaptureRuntimeState())
    val state: StateFlow<CaptureRuntimeState> = _state.asStateFlow()

    fun setStatus(status: CaptureStatus, errorMessage: String? = null) {
        _state.update { current ->
            current.copy(
                status = status,
                errorMessage = errorMessage
            )
        }
    }

    fun setOverlayVisible(visible: Boolean) {
        _state.update { current ->
            current.copy(isOverlayVisible = visible)
        }
    }

    fun updateTelemetry(telemetry: FrameTelemetry) {
        _state.update { current ->
            current.copy(telemetry = telemetry)
        }
    }

    fun reset() {
        _state.value = CaptureRuntimeState()
    }
}
