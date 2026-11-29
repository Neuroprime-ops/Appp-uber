package com.copiloto.detector.detection

import com.copiloto.detector.extraction.OfferExtractor
import org.junit.Assert.assertEquals
import org.junit.Test

class OfferDetectorTest {

    private val extractor = OfferExtractor()

    @Test
    fun `classifies complete offer as OFFER_IDENTIFIED and transitions lifecycle`() {
        val detector = OfferDetector()
        assertEquals(OfferLifecycleState.IDLE, detector.getCurrentState())

        val extraction = extractor.extract(
            listOf(
                "UberX",
                "R$ 24,80",
                "4 min (1,2 km) até o embarque",
                "19 min (9,6 km) viagem",
                "Embarque: Av. Paulista, 1578",
                "Destino: Rua Vergueiro, 3185",
                "Aceitar"
            )
        )

        val outcome = detector.evaluate(extraction, nowEpochMs = 1_000L)
        assertEquals(EventClassification.OFFER_IDENTIFIED, outcome.classification)
        assertEquals(OfferLifecycleState.OFFER_IDENTIFIED, outcome.lifecycleState)
    }

    @Test
    fun `classifies partial evidence as PROBABLE_OFFER and single ambiguous money as INCONCLUSIVE_EVENT`() {
        val detector = OfferDetector()

        val partial = extractor.extract(
            listOf(
                "UberX",
                "R$ 16,00",
                "Aceitar"
            )
        )
        val partialOutcome = detector.evaluate(partial, nowEpochMs = 1_000L)
        assertEquals(EventClassification.PROBABLE_OFFER, partialOutcome.classification)
        assertEquals(OfferLifecycleState.POSSIBLE_OFFER, partialOutcome.lifecycleState)

        val detector2 = OfferDetector()
        val ambiguous = extractor.extract(listOf("R$ 15,00", "Resumo"))
        val ambiguousOutcome = detector2.evaluate(ambiguous, nowEpochMs = 1_000L)
        assertEquals(EventClassification.INCONCLUSIVE_EVENT, ambiguousOutcome.classification)
    }

    @Test
    fun `classifies irrelevant UI screen change and transitions to OFFER_DISMISSED after grace events`() {
        val detector = OfferDetector()
        val offer = extractor.extract(
            listOf(
                "UberX",
                "R$ 32,00",
                "5 min (1,5 km) até o embarque",
                "20 min (11 km) viagem"
            )
        )
        val identified = detector.evaluate(offer, nowEpochMs = 1_000L)
        assertEquals(EventClassification.OFFER_IDENTIFIED, identified.classification)

        val mapScreen1 = extractor.extract(listOf("Você está online", "Procurando viagens"))
        val nonOffer = detector.evaluate(mapScreen1, nowEpochMs = 2_000L)
        assertEquals(EventClassification.NON_OFFER_UI_CHANGE, nonOffer.classification)

        val mapScreen2 = extractor.extract(listOf("Você está online", "Procurando viagens"))
        val dismissed = detector.evaluate(mapScreen2, nowEpochMs = 3_000L)
        assertEquals(EventClassification.OFFER_DISMISSED, dismissed.classification)
        assertEquals(OfferLifecycleState.OFFER_DISMISSED, dismissed.lifecycleState)
    }

    @Test
    fun `empty text yields INSUFFICIENT_DATA`() {
        val detector = OfferDetector()
        val empty = extractor.extract(emptyList())
        val outcome = detector.evaluate(empty, nowEpochMs = 1_000L)
        assertEquals(EventClassification.INSUFFICIENT_DATA, outcome.classification)
    }
}
