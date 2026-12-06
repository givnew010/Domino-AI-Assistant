package com.domino.aiassistant.vision

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared live Vision state holder observed by ScreenCaptureService, FloatingService,
 * GameAnalysisScreen, and MainViewModel.
 */
object VisionStateHolder {
    private val _state = MutableStateFlow<ExtractedVisionState?>(null)
    val state: StateFlow<ExtractedVisionState?> = _state.asStateFlow()

    fun update(visionState: ExtractedVisionState) {
        _state.value = visionState
    }

    fun clear() {
        _state.value = null
    }
}
