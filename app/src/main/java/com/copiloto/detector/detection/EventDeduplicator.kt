package com.copiloto.detector.detection

import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.extraction.OfferExtractionResult

sealed class DeduplicationDecision {
    data object NewOffer : DeduplicationDecision()
    data class ExactDuplicate(val existingOfferId: Long) : DeduplicationDecision()
    data class OfferEnrichedOrUpdated(
        val existingOfferId: Long,
        val reason: String
    ) : DeduplicationDecision()
    data class UncertainSeparateRecord(val reason: String) : DeduplicationDecision()
}

data class ActiveOfferSnapshot(
    val offerId: Long,
    val fingerprint: OfferFingerprint,
    val extraction: OfferExtractionResult,
    val firstSeenEpochMs: Long,
    val lastSeenEpochMs: Long
)

class EventDeduplicator(
    private val config: DetectionCriteriaConfig = DetectionCriteriaConfig()
) {
    private var lastOffer: ActiveOfferSnapshot? = null

    fun evaluate(
        extraction: OfferExtractionResult,
        fingerprint: OfferFingerprint,
        nowEpochMs: Long
    ): DeduplicationDecision {
        val previous = lastOffer ?: return DeduplicationDecision.NewOffer

        val elapsedSinceLastSeen = nowEpochMs - previous.lastSeenEpochMs
        if (elapsedSinceLastSeen > config.activeOfferWindowMs) {
            return DeduplicationDecision.NewOffer
        }

        // Exact hash match inside active window -> duplicate event
        if (fingerprint.fullHash == previous.fingerprint.fullHash) {
            return DeduplicationDecision.ExactDuplicate(previous.offerId)
        }

        // If previous or current lacks sufficient multi-field identity, do NOT blindly merge two offers
        // even if they share the same monetary value!
        if (!fingerprint.hasSufficientIdentity || !previous.fingerprint.hasSufficientIdentity) {
            val prevAmount = previous.extraction.amountCents.normalizedValue
            val currAmount = extraction.amountCents.normalizedValue
            return if (prevAmount != null && currAmount != null && prevAmount == currAmount &&
                elapsedSinceLastSeen <= config.duplicateBurstWindowMs
            ) {
                DeduplicationDecision.UncertainSeparateRecord(
                    "Mesmo valor (centavos=$currAmount) em janela curta, mas sem métricas/rota suficientes para confirmar mesma oferta"
                )
            } else {
                DeduplicationDecision.NewOffer
            }
        }

        // Compare individual identified fields
        val prevAmt = previous.extraction.amountCents.normalizedValue
        val currAmt = extraction.amountCents.normalizedValue
        val prevOrig = previous.extraction.origin.normalizedValue?.lowercase()?.trim()
        val currOrig = extraction.origin.normalizedValue?.lowercase()?.trim()
        val prevDest = previous.extraction.destination.normalizedValue?.lowercase()?.trim()
        val currDest = extraction.destination.normalizedValue?.lowercase()?.trim()
        val prevTripDist = previous.extraction.tripDistanceMeters.normalizedValue
        val currTripDist = extraction.tripDistanceMeters.normalizedValue
        val prevPickupDist = previous.extraction.pickupDistanceMeters.normalizedValue
        val currPickupDist = extraction.pickupDistanceMeters.normalizedValue

        // Check explicit conflict (different route or different distances -> distinct offer even if same price!)
        val hasRouteConflict = (prevOrig != null && currOrig != null && prevOrig != currOrig) ||
            (prevDest != null && currDest != null && prevDest != currDest)

        val hasDistanceConflict = (prevTripDist != null && currTripDist != null &&
            kotlin.math.abs(prevTripDist - currTripDist) > 200) ||
            (prevPickupDist != null && currPickupDist != null &&
                kotlin.math.abs(prevPickupDist - currPickupDist) > 200)

        if (hasRouteConflict || hasDistanceConflict) {
            return DeduplicationDecision.NewOffer
        }

        // Same route/metrics but additional fields became available (e.g., OCR or second frame) or fare updated
        val sameRoute = (prevOrig != null && prevOrig == currOrig) || (prevDest != null && prevDest == currDest)
        val sameMetrics = (prevTripDist != null && prevTripDist == currTripDist) ||
            (prevPickupDist != null && prevPickupDist == currPickupDist)

        if (sameRoute || sameMetrics) {
            if (prevAmt == currAmt) {
                val gainedFields = extraction.identifiedCoreFieldCount > previous.extraction.identifiedCoreFieldCount
                return if (gainedFields) {
                    DeduplicationDecision.OfferEnrichedOrUpdated(
                        existingOfferId = previous.offerId,
                        reason = "Mesma oferta enriquecida com novos campos (${extraction.identifiedCoreFieldCount} vs ${previous.extraction.identifiedCoreFieldCount})"
                    )
                } else {
                    DeduplicationDecision.ExactDuplicate(previous.offerId)
                }
            } else if (prevAmt != null && currAmt != null && sameRoute && sameMetrics) {
                return DeduplicationDecision.OfferEnrichedOrUpdated(
                    existingOfferId = previous.offerId,
                    reason = "Valor atualizado para a mesma rota e distâncias"
                )
            }
        }

        // Same price inside burst window with identical normalized lines except minor UI noise -> duplicate
        val overlapRatio = lineOverlapRatio(previous.extraction.normalizedTextLines, extraction.normalizedTextLines)
        if (overlapRatio >= 0.85 && elapsedSinceLastSeen <= config.duplicateBurstWindowMs) {
            return DeduplicationDecision.ExactDuplicate(previous.offerId)
        }

        return DeduplicationDecision.NewOffer
    }

    fun recordActiveOffer(
        offerId: Long,
        fingerprint: OfferFingerprint,
        extraction: OfferExtractionResult,
        nowEpochMs: Long
    ) {
        val firstSeen = if (lastOffer?.offerId == offerId) {
            lastOffer?.firstSeenEpochMs ?: nowEpochMs
        } else {
            nowEpochMs
        }
        lastOffer = ActiveOfferSnapshot(
            offerId = offerId,
            fingerprint = fingerprint,
            extraction = extraction,
            firstSeenEpochMs = firstSeen,
            lastSeenEpochMs = nowEpochMs
        )
    }

    fun markOfferDismissed() {
        lastOffer = null
    }

    fun currentActiveOffer(): ActiveOfferSnapshot? = lastOffer

    private fun lineOverlapRatio(a: List<String>, b: List<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val setA = a.map { it.lowercase() }.toSet()
        val setB = b.map { it.lowercase() }.toSet()
        val intersection = setA.intersect(setB).size.toDouble()
        val union = setA.union(setB).size.toDouble()
        return if (union == 0.0) 0.0 else intersection / union
    }
}
