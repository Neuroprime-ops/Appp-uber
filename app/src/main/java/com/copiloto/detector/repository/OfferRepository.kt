package com.copiloto.detector.repository

import com.copiloto.detector.data.EventDao
import com.copiloto.detector.data.EventEntity
import com.copiloto.detector.data.OfferDao
import com.copiloto.detector.data.OfferEntity
import com.copiloto.detector.detection.DetectionOutcome
import com.copiloto.detector.detection.EventClassification
import com.copiloto.detector.detection.OfferLifecycleState
import com.copiloto.detector.diagnostics.DiagnosticLogger
import com.copiloto.detector.diagnostics.FailureCode
import com.copiloto.detector.diagnostics.LatencyMetrics
import com.copiloto.detector.diagnostics.LogSeverity
import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.extraction.OfferExtractionResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class PerformanceSummary(
    val totalEventsReceived: Int = 0,
    val probableOffersCount: Int = 0,
    val completeReadsCount: Int = 0,
    val incompleteReadsCount: Int = 0,
    val discardedEventsCount: Int = 0,
    val averageLatencyMs: Double = 0.0,
    val lastProcessingLatencyMs: Double = 0.0
)

class OfferRepository(
    private val offerDao: OfferDao,
    private val eventDao: EventDao,
    private val diagnosticLogger: DiagnosticLogger
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val allOffers: Flow<List<OfferEntity>> = offerDao.observeAllOffers()
    val realOffers: Flow<List<OfferEntity>> = offerDao.observeRealOffers()
    val latestRealOffer: Flow<OfferEntity?> = offerDao.observeLatestRealOffer()
    val recentEvents: Flow<List<EventEntity>> = eventDao.observeRecentEvents(100)

    val performanceSummary: Flow<PerformanceSummary> = combine(
        eventDao.observeRealEventCount(),
        eventDao.observeRealProbableOfferCount(),
        eventDao.observeRealDiscardedCount(),
        eventDao.observeRealAverageLatencyMs(),
        eventDao.observeLatestRealLatencyMs(),
        offerDao.observeRealOffers()
    ) { values ->
        val totalEvents = values[0] as Int
        val probableCount = values[1] as Int
        val discardedCount = values[2] as Int
        val avgLatency = (values[3] as Double?) ?: 0.0
        val latestLatency = (values[4] as Double?) ?: 0.0
        @Suppress("UNCHECKED_CAST")
        val realOffersList = values[5] as List<OfferEntity>

        val completeCount = realOffersList.count { it.isCompleteRead }
        val incompleteCount = realOffersList.count { !it.isCompleteRead }

        PerformanceSummary(
            totalEventsReceived = totalEvents,
            probableOffersCount = probableCount,
            completeReadsCount = completeCount,
            incompleteReadsCount = incompleteCount,
            discardedEventsCount = discardedCount,
            averageLatencyMs = avgLatency,
            lastProcessingLatencyMs = latestLatency
        )
    }

    fun observeOfferById(id: Long): Flow<OfferEntity?> = offerDao.observeOfferById(id)

    suspend fun saveOrUpdateOffer(
        existingOfferId: Long?,
        extraction: OfferExtractionResult,
        outcome: DetectionOutcome,
        metrics: LatencyMetrics,
        nowEpochMs: Long,
        isSimulatedDiagnostic: Boolean
    ): Long {
        return try {
            val fieldStatesJson = json.encodeToString(extraction)
            val latencyJson = json.encodeToString(metrics)

            val entity = if (existingOfferId != null && outcome.classification == EventClassification.OFFER_UPDATED) {
                val existing = offerDao.getOfferById(existingOfferId)
                if (existing != null) {
                    existing.copy(
                        fingerprint = outcome.fingerprint.fullHash,
                        updatedAtEpochMs = nowEpochMs,
                        amountCents = extraction.amountCents.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue ?: existing.amountCents,
                        pickupDistanceMeters = extraction.pickupDistanceMeters.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue ?: existing.pickupDistanceMeters,
                        pickupDurationSeconds = extraction.pickupDurationSeconds.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue ?: existing.pickupDurationSeconds,
                        tripDistanceMeters = extraction.tripDistanceMeters.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue ?: existing.tripDistanceMeters,
                        tripDurationSeconds = extraction.tripDurationSeconds.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue ?: existing.tripDurationSeconds,
                        originText = extraction.origin.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue ?: existing.originText,
                        destinationText = extraction.destination.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue ?: existing.destinationText,
                        additionalInfo = extraction.additionalInfo.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue ?: existing.additionalInfo,
                        classification = outcome.classification.name,
                        lifecycleState = outcome.lifecycleState.name,
                        rawOriginalText = extraction.rawOriginalText,
                        extractionMethod = extraction.primarySource.name,
                        fieldStatesJson = fieldStatesJson,
                        isCompleteRead = extraction.isCompleteRead,
                        totalLatencyMs = metrics.totalInternalMs,
                        latencyBreakdownJson = latencyJson
                    )
                } else {
                    buildNewEntity(extraction, outcome, metrics, nowEpochMs, fieldStatesJson, latencyJson, isSimulatedDiagnostic)
                }
            } else {
                buildNewEntity(extraction, outcome, metrics, nowEpochMs, fieldStatesJson, latencyJson, isSimulatedDiagnostic)
            }

            if (entity.id > 0L) {
                offerDao.updateOffer(entity)
                diagnosticLogger.clearFailure(FailureCode.DATABASE_ERROR)
                entity.id
            } else {
                val insertedId = offerDao.insertOffer(entity)
                diagnosticLogger.clearFailure(FailureCode.DATABASE_ERROR)
                insertedId
            }
        } catch (e: Exception) {
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "Database",
                message = "Falha ao persistir oferta: ${e.message ?: "erro desconhecido"}",
                failureCode = FailureCode.DATABASE_ERROR,
                isSimulated = isSimulatedDiagnostic
            )
            -1L
        }
    }

    suspend fun markOfferDismissed(offerId: Long?, timestampMs: Long) {
        if (offerId == null) return
        try {
            val existing = offerDao.getOfferById(offerId) ?: return
            offerDao.updateOffer(
                existing.copy(
                    lifecycleState = OfferLifecycleState.OFFER_DISMISSED.name,
                    updatedAtEpochMs = timestampMs
                )
            )
        } catch (e: Exception) {
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "Database",
                message = "Erro ao atualizar estado de desaparecimento: ${e.message}",
                failureCode = FailureCode.DATABASE_ERROR
            )
        }
    }

    suspend fun recordEvent(
        eventType: String,
        sourcePackage: String,
        receivedAtEpochMs: Long,
        processedAtEpochMs: Long,
        classification: EventClassification,
        associatedOfferId: Long?,
        nodeCount: Int,
        textCount: Int,
        metrics: LatencyMetrics,
        technicalNote: String,
        isSimulatedDiagnostic: Boolean
    ) {
        try {
            eventDao.insertEvent(
                EventEntity(
                    eventType = eventType,
                    sourcePackage = sourcePackage,
                    receivedAtEpochMs = receivedAtEpochMs,
                    processedAtEpochMs = processedAtEpochMs,
                    classification = classification.name,
                    associatedOfferId = associatedOfferId,
                    nodeCount = nodeCount,
                    textCount = textCount,
                    treeReadMs = metrics.treeReadMs,
                    extractionMs = metrics.extractionMs,
                    classificationMs = metrics.classificationMs,
                    deduplicationMs = metrics.deduplicationMs,
                    ocrMs = metrics.ocrMs,
                    persistenceMs = metrics.persistenceMs,
                    totalLatencyMs = metrics.totalInternalMs,
                    technicalNote = technicalNote.take(300),
                    isSimulatedDiagnostic = isSimulatedDiagnostic
                )
            )
        } catch (e: Exception) {
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "Database",
                message = "Falha ao registrar evento: ${e.message}",
                failureCode = FailureCode.DATABASE_ERROR,
                isSimulated = isSimulatedDiagnostic
            )
        }
    }

    suspend fun deleteOffer(offerId: Long) {
        try {
            eventDao.deleteEventsForOffer(offerId)
            offerDao.deleteOfferById(offerId)
        } catch (e: Exception) {
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "Database",
                message = "Erro ao excluir oferta #$offerId: ${e.message}",
                failureCode = FailureCode.DATABASE_ERROR
            )
        }
    }

    suspend fun clearAllHistory() {
        try {
            eventDao.deleteAllEvents()
            offerDao.deleteAllOffers()
        } catch (e: Exception) {
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "Database",
                message = "Erro ao limpar histórico local: ${e.message}",
                failureCode = FailureCode.DATABASE_ERROR
            )
        }
    }

    suspend fun clearSimulatedHistory() {
        try {
            eventDao.deleteSimulatedEvents()
            offerDao.deleteSimulatedOffers()
        } catch (e: Exception) {
            diagnosticLogger.log(
                severity = LogSeverity.ERROR,
                category = "Database",
                message = "Erro ao limpar simulações: ${e.message}",
                failureCode = FailureCode.DATABASE_ERROR
            )
        }
    }

    fun decodeExtraction(fieldStatesJson: String): OfferExtractionResult? {
        return try {
            json.decodeFromString<OfferExtractionResult>(fieldStatesJson)
        } catch (_: Exception) {
            null
        }
    }

    fun decodeLatency(latencyJson: String): LatencyMetrics? {
        return try {
            json.decodeFromString<LatencyMetrics>(latencyJson)
        } catch (_: Exception) {
            null
        }
    }

    private fun buildNewEntity(
        extraction: OfferExtractionResult,
        outcome: DetectionOutcome,
        metrics: LatencyMetrics,
        nowEpochMs: Long,
        fieldStatesJson: String,
        latencyJson: String,
        isSimulatedDiagnostic: Boolean
    ): OfferEntity {
        return OfferEntity(
            fingerprint = outcome.fingerprint.fullHash,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
            amountCents = extraction.amountCents.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue,
            pickupDistanceMeters = extraction.pickupDistanceMeters.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue,
            pickupDurationSeconds = extraction.pickupDurationSeconds.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue,
            tripDistanceMeters = extraction.tripDistanceMeters.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue,
            tripDurationSeconds = extraction.tripDurationSeconds.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue,
            originText = extraction.origin.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue,
            destinationText = extraction.destination.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue,
            additionalInfo = extraction.additionalInfo.takeIf { it.status == FieldStatus.IDENTIFIED }?.normalizedValue,
            classification = outcome.classification.name,
            lifecycleState = outcome.lifecycleState.name,
            rawOriginalText = extraction.rawOriginalText,
            extractionMethod = extraction.primarySource.name,
            fieldStatesJson = fieldStatesJson,
            isCompleteRead = extraction.isCompleteRead,
            isSimulatedDiagnostic = isSimulatedDiagnostic,
            totalLatencyMs = metrics.totalInternalMs,
            latencyBreakdownJson = latencyJson
        )
    }
}
