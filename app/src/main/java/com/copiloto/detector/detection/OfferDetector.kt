package com.copiloto.detector.detection

import com.copiloto.detector.extraction.FieldStatus
import com.copiloto.detector.extraction.OfferExtractionResult

data class DetectionOutcome(
    val classification: EventClassification,
    val lifecycleState: OfferLifecycleState,
    val signalEvaluation: SignalEvaluation,
    val fingerprint: OfferFingerprint,
    val deduplicationDecision: DeduplicationDecision?,
    val associatedOfferId: Long?,
    val diagnosticReason: String
)

class OfferDetector(
    private val config: DetectionCriteriaConfig = DetectionCriteriaConfig(),
    private val deduplicator: EventDeduplicator = EventDeduplicator(config)
) {
    private var currentState: OfferLifecycleState = OfferLifecycleState.IDLE
    private var consecutiveNonOfferEvents: Int = 0

    fun getCurrentState(): OfferLifecycleState = currentState

    fun onServiceInterruptedOrWindowLost(reason: String): DetectionOutcome {
        val previousState = currentState
        val previousOfferId = deduplicator.currentActiveOffer()?.offerId
        deduplicator.markOfferDismissed()
        consecutiveNonOfferEvents = 0
        currentState = if (previousState in setOf(
                OfferLifecycleState.POSSIBLE_OFFER,
                OfferLifecycleState.OFFER_IDENTIFIED,
                OfferLifecycleState.OFFER_UPDATED
            )
        ) {
            OfferLifecycleState.OFFER_DISMISSED
        } else {
            OfferLifecycleState.IDLE
        }

        val emptySignal = SignalEvaluation(
            score = 0,
            hasMoneySignal = false,
            hasDistanceSignal = false,
            hasDurationSignal = false,
            hasRouteSignal = false,
            hasOfferKeywordSignal = false,
            matchedSignals = emptyList()
        )
        return DetectionOutcome(
            classification = if (currentState == OfferLifecycleState.OFFER_DISMISSED) {
                EventClassification.OFFER_DISMISSED
            } else {
                EventClassification.NON_OFFER_UI_CHANGE
            },
            lifecycleState = currentState,
            signalEvaluation = emptySignal,
            fingerprint = OfferFingerprint("", "", false, reason),
            deduplicationDecision = null,
            associatedOfferId = previousOfferId,
            diagnosticReason = reason
        )
    }

    fun evaluate(
        extraction: OfferExtractionResult,
        elementStructureSignature: String = "",
        nowEpochMs: Long = System.currentTimeMillis(),
        allocateOfferId: (() -> Long)? = null
    ): DetectionOutcome {
        val lines = extraction.normalizedTextLines
        if (lines.isEmpty()) {
            return handleNoOfferEvidence(
                classification = EventClassification.INSUFFICIENT_DATA,
                reason = "Árvore sem textos legíveis",
                extraction = extraction,
                elementStructureSignature = elementStructureSignature
            )
        }

        val signals = evaluateSignals(extraction)
        val fingerprint = OfferFingerprintGenerator.generate(extraction, elementStructureSignature)

        // Never classify a single isolated monetary value or single word as a probable offer!
        val hasCorroboratingOfferCue = signals.hasDistanceSignal ||
            signals.hasDurationSignal ||
            signals.hasRouteSignal ||
            signals.hasOfferKeywordSignal

        if (signals.score < config.minScoreForProbableOffer || !hasCorroboratingOfferCue) {
            val isAmbiguousSingleCue = signals.hasMoneySignal && !hasCorroboratingOfferCue
            val classification = if (isAmbiguousSingleCue) {
                EventClassification.INCONCLUSIVE_EVENT
            } else {
                EventClassification.NON_OFFER_UI_CHANGE
            }
            return handleNoOfferEvidence(
                classification = classification,
                reason = "Sinais insuficientes ou isolados (score=${signals.score}): ${signals.matchedSignals.joinToString()}",
                extraction = extraction,
                elementStructureSignature = elementStructureSignature,
                signals = signals,
                fingerprint = fingerprint
            )
        }

        consecutiveNonOfferEvents = 0

        val isStrongOffer = signals.score >= config.minScoreForIdentifiedOffer &&
            signals.hasMoneySignal &&
            (signals.hasDistanceSignal || signals.hasDurationSignal)

        val decision = deduplicator.evaluate(extraction, fingerprint, nowEpochMs)

        return when (decision) {
            is DeduplicationDecision.ExactDuplicate -> {
                DetectionOutcome(
                    classification = EventClassification.DUPLICATE_EVENT,
                    lifecycleState = currentState,
                    signalEvaluation = signals,
                    fingerprint = fingerprint,
                    deduplicationDecision = decision,
                    associatedOfferId = decision.existingOfferId,
                    diagnosticReason = "Evento repetido da oferta #${decision.existingOfferId}"
                )
            }
            is DeduplicationDecision.OfferEnrichedOrUpdated -> {
                currentState = OfferLifecycleState.OFFER_UPDATED
                deduplicator.recordActiveOffer(decision.existingOfferId, fingerprint, extraction, nowEpochMs)
                DetectionOutcome(
                    classification = EventClassification.OFFER_UPDATED,
                    lifecycleState = currentState,
                    signalEvaluation = signals,
                    fingerprint = fingerprint,
                    deduplicationDecision = decision,
                    associatedOfferId = decision.existingOfferId,
                    diagnosticReason = decision.reason
                )
            }
            is DeduplicationDecision.UncertainSeparateRecord -> {
                val newId = allocateOfferId?.invoke() ?: nowEpochMs
                currentState = OfferLifecycleState.POSSIBLE_OFFER
                deduplicator.recordActiveOffer(newId, fingerprint, extraction, nowEpochMs)
                DetectionOutcome(
                    classification = EventClassification.PROBABLE_OFFER,
                    lifecycleState = currentState,
                    signalEvaluation = signals,
                    fingerprint = fingerprint,
                    deduplicationDecision = decision,
                    associatedOfferId = newId,
                    diagnosticReason = decision.reason
                )
            }
            is DeduplicationDecision.NewOffer -> {
                val newId = allocateOfferId?.invoke() ?: nowEpochMs
                currentState = if (isStrongOffer) {
                    OfferLifecycleState.OFFER_IDENTIFIED
                } else {
                    OfferLifecycleState.POSSIBLE_OFFER
                }
                val classification = if (isStrongOffer) {
                    EventClassification.OFFER_IDENTIFIED
                } else {
                    EventClassification.PROBABLE_OFFER
                }
                deduplicator.recordActiveOffer(newId, fingerprint, extraction, nowEpochMs)
                DetectionOutcome(
                    classification = classification,
                    lifecycleState = currentState,
                    signalEvaluation = signals,
                    fingerprint = fingerprint,
                    deduplicationDecision = decision,
                    associatedOfferId = newId,
                    diagnosticReason = "Sinais detectados (score=${signals.score}): ${signals.matchedSignals.joinToString()}"
                )
            }
        }
    }

    private fun handleNoOfferEvidence(
        classification: EventClassification,
        reason: String,
        extraction: OfferExtractionResult,
        elementStructureSignature: String,
        signals: SignalEvaluation = SignalEvaluation(0, false, false, false, false, false, emptyList()),
        fingerprint: OfferFingerprint = OfferFingerprintGenerator.generate(extraction, elementStructureSignature)
    ): DetectionOutcome {
        val wasTrackingOffer = currentState in setOf(
            OfferLifecycleState.POSSIBLE_OFFER,
            OfferLifecycleState.OFFER_IDENTIFIED,
            OfferLifecycleState.OFFER_UPDATED
        )
        if (wasTrackingOffer) {
            consecutiveNonOfferEvents++
            if (consecutiveNonOfferEvents >= config.dismissalGraceEvents) {
                val previousOfferId = deduplicator.currentActiveOffer()?.offerId
                deduplicator.markOfferDismissed()
                currentState = OfferLifecycleState.OFFER_DISMISSED
                consecutiveNonOfferEvents = 0
                return DetectionOutcome(
                    classification = EventClassification.OFFER_DISMISSED,
                    lifecycleState = currentState,
                    signalEvaluation = signals,
                    fingerprint = fingerprint,
                    deduplicationDecision = null,
                    associatedOfferId = previousOfferId,
                    diagnosticReason = "Oferta deixou de ser exibida na janela monitorada (sem inferência de ação do motorista)"
                )
            }
        } else if (currentState == OfferLifecycleState.OFFER_DISMISSED) {
            currentState = OfferLifecycleState.IDLE
        }

        return DetectionOutcome(
            classification = classification,
            lifecycleState = currentState,
            signalEvaluation = signals,
            fingerprint = fingerprint,
            deduplicationDecision = null,
            associatedOfferId = deduplicator.currentActiveOffer()?.offerId,
            diagnosticReason = reason
        )
    }

    fun evaluateSignals(extraction: OfferExtractionResult): SignalEvaluation {
        var score = 0
        val matched = mutableListOf<String>()

        val hasMoney = extraction.amountCents.status == FieldStatus.IDENTIFIED ||
            extraction.amountCents.status == FieldStatus.INCONCLUSIVE && extraction.amountCents.originalText?.contains("R$") == true
        if (extraction.amountCents.status == FieldStatus.IDENTIFIED) {
            score += 3
            matched.add("valor_monetario")
        } else if (hasMoney) {
            score += 2
            matched.add("valor_monetario_inconclusivo")
        }

        val hasDistance = extraction.pickupDistanceMeters.status == FieldStatus.IDENTIFIED ||
            extraction.tripDistanceMeters.status == FieldStatus.IDENTIFIED ||
            extraction.pickupDistanceMeters.originalText != null
        if (extraction.pickupDistanceMeters.status == FieldStatus.IDENTIFIED ||
            extraction.tripDistanceMeters.status == FieldStatus.IDENTIFIED
        ) {
            score += 2
            matched.add("distancia")
        } else if (hasDistance) {
            score += 1
            matched.add("distancia_inconclusiva")
        }

        val hasDuration = extraction.pickupDurationSeconds.status == FieldStatus.IDENTIFIED ||
            extraction.tripDurationSeconds.status == FieldStatus.IDENTIFIED ||
            extraction.pickupDurationSeconds.originalText != null
        if (extraction.pickupDurationSeconds.status == FieldStatus.IDENTIFIED ||
            extraction.tripDurationSeconds.status == FieldStatus.IDENTIFIED
        ) {
            score += 2
            matched.add("tempo")
        } else if (hasDuration) {
            score += 1
            matched.add("tempo_inconclusivo")
        }

        val hasRoute = extraction.origin.status == FieldStatus.IDENTIFIED ||
            extraction.destination.status == FieldStatus.IDENTIFIED
        if (extraction.origin.status == FieldStatus.IDENTIFIED && extraction.destination.status == FieldStatus.IDENTIFIED) {
            score += 2
            matched.add("origem_destino")
        } else if (hasRoute || extraction.origin.status == FieldStatus.INCONCLUSIVE) {
            score += 1
            matched.add("referencia_endereco")
        }

        val joinedLower = extraction.normalizedTextLines.joinToString(" ").lowercase()
        val matchedKeywords = config.strongOfferKeywords.filter { joinedLower.contains(it) }
        val hasKeywords = matchedKeywords.isNotEmpty()
        if (hasKeywords) {
            score += if (matchedKeywords.size >= 2) 2 else 1
            matched.add("palavras_chave(${matchedKeywords.take(3).joinToString(",")})")
        }

        return SignalEvaluation(
            score = score,
            hasMoneySignal = hasMoney,
            hasDistanceSignal = hasDistance,
            hasDurationSignal = hasDuration,
            hasRouteSignal = hasRoute,
            hasOfferKeywordSignal = hasKeywords,
            matchedSignals = matched
        )
    }
}
