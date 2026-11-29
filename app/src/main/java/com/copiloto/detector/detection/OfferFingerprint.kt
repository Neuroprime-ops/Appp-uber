package com.copiloto.detector.detection

import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.extraction.OfferExtractionResult
import java.security.MessageDigest

data class OfferFingerprint(
    val fullHash: String,
    val structuralKey: String,
    val hasSufficientIdentity: Boolean,
    val identityStrengthReason: String
)

object OfferFingerprintGenerator {

    fun generate(
        extraction: OfferExtractionResult,
        elementStructureSignature: String = ""
    ): OfferFingerprint {
        val amount = if (extraction.amountCents.status == FieldStatus.IDENTIFIED) {
            extraction.amountCents.normalizedValue?.toString()
        } else null

        val pickupDist = if (extraction.pickupDistanceMeters.status == FieldStatus.IDENTIFIED) {
            extraction.pickupDistanceMeters.normalizedValue?.toString()
        } else null

        val pickupDur = if (extraction.pickupDurationSeconds.status == FieldStatus.IDENTIFIED) {
            extraction.pickupDurationSeconds.normalizedValue?.toString()
        } else null

        val tripDist = if (extraction.tripDistanceMeters.status == FieldStatus.IDENTIFIED) {
            extraction.tripDistanceMeters.normalizedValue?.toString()
        } else null

        val tripDur = if (extraction.tripDurationSeconds.status == FieldStatus.IDENTIFIED) {
            extraction.tripDurationSeconds.normalizedValue?.toString()
        } else null

        val origin = if (extraction.origin.status == FieldStatus.IDENTIFIED) {
            extraction.origin.normalizedValue?.lowercase()?.trim()
        } else null

        val destination = if (extraction.destination.status == FieldStatus.IDENTIFIED) {
            extraction.destination.normalizedValue?.lowercase()?.trim()
        } else null

        val identifiedDimensions = listOfNotNull(
            amount, pickupDist, pickupDur, tripDist, tripDur, origin, destination
        ).size

        // Never depend solely on monetary value to identify an offer!
        val hasRouteOrMetrics = (pickupDist != null || tripDist != null || pickupDur != null || tripDur != null) ||
            (origin != null || destination != null)

        val normalizedBody = extraction.normalizedTextLines
            .filterNot { it.matches(Regex("""^\d{2}:\d{2}$""")) } // exclude countdown timer ticks from identity!
            .joinToString("|") { it.lowercase() }

        val structuralKey = listOf(
            "amt=${amount ?: "?"}",
            "pd=${pickupDist ?: "?"}",
            "pt=${pickupDur ?: "?"}",
            "td=${tripDist ?: "?"}",
            "tt=${tripDur ?: "?"}",
            "org=${origin ?: "?"}",
            "dst=${destination ?: "?"}",
            "sig=${elementStructureSignature.take(64)}"
        ).joinToString(";")

        val fullInput = "$structuralKey||$normalizedBody"
        val hash = sha256(fullInput)

        val hasSufficientIdentity = identifiedDimensions >= 2 && hasRouteOrMetrics
        val reason = when {
            hasSufficientIdentity -> "Identidade composta por $identifiedDimensions dimensões (valor + métricas/rota)"
            amount != null && !hasRouteOrMetrics -> "Apenas valor monetário identificado; insuficiente para deduplicação segura"
            normalizedBody.isNotBlank() -> "Identidade parcial baseada em texto normalizado ($identifiedDimensions campos)"
            else -> "Sem elementos suficientes para gerar fingerprint confiável"
        }

        return OfferFingerprint(
            fullHash = hash,
            structuralKey = structuralKey,
            hasSufficientIdentity = hasSufficientIdentity,
            identityStrengthReason = reason
        )
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }
}
