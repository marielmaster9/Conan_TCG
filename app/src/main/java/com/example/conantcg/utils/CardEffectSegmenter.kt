package com.example.conantcg.utils

/**
 * Divides card-effect text only at explicit ability boundaries. We deliberately
 * do not split arbitrary Japanese sentences or bracketed cost/target clauses.
 * The separator is kept so reconstructed Card Text retains paragraph layout.
 */
internal data class CardEffectSegment(
    val separatorBefore: String,
    val source: String
)

internal object CardEffectSegmenter {
    private val boundaries = Regex(
        """(?:\r?\n[ \t]*){2,}(?=[★♣♦♠])|(?:\r?\n)(?=[ \t]*[・･•])|(?<=。)[ \t]*(?=(?:【(?:宣言|登場時|起動|常時)】|[・･•]))"""
    )

    private val headingOnly = Regex(
        """^[★♣♦♠]\s*(?:\[[^\]\r\n]+\]|【[^】\r\n]+】|〖[^〗\r\n]+〗)\s*$"""
    )

    fun split(text: String): List<CardEffectSegment> {
        if (text.isBlank() || text.contains(" ||| ")) {
            return listOf(CardEffectSegment("", text))
        }

        val segments = mutableListOf<CardEffectSegment>()
        var start = 0
        var separatorBefore = ""

        for (match in boundaries.findAll(text)) {
            val rawChunk = text.substring(start, match.range.first)
            val trimmedChunk = rawChunk.trim()
            // Keep a standalone section header with its first effect; a header
            // alone gives the model too little information and wastes requests.
            if (trimmedChunk.isBlank() || headingOnly.matches(trimmedChunk)) continue

            segments += CardEffectSegment(separatorBefore, trimmedChunk)
            separatorBefore = match.value
            start = match.range.last + 1
        }

        val tail = text.substring(start).trim()
        if (tail.isNotBlank()) {
            segments += CardEffectSegment(separatorBefore, tail)
        }

        return if (segments.isEmpty()) listOf(CardEffectSegment("", text)) else segments
    }

    fun join(segments: List<CardEffectSegment>, translations: List<String>): String {
        require(segments.size == translations.size) { "Segment count mismatch" }
        return segments.indices.joinToString("") { index ->
            segments[index].separatorBefore + translations[index].trim()
        }
    }
}
