package com.shroud.crossprofile.pipeline

import com.shroud.crossprofile.core.model.PipelineStage
import com.shroud.crossprofile.core.model.PipelineUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide reactive state holder for the active CrossProfile identification workflow.
 * Observed by ProcessingScreen, HomeScreen, Quick Settings Tile, and Floating Bubble.
 */
object PipelineController {

    private val _state = MutableStateFlow(PipelineUiState())
    val state: StateFlow<PipelineUiState> = _state.asStateFlow()

    fun update(transform: (PipelineUiState) -> PipelineUiState) {
        _state.update(transform)
    }

    fun transitionTo(stage: PipelineStage, markPreviousDone: PipelineStage? = null) {
        _state.update { current ->
            val updatedCompleted = if (markPreviousDone != null) {
                current.completedStages + markPreviousDone
            } else {
                current.completedStages
            }
            current.copy(
                stage = stage,
                completedStages = updatedCompleted
            )
        }
    }

    fun notifyCaptchaRequired() {
        _state.update { current ->
            if (!current.isRunning) current
            else current.copy(stage = PipelineStage.AWAITING_USER_CAPTCHA)
        }
    }

    fun reportCaptureCancelledOrDenied() {
        _state.value = PipelineUiState(
            isRunning = false,
            stage = PipelineStage.FAILED,
            errorTitle = "Screen capture permission required",
            errorMessage = "MediaProjection permission was declined or cancelled before CrossProfile could capture the profile.",
            errorRecoverableHint = "Tap the Quick Settings Tile or Floating Bubble and allow screen capture when prompted — or pick a saved screenshot on the Home screen.",
            finishedAtMs = System.currentTimeMillis()
        )
    }

    fun reportError(title: String, message: String, hint: String? = null) {
        _state.update { current ->
            current.copy(
                isRunning = false,
                stage = PipelineStage.FAILED,
                errorTitle = title,
                errorMessage = message,
                errorRecoverableHint = hint,
                pendingScreenshotBytes = null,
                finishedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun resetToIdle() {
        _state.value = PipelineUiState()
    }
}
