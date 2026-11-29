package com.copiloto.detector.monitoring

import com.copiloto.detector.detection.EventClassification
import com.copiloto.detector.detection.OfferLifecycleState
import com.copiloto.detector.diagnostics.LatencyMetrics
import com.copiloto.detector.extraction.OfferExtractionResult

enum class OcrAuthorizationState(val labelPt: String) {
    NOT_AUTHORIZED("Pausado no experimento"),
    READY("Autorizado (sob demanda)"),
    BLOCKED_SECURE_SCREEN("Bloqueado por tela segura"),
    UNAVAILABLE("OCR indisponível")
}

data class MonitoringState(
    val isAccessibilityEnabledInSystem: Boolean = false,
    val isServiceConnected: Boolean = false,
    val isUberDriverInstalled: Boolean = false,
    val installedUberVersionName: String? = null,
    val configuredTargetPackage: String = "com.ubercab.driver",
    val activeForegroundPackage: String? = null,
    val isUberInForeground: Boolean = false,
    val isMonitoringActive: Boolean = false,
    val lifecycleState: OfferLifecycleState = OfferLifecycleState.IDLE,
    val lastEventTimestampMs: Long? = null,
    val lastSourcePackage: String? = null,
    val lastEventTypeName: String? = null,
    val lastProcessingStatus: String = "Aguardando eventos",
    val lastEventClassification: EventClassification? = null,
    val lastNodesExamined: Int = 0,
    val lastNodeRecordsCount: Int = 0,
    val lastTruncatedByLimit: Boolean = false,
    val lastHadRootWindow: Boolean = false,
    val lastTextsFound: Int = 0,
    val lastExtractedTexts: List<String> = emptyList(),
    val lastExtractedDescriptions: List<String> = emptyList(),
    val lastAvailableIdentifiers: List<String> = emptyList(),
    val lastExtractionResult: OfferExtractionResult? = null,
    val lastReadErrorMessage: String? = null,
    val readErrorCount: Int = 0,
    val droppedEventsCount: Int = 0,
    val totalRealEventsReceived: Int = 0,
    val eventTypeCounts: Map<String, Int> = emptyMap(),
    val lastLatencyMetrics: LatencyMetrics? = null,
    val lastUiPresentationLatencyMs: Double? = null,
    val ocrState: OcrAuthorizationState = OcrAuthorizationState.NOT_AUTHORIZED,
    val ocrComplementCount: Int = 0,
    val verboseDiagnosticsEnabled: Boolean = true,
    val autoOcrFallbackEnabled: Boolean = false
)
