package com.copiloto.detector.extraction

import kotlinx.serialization.Serializable

@Serializable
enum class FieldStatus {
    IDENTIFIED,
    NOT_AVAILABLE,
    NOT_RECOGNIZED,
    INCONCLUSIVE
}

@Serializable
enum class DataSource {
    ACCESSIBILITY,
    OCR,
    MERGED,
    SIMULATED_DIAGNOSTIC
}

@Serializable
enum class ExtractionConfidence {
    HIGH,
    MEDIUM,
    LOW,
    NONE
}

@Serializable
data class ExtractedField<T>(
    val status: FieldStatus,
    val normalizedValue: T? = null,
    val originalText: String? = null,
    val source: DataSource = DataSource.ACCESSIBILITY,
    val extractedAtEpochMs: Long = 0L,
    val confidence: ExtractionConfidence = ExtractionConfidence.NONE,
    val confidenceReason: String = ""
) {
    companion object {
        fun <T> notAvailable(
            source: DataSource = DataSource.ACCESSIBILITY,
            timestampMs: Long = System.currentTimeMillis(),
            reason: String = "Campo ausente nos textos recebidos"
        ): ExtractedField<T> = ExtractedField(
            status = FieldStatus.NOT_AVAILABLE,
            normalizedValue = null,
            originalText = null,
            source = source,
            extractedAtEpochMs = timestampMs,
            confidence = ExtractionConfidence.NONE,
            confidenceReason = reason
        )

        fun <T> notRecognized(
            originalText: String,
            source: DataSource = DataSource.ACCESSIBILITY,
            timestampMs: Long = System.currentTimeMillis(),
            reason: String = "Formato não reconhecido"
        ): ExtractedField<T> = ExtractedField(
            status = FieldStatus.NOT_RECOGNIZED,
            normalizedValue = null,
            originalText = originalText,
            source = source,
            extractedAtEpochMs = timestampMs,
            confidence = ExtractionConfidence.NONE,
            confidenceReason = reason
        )

        fun <T> inconclusive(
            originalText: String?,
            source: DataSource = DataSource.ACCESSIBILITY,
            timestampMs: Long = System.currentTimeMillis(),
            reason: String
        ): ExtractedField<T> = ExtractedField(
            status = FieldStatus.INCONCLUSIVE,
            normalizedValue = null,
            originalText = originalText,
            source = source,
            extractedAtEpochMs = timestampMs,
            confidence = ExtractionConfidence.LOW,
            confidenceReason = reason
        )

        fun <T> identified(
            value: T,
            originalText: String,
            source: DataSource,
            timestampMs: Long,
            confidence: ExtractionConfidence,
            reason: String
        ): ExtractedField<T> = ExtractedField(
            status = FieldStatus.IDENTIFIED,
            normalizedValue = value,
            originalText = originalText,
            source = source,
            extractedAtEpochMs = timestampMs,
            confidence = confidence,
            confidenceReason = reason
        )
    }
}

@Serializable
data class OfferExtractionResult(
    val amountCents: ExtractedField<Long>,
    val pickupDistanceMeters: ExtractedField<Int>,
    val pickupDurationSeconds: ExtractedField<Int>,
    val tripDistanceMeters: ExtractedField<Int>,
    val tripDurationSeconds: ExtractedField<Int>,
    val origin: ExtractedField<String>,
    val destination: ExtractedField<String>,
    val additionalInfo: ExtractedField<String>,
    val rawOriginalText: String,
    val normalizedTextLines: List<String>,
    val primarySource: DataSource,
    val extractedAtEpochMs: Long
) {
    val identifiedCoreFieldCount: Int
        get() = listOf(
            amountCents,
            pickupDistanceMeters,
            pickupDurationSeconds,
            tripDistanceMeters,
            tripDurationSeconds,
            origin,
            destination
        ).count { it.status == FieldStatus.IDENTIFIED }

    val isCompleteRead: Boolean
        get() = amountCents.status == FieldStatus.IDENTIFIED &&
            (pickupDistanceMeters.status == FieldStatus.IDENTIFIED || pickupDurationSeconds.status == FieldStatus.IDENTIFIED) &&
            (tripDistanceMeters.status == FieldStatus.IDENTIFIED || tripDurationSeconds.status == FieldStatus.IDENTIFIED) &&
            origin.status == FieldStatus.IDENTIFIED &&
            destination.status == FieldStatus.IDENTIFIED

    val missingCriticalFields: List<String>
        get() = buildList {
            if (amountCents.status != FieldStatus.IDENTIFIED) add("Valor da oferta")
            if (pickupDistanceMeters.status != FieldStatus.IDENTIFIED) add("Distância até embarque")
            if (pickupDurationSeconds.status != FieldStatus.IDENTIFIED) add("Tempo até embarque")
            if (tripDistanceMeters.status != FieldStatus.IDENTIFIED) add("Distância da viagem")
            if (tripDurationSeconds.status != FieldStatus.IDENTIFIED) add("Tempo da viagem")
            if (origin.status != FieldStatus.IDENTIFIED) add("Origem")
            if (destination.status != FieldStatus.IDENTIFIED) add("Destino")
        }
}
