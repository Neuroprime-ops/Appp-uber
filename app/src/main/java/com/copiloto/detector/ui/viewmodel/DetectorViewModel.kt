package com.copiloto.detector.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.copiloto.detector.AppContainer
import com.copiloto.detector.data.EventEntity
import com.copiloto.detector.data.OfferEntity
import com.copiloto.detector.detection.DetectionOutcome
import com.copiloto.detector.diagnostics.DiagnosticLogEntry
import com.copiloto.detector.diagnostics.FailureCode
import com.copiloto.detector.diagnostics.LatencyMetrics
import com.copiloto.detector.diagnostics.SimulatedOfferPreset
import com.copiloto.detector.extraction.OfferExtractionResult
import com.copiloto.detector.monitoring.MonitoringState
import com.copiloto.detector.repository.PerformanceSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class HistoryFilter(val labelPt: String) {
    ALL("Todas"),
    REAL_ONLY("Reais (Uber)"),
    SIMULATED_ONLY("Simulações")
}

class DetectorViewModel(
    private val container: AppContainer
) : ViewModel() {

    val monitoringState: StateFlow<MonitoringState> = container.monitoringManager.state

    val latestRealOffer: StateFlow<OfferEntity?> = container.offerRepository.latestRealOffer
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val allOffers: StateFlow<List<OfferEntity>> = container.offerRepository.allOffers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentEvents: StateFlow<List<EventEntity>> = container.offerRepository.recentEvents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val performanceSummary: StateFlow<PerformanceSummary> = container.offerRepository.performanceSummary
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PerformanceSummary())

    val diagnosticLogs: StateFlow<List<DiagnosticLogEntry>> = container.diagnosticLogger.logsFlow
    val activeFailures: StateFlow<Map<FailureCode, String>> = container.diagnosticLogger.activeFailures

    val simulationPresets: List<SimulatedOfferPreset> = container.diagnosticManager.presets

    private val _historyFilter = MutableStateFlow(HistoryFilter.ALL)
    val historyFilter: StateFlow<HistoryFilter> = _historyFilter.asStateFlow()

    private val _lastSimulationOutcome = MutableStateFlow<DetectionOutcome?>(null)
    val lastSimulationOutcome: StateFlow<DetectionOutcome?> = _lastSimulationOutcome.asStateFlow()

    private val _isRunningSimulation = MutableStateFlow(false)
    val isRunningSimulation: StateFlow<Boolean> = _isRunningSimulation.asStateFlow()

    fun refreshEnvironmentStatus() {
        container.monitoringManager.refreshEnvironmentStatus()
    }

    fun onHostAppResumed() {
        container.monitoringManager.onHostAppResumed()
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _historyFilter.value = filter
    }

    fun observeOffer(id: Long): Flow<OfferEntity?> = container.offerRepository.observeOfferById(id)

    fun decodeExtraction(jsonStr: String): OfferExtractionResult? =
        container.offerRepository.decodeExtraction(jsonStr)

    fun decodeLatency(jsonStr: String): LatencyMetrics? =
        container.offerRepository.decodeLatency(jsonStr)

    fun deleteOffer(offerId: Long) {
        viewModelScope.launch {
            container.offerRepository.deleteOffer(offerId)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            container.offerRepository.clearAllHistory()
        }
    }

    fun clearSimulatedHistory() {
        viewModelScope.launch {
            container.offerRepository.clearSimulatedHistory()
        }
    }

    fun clearLogs() {
        container.diagnosticLogger.clearLogs()
    }

    fun runSimulatedDiagnostic(rawMultilineText: String, presetLabel: String) {
        if (_isRunningSimulation.value) return
        viewModelScope.launch {
            _isRunningSimulation.value = true
            try {
                val lines = rawMultilineText.lines()
                val outcome = container.diagnosticManager.runSimulatedDiagnostic(lines, presetLabel)
                _lastSimulationOutcome.value = outcome
            } finally {
                _isRunningSimulation.value = false
            }
        }
    }

    fun setTargetPackage(pkg: String) {
        container.monitoringManager.setTargetPackage(pkg)
    }

    fun setVerboseDiagnostics(enabled: Boolean) {
        container.monitoringManager.setVerboseDiagnostics(enabled)
    }

    fun setAutoOcrFallback(enabled: Boolean) {
        container.monitoringManager.setAutoOcrFallback(enabled)
    }

    fun revokeOcrCapture() {
        container.screenCaptureManager.revokeProjection()
        container.monitoringManager.setAutoOcrFallback(false)
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DetectorViewModel(container) as T
        }
    }
}
