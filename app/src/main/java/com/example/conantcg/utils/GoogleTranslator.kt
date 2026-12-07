package com.example.conantcg.utils

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.generationConfig
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Detective Conan TCG translations using Firebase AI Logic.
 * No Gemini API key, service-account credential, or token belongs in this file.
 * Set up Firebase AI Logic and enforce Firebase App Check before use.
 */
object GoogleTranslator {

    private const val TAG = "GoogleTranslator"
    private const val CACHE_VERSION = "v5-quality"
    private val memoryCache = ConcurrentHashMap<String, String>()
    private val rateLimiter = Semaphore(1)

    // Supported stable models for Firebase AI Logic as of Oct 2026.
    private val fallbackModels = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash"
    )

    /** Compatible with existing 3-argument callers. */
    suspend fun translate(context: Context, text: String, targetLang: String): String =
        translate(
            context = context,
            cardId = text.hashCode().toString(),
            text = text,
            targetLang = targetLang
        )

    /** Compatible with existing CardDetailScreen 4-argument callers. */
    suspend fun translate(
        context: Context,
        cardId: String,
        text: String,
        targetLang: String
    ): String = withContext(Dispatchers.IO) {
        if (text.isBlank() || text == "null" || text == "-") return@withContext text

        val languageCode = if (targetLang.equals("th", ignoreCase = true)) "th" else "en"
        val languageName = if (languageCode == "th") "Thai" else "English"
        val prefs = context.getSharedPreferences("TranslationCache", Context.MODE_PRIVATE)
        // Include text hash to avoid returning stale translations when card text changes.
        val cacheKey = "${CACHE_VERSION}_${languageCode}_${cardId.trim()}_${text.hashCode()}"

        // Card Detail uses a stable "_text" id. Split only card effects;
        // metadata (NAME ||| TYPE ||| COLOR) and other callers are unchanged.
        // This call occurs BEFORE acquiring rateLimiter, avoiding nested lockups.
        if (cardId.endsWith("_text") && !text.contains(" ||| ")) {
            val segments = CardEffectSegmenter.split(text)
            if (segments.size in 2..12) {
                return@withContext translateEffectSegments(
                    context, cardId, text, languageCode, segments
                )
            }
        }

        // Existing valid cached translations remain usable. Only translations
        // failing the current language/completeness or numerical checks are evicted.
        memoryCache[cacheKey]?.let { cached ->
            val polishedCached = ConanTcgTerminology.normalizeTranslation(cached, languageCode)
            if (isUsableTranslation(text, polishedCached, languageCode) &&
                ConanTcgTerminology.preservesNumericalFacts(text, polishedCached)
            ) {
                if (polishedCached != cached) {
                    memoryCache[cacheKey] = polishedCached
                    prefs.edit().putString(cacheKey, polishedCached).apply()
                }
                return@withContext polishedCached
            }
            memoryCache.remove(cacheKey)
            prefs.edit().remove(cacheKey).apply()
            Log.i(TAG, "Evicted incomplete translation from memory cache: lang=$languageCode")
        }
        prefs.getString(cacheKey, null)?.let { cached ->
            val polishedCached = ConanTcgTerminology.normalizeTranslation(cached, languageCode)
            if (isUsableTranslation(text, polishedCached, languageCode) &&
                ConanTcgTerminology.preservesNumericalFacts(text, polishedCached)
            ) {
                memoryCache[cacheKey] = polishedCached
                if (polishedCached != cached) {
                    prefs.edit().putString(cacheKey, polishedCached).apply()
                }
                return@withContext polishedCached
            }
            prefs.edit().remove(cacheKey).apply()
            Log.i(TAG, "Evicted incomplete translation from saved cache: lang=$languageCode")
        }

        rateLimiter.withPermit {
            // Another queued request may have filled the cache while we waited.
            memoryCache[cacheKey]?.let { cached ->
                val polishedCached = ConanTcgTerminology.normalizeTranslation(cached, languageCode)
                if (isUsableTranslation(text, polishedCached, languageCode) &&
                    ConanTcgTerminology.preservesNumericalFacts(text, polishedCached)
                ) return@withPermit polishedCached
                memoryCache.remove(cacheKey)
                prefs.edit().remove(cacheKey).apply()
            }

            val extraInstructions = if (text.contains(" ||| ")) {
                "This is NAME ||| TYPE ||| COLOR. Return exactly three fully translated fields " +
                    "separated by |||. Character names must be transliterated into the target language " +
                    "(Thai letters for Thai, Latin letters for English). Do not leave Japanese names untranslated."
            } else {
                "Translate EVERY sentence of this card effect. Do not translate only the heading " +
                    "and leave the remaining Japanese body unchanged. Preserve original card mechanics."
            }

            val terminologyRules = ConanTcgTerminology.promptGlossary(languageCode)

            val prompt = """
                You are an expert translator for the Detective Conan Trading Card Game (TCG).
                Translate the following Japanese card text into $languageName.

                Strict Rules for TCG Terminology:
                1. Preserve AP, LP, FILE, Deck, Trash, Hand and other game terms accurately.
                2. Format keywords strictly with brackets:
                   - 【スリープ】 -> [Sleep]
                   - 【アクティブ】 -> [Active]
                   - 【事件解決】 -> [Case Resolved] in English / [ไขคดีสำเร็จ] in Thai
                   - 【ターン１回】 or 【ターン1回】 -> [Once per turn] in English / [เทิร์นละ 1 ครั้ง] in Thai
                   - 【アシスト】 -> [Assist]
                   - 【解決編】 -> [Resolution] in English / [ช่วงไขคดี] in Thai
                   - 【パートナー】 -> [Partner] in English / [พาร์ทเนอร์] in Thai
                3. Use natural terminology for TCG players in $languageName.
                3a. Preserve all numeric quantities (card counts, levels, AP/LP amounts) as Arabic digits exactly as in the original. Never spell these numbers out as words. Preserve AP/LP plus and minus signs. The Japanese keyword 【ターン1】 or 【ターン1回】 is an exception: translate it as [Once per turn].
                4. Output ONLY the translated text; no explanations or quotes.
                5. If the original contains the delimiter " ||| ", preserve it exactly.

                6. $extraInstructions

                7. $terminologyRules

                Japanese text:
                $text
            """.trimIndent()

            // At most one completeness repair and one numeric repair per request.
            var didRetryIncompleteTranslation = false
            var didRetryNumericTranslation = false
            for (modelName in fallbackModels) {
                try {
                    val model = Firebase.ai(backend = GenerativeBackend.googleAI())
                        .generativeModel(
                            modelName = modelName,
                            generationConfig = generationConfig { temperature = 0.1f }
                        )

                    val rawResult = model.generateContent(prompt).text?.trim().orEmpty()
                    val result = ConanTcgTerminology.correctPrintedCardName(
                        text,
                        ConanTcgTerminology.normalizeTranslation(rawResult, languageCode),
                        languageCode
                    )
                    val originalLanguageOk = isUsableTranslation(text, result, languageCode)
                    val originalNumbersOk = ConanTcgTerminology.preservesNumericalFacts(text, result)

                    // Repair a partial translation once, not for every model.
                    // Never accept repaired text without re-running BOTH validators.
                    if (!originalLanguageOk && result.isNotBlank() && !didRetryIncompleteTranslation) {
                        didRetryIncompleteTranslation = true
                        val completenessPrompt = """
                            You are correcting an incomplete $languageName translation of a
                            Detective Conan TCG card. Translate the FULL Japanese original.
                            - Output only $languageName. Do not leave Japanese kanji,
                              hiragana or katakana anywhere, including card names and labels.
                            - Preserve EVERY effect, condition, cost, timing and section.
                            - Keep correctly translated passages wherever possible; fix any
                              remaining Japanese fragments and restore missing passages.
                            - Preserve ★, ♣, ♦ and ♠ section markers in the same order.
                            - Keep all AP/LP values, signs, card counts and numerical quantities
                              EXACTLY; use Arabic digits (1, 2, 8000, +2000).
                            - Translate names phonetically; preserve the card game glossary.
                            - If the source uses " ||| ", return three translated fields
                              with exactly the same separator.
                            - Do not summarize or add commentary.

                            Terminology:
                            $terminologyRules

                            Original Japanese:
                            $text

                            Incomplete translation to repair:
                            $result
                        """.trimIndent()
                        try {
                            val completeRaw = model.generateContent(completenessPrompt)
                                .text?.trim().orEmpty()
                            val completeResult = ConanTcgTerminology.correctPrintedCardName(
                                text,
                                ConanTcgTerminology.normalizeTranslation(completeRaw, languageCode),
                                languageCode
                            )
                            val completeLanguageOk = isUsableTranslation(text, completeResult, languageCode)
                            val completeNumbersOk = ConanTcgTerminology.preservesNumericalFacts(text, completeResult)
                            Log.i(
                                TAG,
                                "Completeness repair: model=$modelName, lang=$languageCode, " +
                                    "languageOk=$completeLanguageOk, numbersOk=$completeNumbersOk"
                            )
                            if (completeLanguageOk && completeNumbersOk) {
                                memoryCache[cacheKey] = completeResult
                                prefs.edit().putString(cacheKey, completeResult).apply()
                                return@withPermit completeResult
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (repairError: Exception) {
                            Log.w(TAG, "Completeness repair failed for $modelName", repairError)
                        }
                    }

                    // Some valid translations spell card quantities as words or omit
                    // numeric modifiers. Ask the same model to repair its answer once;
                    // never bypass the original language and numerical validators.
                    if (originalLanguageOk && !originalNumbersOk && !didRetryNumericTranslation) {
                        didRetryNumericTranslation = true
                        val repairPrompt = """
                            Repair this $languageName translation of a Detective Conan TCG card.
                            The previous translation failed an exact numerical-facts check.
                            Preserve the full meaning of the Japanese original.
                            - Keep every card count, level, turn count, and AP/LP value
                              as Arabic digits, with the same value and occurrence count.
                            - Keep explicit AP/LP signs (for example AP+2000, AP-1000).
                            - Keep exact game effects, conditions, timing and proper names.
                            - Do not add or remove card effects or numeric quantities.
                            - Only the Japanese turn-frequency keyword 【ターン1】 or 【ターン1回】
                              may be rendered as [Once per turn] / [เทิร์นละ 1 ครั้ง].
                            - Output only the repaired $languageName translation.
                            - Preserve the separator " ||| " if present in the source.

                            Japanese original:
                            $text

                            Translation needing correction:
                            $result
                        """.trimIndent()

                        try {
                            val repairedRaw = model.generateContent(repairPrompt).text?.trim().orEmpty()
                            val repairedResult = ConanTcgTerminology.correctPrintedCardName(
                                text,
                                ConanTcgTerminology.normalizeTranslation(repairedRaw, languageCode),
                                languageCode
                            )
                            val repairedLanguageOk = isUsableTranslation(text, repairedResult, languageCode)
                            val repairedNumbersOk = ConanTcgTerminology.preservesNumericalFacts(text, repairedResult)
                            Log.i(
                                TAG,
                                "Numeric repair: model=$modelName, lang=$languageCode, " +
                                    "languageOk=$repairedLanguageOk, numbersOk=$repairedNumbersOk"
                            )
                            if (repairedLanguageOk && repairedNumbersOk) {
                                memoryCache[cacheKey] = repairedResult
                                prefs.edit().putString(cacheKey, repairedResult).apply()
                                return@withPermit repairedResult
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (repairError: Exception) {
                            Log.w(TAG, "Numeric repair failed for $modelName", repairError)
                        }
                    }

                    if (originalLanguageOk && originalNumbersOk) {
                        memoryCache[cacheKey] = result
                        prefs.edit().putString(cacheKey, result).apply()
                        return@withPermit result
                    } else if (result.isNotBlank()) {
                        val languageOk = isUsableTranslation(
                            text,
                            result,
                            languageCode
                        )

                        val numbersOk =
                            ConanTcgTerminology.preservesNumericalFacts(
                                text,
                                result
                            )

                        Log.w(
                            TAG,
                            "Translation rejected: model=$modelName, " +
                                    "lang=$languageCode, " +
                                    "languageOk=$languageOk, " +
                                    "numbersOk=$numbersOk"
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.e(TAG, "Translation with $modelName failed", error)
                    delay(800L)
                }
            }

            // If Gemini is unavailable, use on-device ML Kit translation.
            // First use downloads Japanese + target-language models over Wi-Fi.
            try {
                val offlineRaw = translateWithMlKit(text, languageCode)
                val normalized = ConanTcgTerminology.normalizeTranslation(offlineRaw, languageCode)
                val offlineResult = ConanTcgTerminology.correctPrintedCardName(
                    text, normalized, languageCode
                )

                if (isUsableTranslation(text, offlineResult, languageCode) &&
                    ConanTcgTerminology.preservesNumericalFacts(text, offlineResult)
                ) {
                    memoryCache[cacheKey] = offlineResult
                    prefs.edit().putString(cacheKey, offlineResult).apply()
                    Log.i(TAG, "Translation succeeded with ML Kit fallback ($languageCode)")
                    return@withPermit offlineResult
                }
                Log.w(TAG, "ML Kit output did not pass language/completeness or numeric validation")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "ML Kit fallback translation failed", error)
            }

            // Preserve the original text only when both services have failed.
            text
        }
    }
    /**
     * Translate each complete effect separately using the EXISTING Gemini / ML
     * Kit pipeline and validator. Successful pieces are cached independently,
     * so a later retry only calls AI for previously failed pieces. A partial
     * result is NEVER saved as a complete card translation or shown in the UI.
     */
    private suspend fun translateEffectSegments(
        context: Context,
        cardId: String,
        originalText: String,
        languageCode: String,
        segments: List<CardEffectSegment>
    ): String {
        val prefs = context.getSharedPreferences("TranslationCache", Context.MODE_PRIVATE)
        // Separate from the legacy full-text cache; preserve existing entries.
        val fullKey = "v6-segments_${languageCode}_${cardId.trim()}_${originalText.hashCode()}"

        prefs.getString(fullKey, null)?.let { cached ->
            val normalized = ConanTcgTerminology.normalizeTranslation(cached, languageCode)
            if (isUsableTranslation(originalText, normalized, languageCode) &&
                ConanTcgTerminology.preservesNumericalFacts(originalText, normalized)
            ) {
                return normalized
            }
            prefs.edit().remove(fullKey).apply()
        }

        val translatedParts = mutableListOf<String>()
        for ((index, segment) in segments.withIndex()) {
            // Not ending in "_text" prevents recursive splitting. The content
            // hash is already included in the existing per-request cache key.
            val translation = translate(
                context = context,
                cardId = "${cardId}_part_$index",
                text = segment.source,
                targetLang = languageCode
            )
            val languageOk = isUsableTranslation(segment.source, translation, languageCode)
            val numbersOk = ConanTcgTerminology.preservesNumericalFacts(
                segment.source, translation
            )
            if (!languageOk || !numbersOk) {
                Log.w(
                    TAG,
                    "Card effect ${index + 1}/${segments.size} not ready: " +
                        "lang=$languageCode, languageOk=$languageOk, numbersOk=$numbersOk"
                )
                // Previously accepted pieces remain in their individual cache;
                // returning Japanese avoids showing an incomplete/mixed card.
                return originalText
            }
            translatedParts += translation
        }

        val combined = ConanTcgTerminology.normalizeTranslation(
            CardEffectSegmenter.join(segments, translatedParts), languageCode
        )
        val languageOk = isUsableTranslation(originalText, combined, languageCode)
        val numbersOk = ConanTcgTerminology.preservesNumericalFacts(
            originalText, combined
        )
        if (!languageOk || !numbersOk) {
            Log.w(
                TAG,
                "Combined card effects rejected: lang=$languageCode, " +
                    "languageOk=$languageOk, numbersOk=$numbersOk"
            )
            return originalText
        }
        prefs.edit().putString(fullKey, combined).apply()
        Log.i(TAG, "Card effects translated: count=${segments.size}, lang=$languageCode")
        return combined
    }

    /** On-device Japanese to Thai / English translator, used only if Gemini fails. */
    private suspend fun translateWithMlKit(text: String, languageCode: String): String {
        val targetLanguage = if (languageCode == "th") {
            TranslateLanguage.THAI
        } else {
            TranslateLanguage.ENGLISH
        }
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.JAPANESE)
            .setTargetLanguage(targetLanguage)
            .build()
        val translator = Translation.getClient(options)
        try {
            val conditions = DownloadConditions.Builder().requireWifi().build()
            suspendCancellableCoroutine<Unit> { continuation ->
                translator.downloadModelIfNeeded(conditions)
                    .addOnSuccessListener {
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                    .addOnFailureListener { error ->
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
            }

            // Names, card types and colors are translated independently so
            // their existing three-field delimiter is never lost.
            val parts = if (text.contains(" ||| ")) text.split(" ||| ") else listOf(text)
            val results = mutableListOf<String>()
            for (part in parts) {
                results += if (part.isBlank()) part else translateWithMlKitClient(translator, part)
            }
            return results.joinToString(" ||| ")
        } finally {
            translator.close()
        }
    }

    private suspend fun translateWithMlKitClient(
        translator: Translator,
        text: String
    ): String = suspendCancellableCoroutine { continuation ->
        translator.translate(text)
            .addOnSuccessListener { value ->
                if (continuation.isActive) continuation.resume(value)
            }
            .addOnFailureListener { error ->
                if (continuation.isActive) continuation.resumeWithException(error)
            }
    }
    /** Reject responses that are empty, missing metadata fields, or mostly unchanged Japanese. */
    private fun isUsableTranslation(source: String, result: String, languageCode: String): Boolean {
        if (result.isBlank() || result.trim() == source.trim()) return false

        // Target language must not contain untranslated Japanese fragments.
        // This also catches partial Thai translations that previously passed
        // merely because they contained one Thai character.
        val hasJapaneseScript = result.any { char ->
            char in '\u3040'..'\u30FF' || char in '\u3400'..'\u9FFF'
        }
        if (hasJapaneseScript) return false
        if (languageCode == "th" && result.none { it in '\u0E00'..'\u0E7F' }) return false
        if (languageCode == "en" && result.any { it in '\u0E00'..'\u0E7F' }) return false

        // Retain every distinct effect section (ability, cut-in, hint, disguise).
        for (marker in "★♣♦♠") {
            if (result.count { it == marker } < source.count { it == marker }) return false
        }

        // Basic truncation guard; this is NOT a semantic rules validator.
        val sourceJapaneseLengthForCoverage = source.count { char ->
            char in '\u3040'..'\u30FF' || char in '\u3400'..'\u9FFF'
        }
        if (sourceJapaneseLengthForCoverage >= 40 && result.length < sourceJapaneseLengthForCoverage / 3) return false

        if (source.contains(" ||| ")) {
            val parts = result.split("|||").map { it.trim() }
            if (parts.size != 3 || parts.any { it.isBlank() }) return false
            if (languageCode == "th" && parts.any { part -> part.none { it in '\u0E00'..'\u0E7F' } }) return false
            if (languageCode == "en" && parts.any { part -> part.none { it in 'A'..'Z' || it in 'a'..'z' } }) return false
        }

        fun isJapanese(char: Char): Boolean =
            char in '\u3040'..'\u30FF' || char in '\u3400'..'\u9FFF'

        val sourceJapaneseCount = source.count(::isJapanese)
        val resultJapaneseCount = result.count(::isJapanese)
        if (sourceJapaneseCount >= 12 && resultJapaneseCount >= 8 &&
            resultJapaneseCount * 100 >= result.length * 25
        ) return false

        return true
    }
}
