package com.copiloto.detector.extraction

import java.math.BigDecimal

data class MoneyMatch(
    val amountCents: Long,
    val originalText: String,
    val hasCurrencySymbol: Boolean,
    val isSurgeOrBonus: Boolean,
    val lineIndex: Int
)

object MoneyParser {

    // Matches R$ 12,50 | R$12.50 | R$ 1.250,00 | +R$ 4,50
    private val currencySymbolRegex = Regex(
        """(\+?\s*R\$\s*)(\d{1,3}(?:\.\d{3})*,\d{1,2}|\d+,\d{1,2}|\d+\.\d{1,2}|\d+)""",
        RegexOption.IGNORE_CASE
    )

    // Matches standalone decimal values like 12,50 or 12.5 when contextualized
    private val bareDecimalRegex = Regex(
        """(?<![\d.,/:-])(\d{1,4}[.,]\d{1,2})(?![\d.,/:-])"""
    )

    private val nonMoneyUnitSuffixRegex = Regex(
        """\b(km|m|min|minutos?|h|hora|horas|s|seg|estrelas?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val ratingContextRegex = Regex(
        """[★⭐]|\b(nota|avalia[çc][ãa]o|rating)\b""",
        RegexOption.IGNORE_CASE
    )

    private val surgePrefixRegex = Regex("""^\s*\+""")

    fun findAllMatches(lines: List<String>): List<MoneyMatch> {
        val matches = mutableListOf<MoneyMatch>()

        lines.forEachIndexed { idx, line ->
            val symbolMatches = currencySymbolRegex.findAll(line).toList()
            if (symbolMatches.isNotEmpty()) {
                for (match in symbolMatches) {
                    val fullText = match.value.trim()
                    val numberPart = match.groupValues[2]
                    val cents = parseExactToCents(numberPart)
                    if (cents != null && cents > 0L) {
                        val isBonus = surgePrefixRegex.containsMatchIn(fullText) ||
                            line.contains("adicional", ignoreCase = true) ||
                            line.contains("bônus", ignoreCase = true) ||
                            line.contains("bonus", ignoreCase = true) ||
                            line.contains("extra", ignoreCase = true)
                        matches.add(
                            MoneyMatch(
                                amountCents = cents,
                                originalText = fullText,
                                hasCurrencySymbol = true,
                                isSurgeOrBonus = isBonus,
                                lineIndex = idx
                            )
                        )
                    }
                }
            } else if (!ratingContextRegex.containsMatchIn(line)) {
                for (match in bareDecimalRegex.findAll(line)) {
                    val afterMatch = line.substring(match.range.last + 1).trimStart()
                    if (nonMoneyUnitSuffixRegex.containsMatchIn(afterMatch.take(12))) {
                        continue
                    }
                    val token = match.groupValues[1]
                    val cents = parseExactToCents(token)
                    // Filter out typical 4.x rating scores unless line explicitly mentions R$ or valor/ganho
                    val hasMoneyCue = line.contains("valor", ignoreCase = true) ||
                        line.contains("ganho", ignoreCase = true) ||
                        line.contains("oferta", ignoreCase = true) ||
                        line.contains("brl", ignoreCase = true) ||
                        line.contains("r$", ignoreCase = true)
                    val looksLikeRating = cents != null && cents in 100L..500L && token.contains('.') && !hasMoneyCue
                    if (cents != null && cents >= 200L && !looksLikeRating) {
                        matches.add(
                            MoneyMatch(
                                amountCents = cents,
                                originalText = token,
                                hasCurrencySymbol = false,
                                isSurgeOrBonus = false,
                                lineIndex = idx
                            )
                        )
                    }
                }
            }
        }
        return matches
    }

    fun extractPrimaryOfferAmount(
        lines: List<String>,
        source: DataSource,
        timestampMs: Long
    ): ExtractedField<Long> {
        val matches = findAllMatches(lines)
        if (matches.isEmpty()) {
            return ExtractedField.notAvailable(
                source = source,
                timestampMs = timestampMs,
                reason = "Nenhum valor monetário identificado"
            )
        }

        val primaryCandidates = matches.filter { !it.isSurgeOrBonus }
        val symbolCandidates = primaryCandidates.filter { it.hasCurrencySymbol }

        return when {
            symbolCandidates.size == 1 -> {
                val m = symbolCandidates.first()
                ExtractedField.identified(
                    value = m.amountCents,
                    originalText = m.originalText,
                    source = source,
                    timestampMs = timestampMs,
                    confidence = ExtractionConfidence.HIGH,
                    reason = "Valor único com símbolo monetário explícito (R$)"
                )
            }
            symbolCandidates.size > 1 -> {
                val distinctValues = symbolCandidates.map { it.amountCents }.distinct()
                if (distinctValues.size == 1) {
                    val m = symbolCandidates.first()
                    ExtractedField.identified(
                        value = m.amountCents,
                        originalText = m.originalText,
                        source = source,
                        timestampMs = timestampMs,
                        confidence = ExtractionConfidence.HIGH,
                        reason = "Múltiplas ocorrências consistentes do mesmo valor com R$"
                    )
                } else {
                    ExtractedField.inconclusive(
                        originalText = symbolCandidates.joinToString(" / ") { it.originalText },
                        source = source,
                        timestampMs = timestampMs,
                        reason = "Múltiplos valores monetários distintos encontrados: ${symbolCandidates.joinToString(", ") { it.originalText }}"
                    )
                }
            }
            primaryCandidates.size == 1 -> {
                val m = primaryCandidates.first()
                // Contextual check: bare decimal only safe if other offer context exists or decimal has 2 digits
                val hasTwoDecimalPlaces = Regex("""[.,]\d{2}$""").containsMatchIn(m.originalText)
                val hasSurroundingOfferContext = lines.any {
                    it.contains("km", ignoreCase = true) ||
                        it.contains("min", ignoreCase = true) ||
                        it.contains("uber", ignoreCase = true) ||
                        it.contains("viagem", ignoreCase = true)
                }
                if (hasTwoDecimalPlaces || hasSurroundingOfferContext) {
                    ExtractedField.identified(
                        value = m.amountCents,
                        originalText = m.originalText,
                        source = source,
                        timestampMs = timestampMs,
                        confidence = ExtractionConfidence.MEDIUM,
                        reason = "Valor decimal sem símbolo R$ validado por contexto de oferta"
                    )
                } else {
                    ExtractedField.inconclusive(
                        originalText = m.originalText,
                        source = source,
                        timestampMs = timestampMs,
                        reason = "Número decimal sem símbolo R$ e sem contexto suficiente"
                    )
                }
            }
            primaryCandidates.size > 1 -> {
                val distinctValues = primaryCandidates.map { it.amountCents }.distinct()
                if (distinctValues.size == 1) {
                    val m = primaryCandidates.first()
                    ExtractedField.identified(
                        value = m.amountCents,
                        originalText = m.originalText,
                        source = source,
                        timestampMs = timestampMs,
                        confidence = ExtractionConfidence.MEDIUM,
                        reason = "Valor decimal consistente sem símbolo R$"
                    )
                } else {
                    ExtractedField.inconclusive(
                        originalText = primaryCandidates.joinToString(" / ") { it.originalText },
                        source = source,
                        timestampMs = timestampMs,
                        reason = "Múltiplos valores numéricos ambíguos sem símbolo R$"
                    )
                }
            }
            else -> {
                // Only surge/bonus matched without base fare
                ExtractedField.inconclusive(
                    originalText = matches.joinToString(" / ") { it.originalText },
                    source = source,
                    timestampMs = timestampMs,
                    reason = "Apenas valor adicional/bônus encontrado sem tarifa principal"
                )
            }
        }
    }

    internal fun parseExactToCents(rawNumber: String): Long? {
        val cleaned = rawNumber.trim()
        if (cleaned.isEmpty()) return null

        val normalized = when {
            // Brazilian thousands + decimal comma: 1.250,50
            cleaned.contains('.') && cleaned.contains(',') -> {
                cleaned.replace(".", "").replace(',', '.')
            }
            // Brazilian decimal comma: 12,50 or 12,5
            cleaned.contains(',') -> {
                cleaned.replace(',', '.')
            }
            // Dot decimal: 12.50 or 12.5
            cleaned.contains('.') -> {
                cleaned
            }
            // Integer reais: 12
            else -> cleaned
        }

        return try {
            val bd = BigDecimal(normalized)
            bd.movePointRight(2).longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun formatCentsToBrl(cents: Long): String {
        val absCents = kotlin.math.abs(cents)
        val reais = absCents / 100
        val centPart = absCents % 100
        val sign = if (cents < 0) "-" else ""
        return "${sign}R$ $reais,${centPart.toString().padStart(2, '0')}"
    }
}
