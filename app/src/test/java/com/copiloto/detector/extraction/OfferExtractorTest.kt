package com.copiloto.detector.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferExtractorTest {

    private val extractor = OfferExtractor()

    @Test
    fun `parses Brazilian currency formats into exact centavos`() {
        val r1 = extractor.extract(listOf("UberX", "R$ 12,50", "5 min (1,2 km) até embarque"))
        assertEquals(FieldStatus.IDENTIFIED, r1.amountCents.status)
        assertEquals(1250L, r1.amountCents.normalizedValue)

        val r2 = extractor.extract(listOf("R$ 12.50", "10 min viagem"))
        assertEquals(FieldStatus.IDENTIFIED, r2.amountCents.status)
        assertEquals(1250L, r2.amountCents.normalizedValue)

        val r3 = extractor.extract(listOf("12,50", "8 min", "3,4 km viagem"))
        assertEquals(FieldStatus.IDENTIFIED, r3.amountCents.status)
        assertEquals(1250L, r3.amountCents.normalizedValue)

        val r4 = extractor.extract(listOf("Ganho: 12.5", "10 min", "4 km viagem"))
        assertEquals(FieldStatus.IDENTIFIED, r4.amountCents.status)
        assertEquals(1250L, r4.amountCents.normalizedValue)
    }

    @Test
    fun `ignores passenger rating and flags conflicting monetary values as inconclusive`() {
        val ratingOnly = extractor.extract(listOf("4.95 ★", "Passageiro verificado", "5 min"))
        assertEquals(FieldStatus.NOT_AVAILABLE, ratingOnly.amountCents.status)

        val conflicting = extractor.extract(listOf("R$ 14,00", "R$ 22,50", "10 min viagem"))
        assertEquals(FieldStatus.INCONCLUSIVE, conflicting.amountCents.status)
        assertNull(conflicting.amountCents.normalizedValue)
    }

    @Test
    fun `parses km and meters separately for pickup and trip`() {
        val result = extractor.extract(
            listOf(
                "UberX",
                "R$ 28,90",
                "3 min (850 m) até o embarque",
                "25 min (12 km) viagem",
                "Embarque: Av. Paulista, 1000",
                "Destino: Rua Augusta, 2500"
            )
        )

        assertEquals(FieldStatus.IDENTIFIED, result.pickupDistanceMeters.status)
        assertEquals(850, result.pickupDistanceMeters.normalizedValue)
        assertEquals(FieldStatus.IDENTIFIED, result.tripDistanceMeters.status)
        assertEquals(12000, result.tripDistanceMeters.normalizedValue)

        assertEquals(FieldStatus.IDENTIFIED, result.pickupDurationSeconds.status)
        assertEquals(180, result.pickupDurationSeconds.normalizedValue)
        assertEquals(FieldStatus.IDENTIFIED, result.tripDurationSeconds.status)
        assertEquals(1500, result.tripDurationSeconds.normalizedValue)
    }

    @Test
    fun `parses complex duration formats including hours and mmss`() {
        val result = extractor.extract(
            listOf(
                "R$ 85,00",
                "5 min. até embarque",
                "1 h 20 min. viagem",
                "00:35"
            )
        )
        assertEquals(FieldStatus.IDENTIFIED, result.pickupDurationSeconds.status)
        assertEquals(300, result.pickupDurationSeconds.normalizedValue)
        assertEquals(FieldStatus.IDENTIFIED, result.tripDurationSeconds.status)
        assertEquals(4800, result.tripDurationSeconds.normalizedValue)
    }

    @Test
    fun `normalizes multiline whitespace and handles missing or ambiguous data without guessing`() {
        val singleUnlabeled = extractor.extract(
            listOf(
                "  R$\u00A019,75  \n  1,5 km  ",
                "  Rua das Flores, 120  "
            )
        )
        assertEquals(FieldStatus.IDENTIFIED, singleUnlabeled.amountCents.status)
        assertEquals(1975L, singleUnlabeled.amountCents.normalizedValue)
        // Single unlabeled distance must NOT be guessed as pickup or trip
        assertEquals(FieldStatus.INCONCLUSIVE, singleUnlabeled.pickupDistanceMeters.status)
        assertEquals(FieldStatus.INCONCLUSIVE, singleUnlabeled.tripDistanceMeters.status)
        // Single address must NOT be guessed as origin or destination
        assertEquals(FieldStatus.INCONCLUSIVE, singleUnlabeled.origin.status)
        assertEquals(FieldStatus.INCONCLUSIVE, singleUnlabeled.destination.status)

        val emptyResult = extractor.extract(emptyList())
        assertEquals(FieldStatus.NOT_AVAILABLE, emptyResult.amountCents.status)
        assertEquals(FieldStatus.NOT_AVAILABLE, emptyResult.origin.status)
        assertTrue(emptyResult.missingCriticalFields.size == 7)
    }
}
