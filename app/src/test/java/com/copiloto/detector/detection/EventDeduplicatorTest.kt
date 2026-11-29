package com.copiloto.detector.detection

import com.copiloto.detector.extraction.OfferExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventDeduplicatorTest {

    private val extractor = OfferExtractor()

    @Test
    fun `detects repeated event even when countdown timer ticks`() {
        val detector = OfferDetector()
        val frame1 = extractor.extract(
            listOf(
                "UberX",
                "R$ 21,50",
                "4 min (1,1 km) até o embarque",
                "16 min (7,4 km) viagem",
                "00:15"
            )
        )
        val out1 = detector.evaluate(frame1, nowEpochMs = 10_000L, allocateOfferId = { 101L })
        assertEquals(EventClassification.OFFER_IDENTIFIED, out1.classification)

        val frame2 = extractor.extract(
            listOf(
                "UberX",
                "R$ 21,50",
                "4 min (1,1 km) até o embarque",
                "16 min (7,4 km) viagem",
                "00:14"
            )
        )
        val out2 = detector.evaluate(frame2, nowEpochMs = 11_000L, allocateOfferId = { 102L })
        assertEquals(EventClassification.DUPLICATE_EVENT, out2.classification)
        assertEquals(101L, out2.associatedOfferId)
    }

    @Test
    fun `marks enriched offer as OFFER_UPDATED when additional fields appear`() {
        val detector = OfferDetector()
        val partial = extractor.extract(
            listOf(
                "UberX",
                "R$ 21,50",
                "4 min (1,1 km) até o embarque",
                "16 min (7,4 km) viagem"
            )
        )
        val out1 = detector.evaluate(partial, nowEpochMs = 10_000L, allocateOfferId = { 201L })
        assertEquals(EventClassification.OFFER_IDENTIFIED, out1.classification)

        val enriched = extractor.extract(
            listOf(
                "UberX",
                "R$ 21,50",
                "4 min (1,1 km) até o embarque",
                "16 min (7,4 km) viagem",
                "Embarque: Av. Brasil, 500",
                "Destino: Rua Haddock Lobo, 300"
            )
        )
        val out2 = detector.evaluate(enriched, nowEpochMs = 10_500L, allocateOfferId = { 202L })
        assertEquals(EventClassification.OFFER_UPDATED, out2.classification)
        assertEquals(201L, out2.associatedOfferId)
    }

    @Test
    fun `does not merge two distinct offers that happen to have the same price`() {
        val detector = OfferDetector()
        val offerA = extractor.extract(
            listOf(
                "UberX",
                "R$ 18,50",
                "3 min (900 m) até o embarque",
                "12 min (5,2 km) viagem",
                "Embarque: Av. Paulista, 100",
                "Destino: Rua Augusta, 200"
            )
        )
        val outA = detector.evaluate(offerA, nowEpochMs = 10_000L, allocateOfferId = { 301L })
        assertEquals(EventClassification.OFFER_IDENTIFIED, outA.classification)

        val offerB = extractor.extract(
            listOf(
                "UberX",
                "R$ 18,50",
                "6 min (2,4 km) até o embarque",
                "20 min (9,8 km) viagem",
                "Embarque: Av. Faria Lima, 1500",
                "Destino: Av. Rebouças, 800"
            )
        )
        val outB = detector.evaluate(offerB, nowEpochMs = 15_000L, allocateOfferId = { 302L })
        assertEquals(EventClassification.OFFER_IDENTIFIED, outB.classification)
        assertNotEquals(outA.associatedOfferId, outB.associatedOfferId)
    }

    @Test
    fun `records uncertainty instead of merging when fingerprint identity is insufficient`() {
        val deduplicator = EventDeduplicator()
        val offer1 = extractor.extract(listOf("UberX", "R$ 15,00"))
        val fp1 = OfferFingerprintGenerator.generate(offer1)
        deduplicator.recordActiveOffer(1L, fp1, offer1, 10_000L)

        val offer2 = extractor.extract(listOf("Comfort", "R$ 15,00"))
        val fp2 = OfferFingerprintGenerator.generate(offer2)
        val decision = deduplicator.evaluate(offer2, fp2, 12_000L)
        assertTrue(decision is DeduplicationDecision.UncertainSeparateRecord)
    }
}
