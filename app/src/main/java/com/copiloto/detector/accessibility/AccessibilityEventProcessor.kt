package com.copiloto.detector.accessibility

import com.copiloto.detector.detection.DetectionOutcome
import com.copiloto.detector.detection.EventClassification
import com.copiloto.detector.detection.OfferDetector
import com.copiloto.detector.detection.OfferFingerprintGenerator
import com.copiloto.detector.detection.OfferLifecycleState
import com.copiloto.detector.diagnostics.DiagnosticLogger
import com.copiloto.detector.diagnostics.FailureCode
import com.copiloto.detector.diagnostics.LatencyMetrics
import com.copiloto.detector.diagnostics.LatencyMilestones
import com.copiloto.detector.diagnostics.LogSeverity
import com.copiloto.detector.extraction.DataSource
import com.copiloto.detector.extraction.OfferExtractionResult
import com.copiloto.detector.extraction.OfferExtractor
import com.copiloto.detector.monitoring.MonitoringManager
import com.copiloto.detector.ocr.OcrProcessor
import com.copiloto.detector.ocr.OcrResultMapper
import com.copiloto.detector.ocr.ScreenCaptureManager
import com.copiloto.detector.ocr.ScreenCaptureOutcome
import com.copiloto.detector.repository.OfferRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

data class PipelineExecutionFlags(
    val persistToRoom: Boolean = false,
    val useOfferDetectorAndDedup: Boolean = false,
    val enableSecondaryOcr: Boolean = false
)

