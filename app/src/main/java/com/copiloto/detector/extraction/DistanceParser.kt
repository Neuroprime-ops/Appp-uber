package com.copiloto.detector.extraction

import java.math.BigDecimal

enum class SegmentRole {
    PICKUP,
    TRIP,
    UNKNOWN
}

data class DistanceMatch(
    val meters: Int,
    val originalText: String,
    val lineIndex: Int,
    val roleHint: SegmentRole
)

object DistanceParser {

    // Matches 1 km, 1,5 km, 1.5 km, 850 m, 12 km (avoiding "min")
    private val distanceRegex = Regex(
        """(\d{1,4}(?:[.,]\d{1,2})?)\s*(km|m)(?![a-zA-Z])""",
        RegexOption.IGNORE_CASE
    )

    private val pickupCues = listOf(
        "até o embarque", "ate o embarque", "até embarque", "ate embarque",
        "de distância", "de distancia", "embarque", "passageiro", "buscar", "chegada"
    )

    private val tripCues = listOf(
        "viagem", "corrida", "trajeto", "deslocamento total", "destino", "percurso", "total"
    )

    fun findAllMatches(lines: List<String>): List<DistanceMatch> {
        val matches = mutableListOf<DistanceMatch>()
        lines.forEachIndexed { idx, line ->
            val lower = line.lowercase()
            val role = inferLineRole(lower)
            for (match in distanceRegex.findAll(line)) {
                val numberStr = match.groupValues[1].replace(',', '.')
                val unit = match.groupValues[2].lowercase()
                val meters = try {
                    val value = BigDecimal(numberStr)
                    when (unit) {
                        "km" -> value.multiply(BigDecimal(1000)).toInt()
                        "m" -> value.toInt()
                        else -> null
                    }
                } catch (_: Exception) {
                    null
                }
                if (meters != null && meters > 0) {
                    matches.add(
                        DistanceMatch(
                            meters = meters,
                            originalText = match.value.trim(),
                            lineIndex = idx,
                            roleHint = role
                        )
                    )
                }
            }
        }
        return matches
    }

    private fun inferLineRole(lowerLine: String): SegmentRole {
        val hasPickup = pickupCues.any { lowerLine.contains(it) }
        val hasTrip = tripCues.any { lowerLine.contains(it) }
        return when {
            hasPickup && !hasTrip -> SegmentRole.PICKUP
            hasTrip && !hasPickup -> SegmentRole.TRIP
            else -> SegmentRole.UNKNOWN
        }
    }

    fun formatMeters(meters: Int): String {
        return if (meters < 1000) {
            "$meters m"
        } else {
            val kmTenths = (meters + 50) / 100
            val whole = kmTenths / 10
            val frac = kmTenths % 10
            if (frac == 0) "$whole km" else "$whole,$frac km"
        }
    }
}
