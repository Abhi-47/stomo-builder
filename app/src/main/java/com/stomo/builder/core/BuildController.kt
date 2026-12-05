package com.stomo.builder.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BuildState(
    val isRunning: Boolean = false,
    val phase: String = "",
    val startedAtMs: Long = 0L,
    val progress: BuildProgress? = null,
    val outcome: BuildOutcome? = null,
    val logFilePath: String? = null
)

object BuildController {
    private val _state = MutableStateFlow(BuildState())
    val state: StateFlow<BuildState> = _state.asStateFlow()

    var engine: BuildEngine? = null
    val log = LogBuffer()
    val termux = IntegratedTermux(log)

    fun markStarted(logPath: String?) {
        _state.value = BuildState(
            isRunning = true,
            phase = "RUNNING",
            startedAtMs = System.currentTimeMillis(),
            logFilePath = logPath
        )
    }

    fun updateProgress(p: BuildProgress) {
        _state.value = _state.value.copy(progress = p)
    }

    fun markFinished(outcome: BuildOutcome) {
        _state.value = _state.value.copy(isRunning = false, outcome = outcome, phase = "FINISHED")
    }

    fun reset() {
        _state.value = BuildState()
        engine = null
    }
}
