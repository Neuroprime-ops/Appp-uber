package com.copiloto.detector.extraction

object TextNormalizer {

    private val multipleSpacesRegex = Regex("[\\t\\x0B\\f\\r ]+")
    private val invisibleCharsRegex = Regex("[\\u200B-\\u200D\\uFEFF]")

    fun normalizeLine(raw: String): String {
        return raw
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace(invisibleCharsRegex, "")
            .replace(multipleSpacesRegex, " ")
            .trim()
    }

    fun normalizeLines(rawTexts: List<String>): List<String> {
        return rawTexts
            .flatMap { it.split('\n') }
            .map { normalizeLine(it) }
            .filter { it.isNotBlank() }
    }

    fun normalizeForFingerprint(rawTexts: List<String>): String {
        return normalizeLines(rawTexts)
            .joinToString(separator = " | ") { it.lowercase() }
    }
}
