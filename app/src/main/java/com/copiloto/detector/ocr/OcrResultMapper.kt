package com.copiloto.detector.ocr

import com.copiloto.detector.extraction.DataSource
import com.copiloto.detector.extraction.ExtractedField
import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.extraction.OfferExtractionResult
import com.copiloto.detector.extraction.OfferExtractor
import com.google.mlkit.vision.text.Text

class OcrResultMapper(
    private val offerExtractor: OfferExtractor = OfferExtractor()
) {

    fun mapMlKitTextToLines(visionText: Text): List<String> {
        // Preserve top-to-bottom, left-to-right visual reading order
        val sortedBlocks = visionText.textBlocks.sortedWith(
            compareBy<Text.TextBlock>(
                { it.boundingBox?.top ?: Int.MAX_VALUE },
                { it.boundingBox?.left ?: Int.MAX_VALUE }
            )
        )
        return sortedBlocks
            .flatMap { block ->
                block.lines.sortedWith(
                    compareBy(
                        { it.boundingBox?.top ?: Int.MAX_VALUE },
                        { it.boundingBox?.left ?: Int.MAX_VALUE }
                    )
                )
            }
            .map { it.text.trim() }
            .filter { it.isNotBlank() }
    }

    fun extractFromOcrLines(
        lines: List<String>,
        timestampMs: Long = System.currentTimeMillis()
    ): OfferExtractionResult {
        return offerExtractor.extract(
            rawTexts = lines,
            source = DataSource.OCR,
            timestampMs = timestampMs
        )
    }

    fun mergeMissingFields(
        accessibilityResult: OfferExtractionResult,
        ocrResult: OfferExtractionResult
    ): OfferExtractionResult {
        var complementedAny = false

        fun <T> pickField(
            primary: ExtractedField<T>,
            secondary: ExtractedField<T>
        ): ExtractedField<T> {
            return if (primary.status == FieldStatus.IDENTIFIED) {
                primary
            } else if (secondary.status == FieldStatus.IDENTIFIED) {
                complementedAny = true
                secondary.copy(source = DataSource.OCR)
            } else {
                primary
            }
        }

        val amount = pickField(accessibilityResult.amountCents, ocrResult.amountCents)
        val pickupDist = pickField(accessibilityResult.pickupDistanceMeters, ocrResult.pickupDistanceMeters)
        val pickupDur = pickField(accessibilityResult.pickupDurationSeconds, ocrResult.pickupDurationSeconds)
        val tripDist = pickField(accessibilityResult.tripDistanceMeters, ocrResult.tripDistanceMeters)
        val tripDur = pickField(accessibilityResult.tripDurationSeconds, ocrResult.tripDurationSeconds)
        val origin = pickField(accessibilityResult.origin, ocrResult.origin)
        val destination = pickField(accessibilityResult.destination, ocrResult.destination)
        val additional = pickField(accessibilityResult.additionalInfo, ocrResult.additionalInfo)

        val mergedSource = when {
            !complementedAny -> accessibilityResult.primarySource
            accessibilityResult.identifiedCoreFieldCount == 0 -> DataSource.OCR
            else -> DataSource.MERGED
        }

        val combinedRaw = buildString {
            append(accessibilityResult.rawOriginalText)
            if (ocrResult.rawOriginalText.isNotBlank()) {
                if (isNotEmpty()) append("\n--- OCR SECUNDÁRIO ---\n")
                append(ocrResult.rawOriginalText)
            }
        }

        return OfferExtractionResult(
            amountCents = amount,
            pickupDistanceMeters = pickupDist,
            pickupDurationSeconds = pickupDur,
            tripDistanceMeters = tripDist,
            tripDurationSeconds = tripDur,
            origin = origin,
            destination = destination,
            additionalInfo = additional,
            rawOriginalText = combinedRaw,
            normalizedTextLines = (accessibilityResult.normalizedTextLines + ocrResult.normalizedTextLines).distinct(),
            primarySource = mergedSource,
            extractedAtEpochMs = maxOf(accessibilityResult.extractedAtEpochMs, ocrResult.extractedAtEpochMs)
        )
    }
}