class AccessibilityEventProcessor(
    private val offerExtractor: OfferExtractor,
    private val offerDetector: OfferDetector,
    private val offerRepository: OfferRepository,
    private val monitoringManager: MonitoringManager,
    private val diagnosticLogger: DiagnosticLogger,
    private val ocrProcessor: OcrProcessor,
    private val screenCaptureManager: ScreenCaptureManager,
    private val ocrResultMapper: OcrResultMapper = OcrResultMapper(),
    private val nanoClock: () -> Long = { System.nanoTime() },
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val flags: PipelineExecutionFlags = PipelineExecutionFlags()
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val snapshotQueue = Channel<TreeSnapshot>(
        capacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    @Volatile
    private var lastDispatchedAtMs: Long = 0L

    @Volatile
    private var lastDispatchedContentHash: Int = 0

    init {
        scope.launch {
            for (snapshot in snapshotQueue) {
                processSnapshot(snapshot)
            }
        }
    }

    fun submitSnapshot(snapshot: TreeSnapshot) {
        val now = snapshot.receivedAtEpochMs
        val contentHash = 31 * snapshot.orderedTexts.hashCode() + snapshot.availableIdentifiers.hashCode()
        // Drop redundant identical WINDOW_CONTENT_CHANGED bursts while preserving distinct frames and state transitions
        if (snapshot.eventTypeName == "WINDOW_CONTENT_CHANGED" &&
            now - lastDispatchedAtMs < AccessibilityConfig.MIN_PROCESSING_INTERVAL_MS &&
            contentHash == lastDispatchedContentHash
        ) {
            monitoringManager.recordDroppedEvent()
            return
        }
        lastDispatchedAtMs = now
        lastDispatchedContentHash = contentHash
        val sendResult = snapshotQueue.trySend(snapshot)
        if (!sendResult.isSuccess) {
            monitoringManager.recordDroppedEvent()
        }
    }

    fun onTargetWindowLeft(reason: String) {
        if (flags.useOfferDetectorAndDedup) {
            scope.launch {
                val outcome = offerDetector.onServiceInterruptedOrWindowLost(reason)
                if (flags.persistToRoom && outcome.classification == EventClassification.OFFER_DISMISSED) {
                    offerRepository.markOfferDismissed(outcome.associatedOfferId, System.currentTimeMillis())
                }
            }
        }
    }

    fun notifyServiceInterrupted(reason: String) {
        scope.launch {
            if (flags.useOfferDetectorAndDedup) {
                val outcome = offerDetector.onServiceInterruptedOrWindowLost(reason)
                if (flags.persistToRoom && outcome.classification == EventClassification.OFFER_DISMISSED) {
                    offerRepository.markOfferDismissed(outcome.associatedOfferId, System.currentTimeMillis())
                }
            }
            monitoringManager.onServiceDisconnectedOrInterrupted(reason)
        }
    }

    suspend fun processSnapshot(
        snapshot: TreeSnapshot,
        isSimulatedDiagnostic: Boolean = false
    ): DetectionOutcome {
        return try {
            if (!snapshot.hadRootWindow && snapshot.orderedTexts.isEmpty()) {
                diagnosticLogger.log(
                    severity = LogSeverity.WARNING,
                    category = "Leitura",
                    message = "Evento ${snapshot.eventTypeName} (${snapshot.packageName}) recebido sem raiz acessível.",
                    failureCode = FailureCode.NO_ACCESSIBLE_ROOT,
                    isSimulated = isSimulatedDiagnostic
                )
            } else if (snapshot.nodesExamined == 0 && snapshot.orderedTexts.isEmpty()) {
                diagnosticLogger.log(
                    severity = LogSeverity.WARNING,
                    category = "Leitura",
                    message = "Árvore vazia para ${snapshot.packageName}.",
                    failureCode = FailureCode.EMPTY_TREE,
                    isSimulated = isSimulatedDiagnostic
                )
            } else if (snapshot.orderedTexts.isEmpty()) {
                diagnosticLogger.log(
                    severity = LogSeverity.WARNING,
                    category = "Leitura",
                    message = "Nenhum texto acessível encontrado (${snapshot.nodesExamined} nós).",
                    failureCode = FailureCode.TEXT_UNAVAILABLE,
                    isSimulated = isSimulatedDiagnostic
                )
            } else {
                diagnosticLogger.clearFailure(FailureCode.NO_ACCESSIBLE_ROOT)
                diagnosticLogger.clearFailure(FailureCode.EMPTY_TREE)
                diagnosticLogger.clearFailure(FailureCode.TEXT_UNAVAILABLE)
            }

            if (snapshot.hadReadError && !snapshot.readErrorMessage.isNullOrBlank()) {
                diagnosticLogger.log(
                    severity = LogSeverity.WARNING,
                    category = "Leitura",
                    message = snapshot.readErrorMessage,
                    failureCode = FailureCode.READ_INTERRUPTED,
                    isSimulated = isSimulatedDiagnostic
                )
            }

            val t3ExtractionStart = nanoClock()
            val primarySource = if (isSimulatedDiagnostic) {
                DataSource.SIMULATED_DIAGNOSTIC
            } else {
                DataSource.ACCESSIBILITY
            }
            var extraction = offerExtractor.extract(
                rawTexts = snapshot.orderedTexts,
                source = primarySource,
                timestampMs = snapshot.receivedAtEpochMs
            )
            val t4ExtractionEnd = nanoClock()

            val dedupStart = nanoClock()
            var outcome = if (flags.useOfferDetectorAndDedup) {
                offerDetector.evaluate(
                    extraction = extraction,
                    elementStructureSignature = snapshot.structureSignature,
                    nowEpochMs = snapshot.receivedAtEpochMs
                )
            } else {
                buildDirectExperimentalOutcome(extraction, snapshot.structureSignature)
            }
            val t5ClassificationEnd = nanoClock()
            val dedupDurationNanos = t5ClassificationEnd - dedupStart

            // Secondary OCR paused strictly during direct AccessibilityService validation unless explicitly enabled
            var ocrDurationNanos = 0L
            var t7OcrEnd = 0L
            val shouldAttemptSecondaryOcr = flags.enableSecondaryOcr &&
                !isSimulatedDiagnostic &&
                (outcome.classification == EventClassification.PROBABLE_OFFER ||
                    outcome.classification == EventClassification.OFFER_IDENTIFIED ||
                    outcome.classification == EventClassification.OFFER_UPDATED) &&
                extraction.missingCriticalFields.isNotEmpty() &&
                monitoringManager.state.value.autoOcrFallbackEnabled &&
                screenCaptureManager.isAuthorized()

            if (shouldAttemptSecondaryOcr) {
                val ocrStart = nanoClock()
                when (val capture = screenCaptureManager.captureSingleFrameOnDemand()) {
                    is ScreenCaptureOutcome.Captured -> {
                        try {
                            val ocrExtraction = ocrProcessor.recognizeFromBitmap(capture.bitmap)
                            if (ocrExtraction != null) {
                                val merged = ocrResultMapper.mergeMissingFields(extraction, ocrExtraction)
                                if (merged.identifiedCoreFieldCount > extraction.identifiedCoreFieldCount) {
                                    extraction = merged
                                    monitoringManager.incrementOcrComplementCount()
                                    outcome = if (flags.useOfferDetectorAndDedup) {
                                        offerDetector.evaluate(
                                            extraction = extraction,
                                            elementStructureSignature = snapshot.structureSignature,
                                            nowEpochMs = System.currentTimeMillis()
                                        )
                                    } else {
                                        buildDirectExperimentalOutcome(extraction, snapshot.structureSignature)
                                    }
                                    diagnosticLogger.log(
                                        severity = LogSeverity.INFO,
                                        category = "OCR",
                                        message = "OCR secundário complementou campos ausentes (${extraction.identifiedCoreFieldCount} campos identificados)."
                                    )
                                }
                            }
                        } finally {
                            capture.bitmap.recycle()
                        }
                    }
                    is ScreenCaptureOutcome.BlockedOrUnavailable -> {
                        diagnosticLogger.log(
                            severity = LogSeverity.WARNING,
                            category = "OCR",
                            message = capture.reason,
                            failureCode = capture.failureCode
                        )
                    }
                }
                t7OcrEnd = nanoClock()
                ocrDurationNanos = t7OcrEnd - ocrStart
            }

            if (outcome.classification == EventClassification.INCONCLUSIVE_EVENT) {
                diagnosticLogger.log(
                    severity = LogSeverity.WARNING,
                    category = "Detecção",
                    message = outcome.diagnosticReason,
                    failureCode = FailureCode.INCONCLUSIVE_OFFER,
                    isSimulated = isSimulatedDiagnostic
                )
            } else if (outcome.classification == EventClassification.OFFER_IDENTIFIED ||
                outcome.classification == EventClassification.PROBABLE_OFFER
            ) {
                diagnosticLogger.clearFailure(FailureCode.INCONCLUSIVE_OFFER)
            }

            val persistenceStart = nanoClock()
            val persistedOfferId: Long? = if (flags.persistToRoom) {
                when (outcome.classification) {
                    EventClassification.PROBABLE_OFFER,
                    EventClassification.OFFER_IDENTIFIED,
                    EventClassification.OFFER_UPDATED -> {
                        val tempMetrics = LatencyMetrics.fromMilestones(
                            LatencyMilestones(
                                t0EventReceivedNanos = snapshot.t0ReceivedNanos,
                                t1TreeReadStartNanos = snapshot.t1ReadStartNanos,
                                t2TreeReadEndNanos = snapshot.t2ReadEndNanos,
                                t3ExtractionStartNanos = t3ExtractionStart,
                                t4ExtractionEndNanos = t4ExtractionEnd,
                                t5ClassificationEndNanos = t5ClassificationEnd,
                                t6PersistenceEndNanos = persistenceStart,
                                t7OcrEndNanos = t7OcrEnd
                            ),
                            deduplicationNanos = dedupDurationNanos,
                            ocrDurationNanos = ocrDurationNanos
                        )
                        val savedId = offerRepository.saveOrUpdateOffer(
                            existingOfferId = outcome.associatedOfferId,
                            extraction = extraction,
                            outcome = outcome,
                            metrics = tempMetrics,
                            nowEpochMs = snapshot.receivedAtEpochMs,
                            isSimulatedDiagnostic = isSimulatedDiagnostic
                        )
                        if (savedId > 0L) savedId else outcome.associatedOfferId
                    }
                    EventClassification.OFFER_DISMISSED -> {
                        offerRepository.markOfferDismissed(outcome.associatedOfferId, snapshot.receivedAtEpochMs)
                        outcome.associatedOfferId
                    }
                    else -> outcome.associatedOfferId
                }
            } else {
                null
            }
            val t6PersistenceEnd = nanoClock()
            val persistenceDuration = if (flags.persistToRoom) t6PersistenceEnd - persistenceStart else 0L

            val finalMetrics = LatencyMetrics.fromMilestones(
                milestones = LatencyMilestones(
                    t0EventReceivedNanos = snapshot.t0ReceivedNanos,
                    t1TreeReadStartNanos = snapshot.t1ReadStartNanos,
                    t2TreeReadEndNanos = snapshot.t2ReadEndNanos,
                    t3ExtractionStartNanos = t3ExtractionStart,
                    t4ExtractionEndNanos = t4ExtractionEnd,
                    t5ClassificationEndNanos = t5ClassificationEnd,
                    t6PersistenceEndNanos = t6PersistenceEnd,
                    t7OcrEndNanos = t7OcrEnd
                ),
                deduplicationNanos = dedupDurationNanos,
                ocrDurationNanos = ocrDurationNanos,
                persistenceDurationNanos = persistenceDuration
            )

            if (flags.persistToRoom) {
                offerRepository.recordEvent(
                    eventType = snapshot.eventTypeName,
                    sourcePackage = snapshot.packageName,
                    receivedAtEpochMs = snapshot.receivedAtEpochMs,
                    processedAtEpochMs = System.currentTimeMillis(),
                    classification = outcome.classification,
                    associatedOfferId = persistedOfferId,
                    nodeCount = snapshot.nodesExamined,
                    textCount = snapshot.orderedTexts.size,
                    metrics = finalMetrics,
                    technicalNote = outcome.diagnosticReason,
                    isSimulatedDiagnostic = isSimulatedDiagnostic
                )
            }

            if (!isSimulatedDiagnostic) {
                val tUiReadyNanos = nanoClock()
                val uiPresentationLatencyMs =
                    ((tUiReadyNanos - snapshot.t0ReceivedNanos).coerceAtLeast(0L)) / 1_000_000.0
                val displayedTexts = if (snapshot.rawTexts.isNotEmpty()) snapshot.rawTexts else snapshot.orderedTexts
                monitoringManager.recordProcessedEvent(
                    eventTypeName = snapshot.eventTypeName,
                    classification = outcome.classification,
                    nodesExamined = snapshot.nodesExamined,
                    extractedTexts = displayedTexts,
                    lifecycleState = outcome.lifecycleState,
                    metrics = finalMetrics,
                    uiPresentationLatencyMs = uiPresentationLatencyMs,
                    timestampMs = snapshot.receivedAtEpochMs,
                    hadReadError = snapshot.hadReadError,
                    readErrorMessage = snapshot.readErrorMessage,
                    sourcePackage = snapshot.packageName,
                    processingStatus = outcome.classification.displayNamePt,
                    extractedDescriptions = snapshot.rawContentDescriptions,
                    availableIdentifiers = snapshot.availableIdentifiers,
                    nodeRecordsCount = snapshot.nodeRecords.size,
                    truncatedByLimit = snapshot.truncatedByLimit,
                    hadRootWindow = snapshot.hadRootWindow,
                    extractionResult = extraction
                )
            }

            if (isSimulatedDiagnostic || monitoringManager.state.value.verboseDiagnosticsEnabled) {
                val uiTotalMs = ((nanoClock() - snapshot.t0ReceivedNanos).coerceAtLeast(0L)) / 1_000_000.0
                diagnosticLogger.log(
                    severity = LogSeverity.INFO,
                    category = if (isSimulatedDiagnostic) "Simulação" else "Leitura",
                    message = "${snapshot.packageName} | ${snapshot.eventTypeName} | ${outcome.classification.displayNamePt} | nós=${snapshot.nodesExamined}, textos=${snapshot.rawTexts.size}, desc=${snapshot.rawContentDescriptions.size}, parser=${extraction.identifiedCoreFieldCount}/7 | leitura=${"%.2f".format(finalMetrics.treeReadMs)}ms, parser=${"%.2f".format(finalMetrics.extractionMs)}ms, UI=${"%.2f".format(uiTotalMs)}ms",
                    isSimulated = isSimulatedDiagnostic
                )
            }

            outcome.copy(associatedOfferId = persistedOfferId)
        } catch (e: Exception) {
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "Processamento",
                message = "Exceção no pipeline: ${e.message ?: "erro desconhecido"}",
                failureCode = FailureCode.PROCESSING_ERROR,
                isSimulated = isSimulatedDiagnostic
            )
            monitoringManager.recordReadError()
            offerDetector.onServiceInterruptedOrWindowLost("Erro interno: ${e.message}")
        }
    }

    private fun buildDirectExperimentalOutcome(
        extraction: OfferExtractionResult,
        structureSignature: String
    ): DetectionOutcome {
        val signals = offerDetector.evaluateSignals(extraction)
        val fingerprint = OfferFingerprintGenerator.generate(extraction, structureSignature)
        val hasCorroboratingCue = signals.hasDistanceSignal ||
            signals.hasDurationSignal ||
            signals.hasRouteSignal ||
            signals.hasOfferKeywordSignal

        val classification = when {
            extraction.normalizedTextLines.isEmpty() -> EventClassification.INSUFFICIENT_DATA
            signals.score >= 6 && signals.hasMoneySignal && (signals.hasDistanceSignal || signals.hasDurationSignal) ->
                EventClassification.OFFER_IDENTIFIED
            signals.score >= 3 && hasCorroboratingCue -> EventClassification.PROBABLE_OFFER
            signals.hasMoneySignal -> EventClassification.INCONCLUSIVE_EVENT
            else -> EventClassification.NON_OFFER_UI_CHANGE
        }

        val lifecycleState = when (classification) {
            EventClassification.OFFER_IDENTIFIED -> OfferLifecycleState.OFFER_IDENTIFIED
            EventClassification.PROBABLE_OFFER -> OfferLifecycleState.POSSIBLE_OFFER
            else -> OfferLifecycleState.IDLE
        }

        val reason = if (classification == EventClassification.INSUFFICIENT_DATA) {
            "Árvore sem textos legíveis"
        } else {
            "Leitura direta (score=${signals.score}, campos=${extraction.identifiedCoreFieldCount}/7): ${signals.matchedSignals.joinToString()}"
        }

        return DetectionOutcome(
            classification = classification,
            lifecycleState = lifecycleState,
            signalEvaluation = signals,
            fingerprint = fingerprint,
            deduplicationDecision = null,
            associatedOfferId = null,
            diagnosticReason = reason
        )
    }
}
