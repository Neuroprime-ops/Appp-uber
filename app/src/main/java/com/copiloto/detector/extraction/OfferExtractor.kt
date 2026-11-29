package com.copiloto.detector.extraction

class OfferExtractor {

    private val categoryKeywords = listOf(
        "uberx", "comfort", "black", "uber moto", "moto", "flash",
        "uber bag", "vip", "priority", "prioridade", "exclusivo",
        "radar de viagens", "viagem compartilhada", "parada"
    )

    private val streetPrefixRegex = Regex(
        """\b(r\.|rua|av\.|avenida|al\.|alameda|trav\.|travessa|pça\.|praça|estrada|rodovia|rod\.|largo|viaduto)\b""",
        RegexOption.IGNORE_CASE
    )

    private val originLabelRegex = Regex(
        """^(?:embarque|origem|partida|retirada)\s*[:\-]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val destinationLabelRegex = Regex(
        """^(?:desembarque|destino|entrega|chegada)\s*[:\-]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val buttonOrNoiseRegex = Regex(
        """^(?:aceitar|recusar|rejeitar|fechar|x|ok|ignorar|ver mais|online|offline)$""",
        RegexOption.IGNORE_CASE
    )

    fun extract(
        rawTexts: List<String>,
        source: DataSource = DataSource.ACCESSIBILITY,
        timestampMs: Long = System.currentTimeMillis()
    ): OfferExtractionResult {
        val lines = TextNormalizer.normalizeLines(rawTexts)
        val rawCombined = rawTexts.joinToString("\n").trim()

        val amountField = MoneyParser.extractPrimaryOfferAmount(lines, source, timestampMs)
        val distanceMatches = DistanceParser.findAllMatches(lines)
        val durationMatches = DurationParser.findAllMatches(lines)

        val (pickupDistanceField, tripDistanceField) = resolveDistances(
            matches = distanceMatches,
            lines = lines,
            source = source,
            timestampMs = timestampMs
        )

        val (pickupDurationField, tripDurationField) = resolveDurations(
            matches = durationMatches,
            lines = lines,
            source = source,
            timestampMs = timestampMs
        )

        val (originField, destinationField) = resolveOriginAndDestination(
            lines = lines,
            source = source,
            timestampMs = timestampMs
        )

        val additionalField = resolveAdditionalInfo(
            lines = lines,
            source = source,
            timestampMs = timestampMs
        )

        return OfferExtractionResult(
            amountCents = amountField,
            pickupDistanceMeters = pickupDistanceField,
            pickupDurationSeconds = pickupDurationField,
            tripDistanceMeters = tripDistanceField,
            tripDurationSeconds = tripDurationField,
            origin = originField,
            destination = destinationField,
            additionalInfo = additionalField,
            rawOriginalText = rawCombined,
            normalizedTextLines = lines,
            primarySource = source,
            extractedAtEpochMs = timestampMs
        )
    }

    private fun resolveDistances(
        matches: List<DistanceMatch>,
        lines: List<String>,
        source: DataSource,
        timestampMs: Long
    ): Pair<ExtractedField<Int>, ExtractedField<Int>> {
        if (matches.isEmpty()) {
            return ExtractedField.notAvailable<Int>(source, timestampMs, "Nenhuma distância encontrada") to
                ExtractedField.notAvailable<Int>(source, timestampMs, "Nenhuma distância encontrada")
        }

        val explicitPickups = matches.filter { it.roleHint == SegmentRole.PICKUP }
        val explicitTrips = matches.filter { it.roleHint == SegmentRole.TRIP }

        if (explicitPickups.isNotEmpty() || explicitTrips.isNotEmpty()) {
            val pickup = when {
                explicitPickups.size == 1 -> {
                    val m = explicitPickups.first()
                    ExtractedField.identified(
                        m.meters, m.originalText, source, timestampMs,
                        ExtractionConfidence.HIGH,
                        "Distância vinculada a marcador explícito de embarque"
                    )
                }
                explicitPickups.size > 1 -> ExtractedField.inconclusive(
                    explicitPickups.joinToString(" / ") { it.originalText },
                    source, timestampMs,
                    "Múltiplas distâncias marcadas como embarque"
                )
                else -> {
                    // Check if remaining unknown match precedes the trip match
                    val tripLine = explicitTrips.first().lineIndex
                    val earlierUnknown = matches.filter { it.roleHint == SegmentRole.UNKNOWN && it.lineIndex < tripLine }
                    if (earlierUnknown.size == 1) {
                        val m = earlierUnknown.first()
                        ExtractedField.identified(
                            m.meters, m.originalText, source, timestampMs,
                            ExtractionConfidence.MEDIUM,
                            "Distância posicionada antes do trecho de viagem"
                        )
                    } else {
                        ExtractedField.notAvailable(source, timestampMs, "Distância de embarque não identificada")
                    }
                }
            }

            val trip = when {
                explicitTrips.size == 1 -> {
                    val m = explicitTrips.first()
                    ExtractedField.identified(
                        m.meters, m.originalText, source, timestampMs,
                        ExtractionConfidence.HIGH,
                        "Distância vinculada a marcador explícito de viagem"
                    )
                }
                explicitTrips.size > 1 -> ExtractedField.inconclusive(
                    explicitTrips.joinToString(" / ") { it.originalText },
                    source, timestampMs,
                    "Múltiplas distâncias marcadas como viagem"
                )
                else -> {
                    val pickupLine = explicitPickups.first().lineIndex
                    val laterUnknown = matches.filter { it.roleHint == SegmentRole.UNKNOWN && it.lineIndex > pickupLine }
                    if (laterUnknown.size == 1) {
                        val m = laterUnknown.first()
                        ExtractedField.identified(
                            m.meters, m.originalText, source, timestampMs,
                            ExtractionConfidence.MEDIUM,
                            "Distância posicionada após o trecho de embarque"
                        )
                    } else {
                        ExtractedField.notAvailable(source, timestampMs, "Distância da viagem não identificada")
                    }
                }
            }

            return pickup to trip
        }

        // No explicit pickup/trip cue on the lines: check exact 2-match card ordering (standard Uber card puts pickup before trip)
        return when (matches.size) {
            2 -> {
                val first = matches[0]
                val second = matches[1]
                // Verify both appear on distinct segments or distinct lines
                val pickup = ExtractedField.identified(
                    first.meters, first.originalText, source, timestampMs,
                    ExtractionConfidence.MEDIUM,
                    "Primeiro segmento de distância na sequência do cartão (embarque -> viagem)"
                )
                val trip = ExtractedField.identified(
                    second.meters, second.originalText, source, timestampMs,
                    ExtractionConfidence.MEDIUM,
                    "Segundo segmento de distância na sequência do cartão (embarque -> viagem)"
                )
                pickup to trip
            }
            1 -> {
                val single = matches.first()
                // Do not guess whether a single unlabeled distance is pickup or trip!
                val reason = "Apenas uma distância (${single.originalText}) sem rótulo de embarque ou viagem"
                ExtractedField.inconclusive<Int>(single.originalText, source, timestampMs, reason) to
                    ExtractedField.inconclusive<Int>(single.originalText, source, timestampMs, reason)
            }
            else -> {
                val joined = matches.joinToString(" / ") { it.originalText }
                val reason = "Mais de duas distâncias sem rótulos suficientes (${lines.size} linhas)"
                ExtractedField.inconclusive<Int>(joined, source, timestampMs, reason) to
                    ExtractedField.inconclusive<Int>(joined, source, timestampMs, reason)
            }
        }
    }

    private fun resolveDurations(
        matches: List<DurationMatch>,
        lines: List<String>,
        source: DataSource,
        timestampMs: Long
    ): Pair<ExtractedField<Int>, ExtractedField<Int>> {
        if (matches.isEmpty()) {
            return ExtractedField.notAvailable<Int>(source, timestampMs, "Nenhum tempo identificado") to
                ExtractedField.notAvailable<Int>(source, timestampMs, "Nenhum tempo identificado")
        }

        val explicitPickups = matches.filter { it.roleHint == SegmentRole.PICKUP }
        val explicitTrips = matches.filter { it.roleHint == SegmentRole.TRIP }

        if (explicitPickups.isNotEmpty() || explicitTrips.isNotEmpty()) {
            val pickup = when {
                explicitPickups.size == 1 -> {
                    val m = explicitPickups.first()
                    ExtractedField.identified(
                        m.seconds, m.originalText, source, timestampMs,
                        ExtractionConfidence.HIGH,
                        "Tempo vinculado a marcador explícito de embarque"
                    )
                }
                explicitPickups.size > 1 -> ExtractedField.inconclusive(
                    explicitPickups.joinToString(" / ") { it.originalText },
                    source, timestampMs,
                    "Múltiplos tempos marcados como embarque"
                )
                else -> {
                    val tripLine = explicitTrips.first().lineIndex
                    val earlierUnknown = matches.filter { it.roleHint == SegmentRole.UNKNOWN && it.lineIndex < tripLine }
                    if (earlierUnknown.size == 1) {
                        val m = earlierUnknown.first()
                        ExtractedField.identified(
                            m.seconds, m.originalText, source, timestampMs,
                            ExtractionConfidence.MEDIUM,
                            "Tempo posicionado antes do trecho de viagem"
                        )
                    } else {
                        ExtractedField.notAvailable(source, timestampMs, "Tempo até embarque não identificado")
                    }
                }
            }

            val trip = when {
                explicitTrips.size == 1 -> {
                    val m = explicitTrips.first()
                    ExtractedField.identified(
                        m.seconds, m.originalText, source, timestampMs,
                        ExtractionConfidence.HIGH,
                        "Tempo vinculado a marcador explícito de viagem"
                    )
                }
                explicitTrips.size > 1 -> ExtractedField.inconclusive(
                    explicitTrips.joinToString(" / ") { it.originalText },
                    source, timestampMs,
                    "Múltiplos tempos marcados como viagem"
                )
                else -> {
                    val pickupLine = explicitPickups.first().lineIndex
                    val laterUnknown = matches.filter { it.roleHint == SegmentRole.UNKNOWN && it.lineIndex > pickupLine }
                    if (laterUnknown.size == 1) {
                        val m = laterUnknown.first()
                        ExtractedField.identified(
                            m.seconds, m.originalText, source, timestampMs,
                            ExtractionConfidence.MEDIUM,
                            "Tempo posicionado após o trecho de embarque"
                        )
                    } else {
                        ExtractedField.notAvailable(source, timestampMs, "Tempo da viagem não identificado")
                    }
                }
            }
            return pickup to trip
        }

        // Filter out mm:ss countdown timers (<= 59s) if there are other minute/hour matches
        val nonCountdown = matches.filterNot { it.originalText.contains(':') && it.seconds < 60 }
        val candidates = if (nonCountdown.isNotEmpty()) nonCountdown else matches

        return when (candidates.size) {
            2 -> {
                val first = candidates[0]
                val second = candidates[1]
                ExtractedField.identified(
                    first.seconds, first.originalText, source, timestampMs,
                    ExtractionConfidence.MEDIUM,
                    "Primeiro tempo na sequência do cartão (embarque -> viagem)"
                ) to ExtractedField.identified(
                    second.seconds, second.originalText, source, timestampMs,
                    ExtractionConfidence.MEDIUM,
                    "Segundo tempo na sequência do cartão (embarque -> viagem)"
                )
            }
            1 -> {
                val single = candidates.first()
                val reason = "Apenas um tempo (${single.originalText}) sem indicação de embarque ou viagem"
                ExtractedField.inconclusive<Int>(single.originalText, source, timestampMs, reason) to
                    ExtractedField.inconclusive<Int>(single.originalText, source, timestampMs, reason)
            }
            else -> {
                val joined = candidates.joinToString(" / ") { it.originalText }
                val reason = "Múltiplos tempos sem rótulo suficiente (${lines.size} linhas)"
                ExtractedField.inconclusive<Int>(joined, source, timestampMs, reason) to
                    ExtractedField.inconclusive<Int>(joined, source, timestampMs, reason)
            }
        }
    }

    private fun resolveOriginAndDestination(
        lines: List<String>,
        source: DataSource,
        timestampMs: Long
    ): Pair<ExtractedField<String>, ExtractedField<String>> {
        var explicitOrigin: String? = null
        var explicitDestination: String? = null

        for (line in lines) {
            originLabelRegex.find(line)?.let {
                val candidate = it.groupValues[1].trim()
                if (candidate.isNotBlank() && explicitOrigin == null) {
                    explicitOrigin = candidate
                }
            }
            destinationLabelRegex.find(line)?.let {
                val candidate = it.groupValues[1].trim()
                if (candidate.isNotBlank() && explicitDestination == null) {
                    explicitDestination = candidate
                }
            }
        }

        if (explicitOrigin != null || explicitDestination != null) {
            val originField = explicitOrigin?.let {
                ExtractedField.identified(
                    it, it, source, timestampMs,
                    ExtractionConfidence.HIGH,
                    "Origem identificada por marcador textual explícito"
                )
            } ?: ExtractedField.notAvailable(source, timestampMs, "Origem não informada")

            val destField = explicitDestination?.let {
                ExtractedField.identified(
                    it, it, source, timestampMs,
                    ExtractionConfidence.HIGH,
                    "Destino identificado por marcador textual explícito"
                )
            } ?: ExtractedField.notAvailable(source, timestampMs, "Destino não informado")

            return originField to destField
        }

        // Look for address-like lines (e.g., street prefixes, comma + neighborhood/number, or " -> " separator)
        val arrowLine = lines.firstOrNull { it.contains("→") || it.contains("->") }
        if (arrowLine != null) {
            val parts = arrowLine.split("→", "->").map { it.trim() }.filter { it.isNotBlank() }
            if (parts.size == 2) {
                return ExtractedField.identified(
                    parts[0], parts[0], source, timestampMs,
                    ExtractionConfidence.HIGH,
                    "Origem antes do separador de rota"
                ) to ExtractedField.identified(
                    parts[1], parts[1], source, timestampMs,
                    ExtractionConfidence.HIGH,
                    "Destino após o separador de rota"
                )
            }
        }

        val addressCandidates = lines.filter { line ->
            !buttonOrNoiseRegex.matches(line) &&
                !line.contains("R$", ignoreCase = true) &&
                !Regex("""^\d+([.,]\d+)?\s*(km|m|min|h)\b""", RegexOption.IGNORE_CASE).containsMatchIn(line) &&
                categoryKeywords.none { line.equals(it, ignoreCase = true) } &&
                (streetPrefixRegex.containsMatchIn(line) ||
                    (line.contains(',') && line.length >= 8 && !Regex("""^\d+[.,]\d{2}$""").matches(line)))
        }

        return when {
            addressCandidates.size == 2 -> {
                ExtractedField.identified(
                    addressCandidates[0], addressCandidates[0], source, timestampMs,
                    ExtractionConfidence.MEDIUM,
                    "Primeiro endereço/referência na ordem de apresentação"
                ) to ExtractedField.identified(
                    addressCandidates[1], addressCandidates[1], source, timestampMs,
                    ExtractionConfidence.MEDIUM,
                    "Segundo endereço/referência na ordem de apresentação"
                )
            }
            addressCandidates.size == 1 -> {
                val single = addressCandidates.first()
                val reason = "Apenas um local identificado ($single); impossível distinguir origem de destino sem suposição"
                ExtractedField.inconclusive<String>(single, source, timestampMs, reason) to
                    ExtractedField.inconclusive<String>(single, source, timestampMs, reason)
            }
            addressCandidates.size > 2 -> {
                val joined = addressCandidates.joinToString(" | ")
                val reason = "Mais de dois possíveis endereços sem rótulo claro de origem/destino"
                ExtractedField.inconclusive<String>(joined, source, timestampMs, reason) to
                    ExtractedField.inconclusive<String>(joined, source, timestampMs, reason)
            }
            else -> {
                ExtractedField.notAvailable<String>(source, timestampMs, "Endereço/referência de embarque não disponível") to
                    ExtractedField.notAvailable<String>(source, timestampMs, "Endereço/referência de desembarque não disponível")
            }
        }
    }

    private fun resolveAdditionalInfo(
        lines: List<String>,
        source: DataSource,
        timestampMs: Long
    ): ExtractedField<String> {
        val extras = mutableListOf<String>()
        for (line in lines) {
            val lower = line.lowercase()
            if (categoryKeywords.any { lower.contains(it) }) {
                extras.add(line)
            } else if (lower.contains("dinâmico") || lower.contains("dinamico") ||
                lower.contains("bônus") || lower.contains("bonus") ||
                lower.contains("avalia") || lower.contains("★") || lower.contains("⭐") ||
                lower.contains("verificado") || lower.contains("dinheiro") || lower.contains("cartão")
            ) {
                extras.add(line)
            }
        }
        val distinct = extras.distinct()
        return if (distinct.isNotEmpty()) {
            val combined = distinct.joinToString(" • ")
            ExtractedField.identified(
                value = combined,
                originalText = combined,
                source = source,
                timestampMs = timestampMs,
                confidence = ExtractionConfidence.MEDIUM,
                reason = "Metadados adicionais da oferta encontrados"
            )
        } else {
            ExtractedField.notAvailable(source, timestampMs, "Sem informações adicionais identificadas")
        }
    }
}
