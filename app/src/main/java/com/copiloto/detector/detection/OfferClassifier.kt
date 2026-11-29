package com.copiloto.detector.detection

import kotlinx.serialization.Serializable

@Serializable
enum class EventClassification(val displayNamePt: String) {
    PROBABLE_OFFER("Oferta provável"),
    OFFER_IDENTIFIED("Oferta identificada"),
    OFFER_UPDATED("Atualização de oferta"),
    DUPLICATE_EVENT("Evento repetido"),
    OFFER_DISMISSED("Oferta desapareceu"),
    NON_OFFER_UI_CHANGE("Alteração de interface sem oferta"),
    INSUFFICIENT_DATA("Dados insuficientes"),
    INCONCLUSIVE_EVENT("Evento inconclusivo")
}

@Serializable
enum class OfferLifecycleState(val displayNamePt: String) {
    IDLE("Aguardando"),
    POSSIBLE_OFFER("Possível oferta"),
    OFFER_IDENTIFIED("Oferta identificada"),
    OFFER_UPDATED("Oferta atualizada"),
    OFFER_DISMISSED("Oferta desaparecida")
}

data class DetectionCriteriaConfig(
    val minScoreForProbableOffer: Int = 3,
    val minScoreForIdentifiedOffer: Int = 6,
    val duplicateBurstWindowMs: Long = 8_000L,
    val activeOfferWindowMs: Long = 45_000L,
    val dismissalGraceEvents: Int = 2,
    val strongOfferKeywords: List<String> = listOf(
        "aceitar", "radar de viagens", "uberx", "comfort", "black",
        "uber moto", "flash", "exclusivo", "prioridade", "viagem",
        "corrida", "embarque", "desembarque"
    )
)

data class SignalEvaluation(
    val score: Int,
    val hasMoneySignal: Boolean,
    val hasDistanceSignal: Boolean,
    val hasDurationSignal: Boolean,
    val hasRouteSignal: Boolean,
    val hasOfferKeywordSignal: Boolean,
    val matchedSignals: List<String>
)
