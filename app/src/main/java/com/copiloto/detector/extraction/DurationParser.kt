package com.copiloto.detector.extraction

data class DurationMatch(
    val seconds: Int,
    val originalText: String,
    val lineIndex: Int,
    val roleHint: SegmentRole
)

object DurationParser {

    // Matches "1 h 20 min", "1h 20min.", "1h20min"
    private val hoursAndMinutesRegex = Regex(
        """(\d{1,2})\s*h(?:oras?)?\s*(\d{1,2})\s*min(?:utos?)?\.?""",
        RegexOption.IGNORE_CASE
    )

    // Matches "2 horas", "1 h", "1h."
    private val hoursOnlyRegex = Regex(
        """(\d{1,2})\s*h(?:oras?)?\.?(?![a-zA-Z0-9])""",
        RegexOption.IGNORE_CASE
    )

    // Matches "5 min.", "10 minutos", "5m" (when clearly minute token with min)
    private val minutesRegex = Regex(
        """(\d{1,3})\s*min(?:utos?)?\.?(?![a-zA-Z])""",
        RegexOption.IGNORE_CASE
    )

    // Matches "00:35" or "01:20"
    private val colonDurationRegex = Regex(
        """(?<![\d:])(\d{2}):(\d{2})(?![\d:])"""
    )

    private val pickupCues = listOf(
        "até o embarque", "ate o embarque", "até embarque", "ate embarque",
        "de distância", "de distancia", "embarque", "passageiro", "buscar", "chegada"
    )

    private val tripCues = listOf(
        "viagem", "corrida", "trajeto", "duração", "duracao", "destino", "percurso", "total"
    )

    fun findAllMatches(lines: List<String>): List<DurationMatch> {
        val matches = mutableListOf<DurationMatch>()

        lines.forEachIndexed { idx, line ->
            val lower = line.lowercase()
            val role = inferLineRole(lower)
            val occupiedRanges = mutableListOf<IntRange>()

            for (match in hoursAndMinutesRegex.findAll(line)) {
                val hours = match.groupValues[1].toIntOrNull() ?: continue
                val mins = match.groupValues[2].toIntOrNull() ?: continue
                val totalSec = (hours * 3600) + (mins * 60)
                if (totalSec > 0) {
                    occupiedRanges.add(match.range)
                    matches.add(
                        DurationMatch(
                            seconds = totalSec,
                            originalText = match.value.trim(),
                            lineIndex = idx,
                            roleHint = role
                        )
                    )
                }
            }

            for (match in hoursOnlyRegex.findAll(line)) {
                if (occupiedRanges.any { it.overlaps(match.range) }) continue
                val hours = match.groupValues[1].toIntOrNull() ?: continue
                if (hours in 1..24) {
                    occupiedRanges.add(match.range)
                    matches.add(
                        DurationMatch(
                            seconds = hours * 3600,
                            originalText = match.value.trim(),
                            lineIndex = idx,
                            roleHint = role
                        )
                    )
                }
            }

            for (match in minutesRegex.findAll(line)) {
                if (occupiedRanges.any { it.overlaps(match.range) }) continue
                val mins = match.groupValues[1].toIntOrNull() ?: continue
                if (mins > 0) {
                    occupiedRanges.add(match.range)
                    matches.add(
                        DurationMatch(
                            seconds = mins * 60,
                            originalText = match.value.trim(),
                            lineIndex = idx,
                            roleHint = role
                        )
                    )
                }
            }

            // Colon format e.g. 00:35 -> treat as mm:ss if line does not look like clock time ("às 14:30")
            val looksLikeClockTime = lower.contains("às ") || lower.contains("as ") || lower.contains("horário")
            if (!looksLikeClockTime) {
                for (match in colonDurationRegex.findAll(line)) {
                    if (occupiedRanges.any { it.overlaps(match.range) }) continue
                    val first = match.groupValues[1].toIntOrNull() ?: continue
                    val second = match.groupValues[2].toIntOrNull() ?: continue
                    // Only treat as timer/duration if seconds < 60 and first <= 59
                    if (first <= 59 && second < 60) {
                        val totalSec = (first * 60) + second
                        if (totalSec > 0) {
                            matches.add(
                                DurationMatch(
                                    seconds = totalSec,
                                    originalText = match.value.trim(),
                                    lineIndex = idx,
                                    roleHint = role
                                )
                            )
                        }
                    }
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

    private fun IntRange.overlaps(other: IntRange): Boolean {
        return first <= other.last && other.first <= last
    }

    fun formatSeconds(seconds: Int): String {
        if (seconds < 60) return "${seconds}s"
        val totalMinutes = seconds / 60
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}min"
            hours > 0 -> "${hours}h"
            else -> "${mins} min"
        }
    }
}
