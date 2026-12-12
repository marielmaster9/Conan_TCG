package com.example.conantcg.utils

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

data class TranslationValidationIssue(val field: String, val message: String)

/**
 * Bundled translations are read-only assets. New translations are stored in an
 * independent, atomic private JSON overlay, which survives ordinary app updates.
 * Both share the same schema for deterministic PC-side merging.
 */
object OfflineTranslationStore {
    private const val TAG = "OfflineTranslationStore"
    private const val BUNDLE = "conan_translations.json"
    private const val OVERLAY = "conan_translations_user.json"
    private val lock = Any()
    private var base: JSONObject? = null
    private var user: JSONObject? = null

    private fun emptyDocument() = JSONObject().apply {
        put("schema", 1)
        put("cards", JSONObject())
    }

    fun emptyReviewedDocument(): JSONObject = emptyDocument()

    /** Export only translations explicitly reviewed by the user, never AI drafts. */
    fun exportReviewed(context: Context): JSONObject = synchronized(lock) {
        ensureLoaded(context)
        sanitizeReviewedDocument(user ?: emptyDocument())
    }

    /** Validate imported backup data and strip anything that is not a reviewed translation. */
    fun sanitizeReviewedDocument(document: JSONObject): JSONObject {
        require(document.optInt("schema", -1) == 1) { "Unsupported translation backup format" }
        val sourceCards = document.optJSONObject("cards")
            ?: throw IllegalArgumentException("Translation backup has no cards")
        require(sourceCards.length() <= 50_000) { "Too many translated cards in backup" }
        val cleanCards = JSONObject()

        for (code in sourceCards.keys()) {
            require(code.matches(Regex("[A-Z0-9][A-Z0-9_-]{2,24}"))) {
                "Invalid translated card number"
            }
            val sourceCard = sourceCards.optJSONObject(code)
                ?: throw IllegalArgumentException("Invalid translation entry for $code")
            val cleanCard = JSONObject()
            for (kind in listOf("meta", "text")) {
                val sourceEntry = sourceCard.optJSONObject(kind) ?: continue
                val hash = sourceEntry.optString("sha256")
                require(hash.matches(Regex("[0-9a-fA-F]{64}"))) {
                    "Invalid source hash for $code/$kind"
                }
                val cleanEntry = JSONObject().put("sha256", hash.lowercase(Locale.ROOT))
                for (language in listOf("th", "en")) {
                    if (!sourceEntry.optBoolean("reviewed_$language", false)) continue
                    val result = sourceEntry.optString(language).trim()
                    require(result.length <= 100_000 && valid(
                        source = "", result = result, language = language,
                        kind = kind, checkNumericalFacts = false
                    )) { "Invalid reviewed $language $kind translation for $code" }
                    cleanEntry.put(language, result)
                    cleanEntry.put("reviewed_$language", true)
                }
                if (cleanEntry.length() > 1) cleanCard.put(kind, cleanEntry)
            }
            if (cleanCard.length() > 0) cleanCards.put(code, cleanCard)
        }
        return JSONObject().put("schema", 1).put("cards", cleanCards)
    }

    fun reviewedTranslationCount(document: JSONObject): Int {
        val clean = sanitizeReviewedDocument(document)
        var count = 0
        val cards = clean.getJSONObject("cards")
        for (code in cards.keys()) {
            val card = cards.getJSONObject(code)
            for (kind in listOf("meta", "text")) {
                val entry = card.optJSONObject(kind) ?: continue
                if (entry.optBoolean("reviewed_th")) count++
                if (entry.optBoolean("reviewed_en")) count++
            }
        }
        return count
    }

    /** Merge reviewed translations from a backup; source hashes keep stale text from applying. */
    fun restoreReviewed(context: Context, document: JSONObject): Int = synchronized(lock) {
        val imported = sanitizeReviewedDocument(document)
        val importedCards = imported.getJSONObject("cards")
        val translationCount = reviewedTranslationCount(imported)
        if (translationCount == 0) return@synchronized 0

        ensureLoaded(context)
        val original = user ?: emptyDocument()
        val merged = JSONObject(original.toString())
        val targetCards = merged.optJSONObject("cards")
            ?: JSONObject().also { merged.put("cards", it) }

        for (code in importedCards.keys()) {
            val targetCard = targetCards.optJSONObject(code)
                ?: JSONObject().also { targetCards.put(code, it) }
            val incomingCard = importedCards.getJSONObject(code)
            for (kind in listOf("meta", "text")) {
                val incoming = incomingCard.optJSONObject(kind) ?: continue
                val incomingHash = incoming.getString("sha256")
                val existing = targetCard.optJSONObject(kind)
                val targetEntry = if (existing?.optString("sha256") == incomingHash) {
                    JSONObject(existing.toString())
                } else {
                    JSONObject().put("sha256", incomingHash)
                }
                for (language in listOf("th", "en")) {
                    if (incoming.optBoolean("reviewed_$language", false)) {
                        targetEntry.put(language, incoming.getString(language))
                        targetEntry.put("reviewed_$language", true)
                    }
                }
                targetCard.put(kind, targetEntry)
            }
        }

        val atomic = atomicFile(context)
        val output = try {
            atomic.startWrite()
        } catch (error: Exception) {
            Log.e(TAG, "Cannot write restored translations", error)
            throw IOException("Unable to restore reviewed translations", error)
        }
        try {
            output.write(merged.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(output)
            user = merged
            Log.i(TAG, "Restored $translationCount reviewed translations")
            translationCount
        } catch (error: Exception) {
            atomic.failWrite(output)
            Log.e(TAG, "Failed restoring reviewed translations", error)
            throw IOException("Unable to restore reviewed translations", error)
        }
    }

    private fun loadBase(context: Context): JSONObject = try {
        context.applicationContext.assets.open(BUNDLE).bufferedReader(Charsets.UTF_8).use {
            JSONObject(it.readText()).takeIf { doc -> doc.optInt("schema") == 1 }
                ?: emptyDocument()
        }
    } catch (error: Exception) {
        Log.w(TAG, "No bundled translation JSON (fallback enabled)", error)
        emptyDocument()
    }

    private fun atomicFile(context: Context): AtomicFile =
        AtomicFile(File(context.applicationContext.filesDir, OVERLAY))

    private fun loadOverlay(context: Context): JSONObject = try {
        atomicFile(context).openRead().bufferedReader(Charsets.UTF_8).use {
            JSONObject(it.readText()).takeIf { doc -> doc.optInt("schema") == 1 }
                ?: emptyDocument()
        }
    } catch (_: Exception) {
        emptyDocument()
    }

    private fun ensureLoaded(context: Context) {
        if (base == null) base = loadBase(context)
        if (user == null) user = loadOverlay(context)
    }

    private fun sourceHash(source: String): String {
        // Scraped card text can use CRLF and omit blank lines between effects,
        // while the reviewed bundle uses LF plus blank-line spacing. Normalize
        // these presentation-only differences before matching the translation.
        val normalizedSource = source.trim().replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("\\n[\\t ]*\\n+"), "\n")
        return MessageDigest.getInstance("SHA-256")
            .digest(normalizedSource.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    private fun find(
        document: JSONObject?, code: String, kind: String,
        hash: String, language: String, checkNumericalFacts: Boolean,
        reviewedOnly: Boolean = false
    ): String? {
        val item = document?.optJSONObject("cards")?.optJSONObject(code)
            ?.optJSONObject(kind) ?: return null
        if (item.optString("sha256") != hash) return null
        if (reviewedOnly && !item.optBoolean("reviewed_$language", false)) return null
        val result = item.optString(language).trim().takeIf { it.isNotBlank() } ?: return null
        return result.takeIf { valid(source = "", result = it, language = language,
            kind = kind, checkNumericalFacts = checkNumericalFacts) }
    }

    /** Load an unfinished editor draft without exposing it to normal card rendering or export. */
    fun getDraft(
        context: Context, cardNum: String, kind: String,
        source: String, language: String
    ): String? = synchronized(lock) {
        if (source.isBlank() || kind !in listOf("meta", "text") ||
            language !in listOf("th", "en")) return@synchronized null
        val code = cardNum.trim().uppercase(Locale.ROOT)
        ensureLoaded(context)
        val entry = user?.optJSONObject("cards")?.optJSONObject(code)?.optJSONObject(kind)
            ?: return@synchronized null
        if (entry.optString("sha256") != sourceHash(source)) return@synchronized null
        entry.optString("draft_$language").trim().takeIf { it.isNotBlank() }
    }

    /** Return field-specific problems before the user tries to mark a translation reviewed. */
    fun validateReviewedCard(
        language: String,
        metaSource: String,
        metaResult: String,
        textSource: String,
        textResult: String
    ): List<TranslationValidationIssue> = buildList {
        if (language !in listOf("th", "en")) {
            add(TranslationValidationIssue("language", "ไม่รู้จักภาษาปลายทาง"))
            return@buildList
        }
        addAll(validatePart(metaSource, metaResult, language, "meta", checkNumericalFacts = true))
        if (textSource.isNotBlank()) {
            addAll(validatePart(textSource, textResult, language, "text", checkNumericalFacts = true))
        }
    }

    private fun validatePart(
        source: String, result: String, language: String, kind: String,
        checkNumericalFacts: Boolean
    ): List<TranslationValidationIssue> = buildList {
        val field = if (kind == "meta") "ข้อมูลการ์ด" else "ข้อความการ์ด"
        if (result.isBlank()) {
            add(TranslationValidationIssue(field, "กรอกข้อมูลให้ครบก่อนบันทึก"))
            return@buildList
        }
        if (source.isNotEmpty() && source.trim() == result.trim()) {
            add(TranslationValidationIssue(field, "ข้อความยังเหมือนต้นฉบับภาษาญี่ปุ่น"))
        }
        if (result.any { it in '\u3040'..'\u30ff' || it in '\u3400'..'\u9fff' || it in '\uac00'..'\ud7af' }) {
            add(TranslationValidationIssue(field, "ยังมีอักษรญี่ปุ่น/จีน/เกาหลีที่อาจไม่ได้แปล"))
        }
        if (language == "th" && result.none { it in '\u0e00'..'\u0e7f' }) {
            add(TranslationValidationIssue(field, "คำแปลภาษาไทยควรมีข้อความภาษาไทย"))
        }
        if (language == "en" && result.any { it in '\u0e00'..'\u0e7f' }) {
            add(TranslationValidationIssue(field, "คำแปลภาษาอังกฤษยังมีข้อความภาษาไทย"))
        }
        if (kind == "meta") {
            val parts = result.split("|||").map { it.trim() }
            if (parts.size != 3) {
                add(TranslationValidationIssue(field, "ต้องมี 3 ช่อง: ชื่อการ์ด ประเภท และสี"))
            } else if (parts.any { it.isBlank() }) {
                add(TranslationValidationIssue(field, "ชื่อการ์ด ประเภท และสี ต้องไม่เว้นว่าง"))
            }
            return@buildList
        }
        for (symbol in "★♣♦♠") {
            if (result.count { it == symbol } < source.count { it == symbol }) {
                add(TranslationValidationIssue(field, "ขาดสัญลักษณ์แบ่งส่วนการ์ด ($symbol)"))
            }
        }
        if (checkNumericalFacts) {
            ConanTcgTerminology.numericalFactsIssue(source, result)?.let {
                add(TranslationValidationIssue(field, it))
            }
        }
    }

    private fun valid(
        source: String, result: String, language: String, kind: String,
        checkNumericalFacts: Boolean = true
    ): Boolean {
        return validatePart(source, result, language, kind, checkNumericalFacts).isEmpty()
    }

    /** Main app lookup: full printed card number + full Japanese source hash. */
    fun get(
        context: Context, cardNum: String, kind: String,
        source: String, language: String
    ): String? = synchronized(lock) {
        if (source.isBlank() || kind !in listOf("meta", "text") ||
            language !in listOf("th", "en")) return@synchronized null
        val code = cardNum.trim().uppercase(Locale.ROOT)
        if (!code.matches(Regex("[A-Z0-9][A-Z0-9_-]{2,24}"))) return@synchronized null
        ensureLoaded(context)
        val hash = sourceHash(source)
        // User-reviewed corrections take priority, then bundled reviewed data,
        // then unreviewed translations cached on this device.
        val candidates = listOf(
            find(user, code, kind, hash, language, checkNumericalFacts = true,
                reviewedOnly = true),
            find(base, code, kind, hash, language, checkNumericalFacts = false),
            find(user, code, kind, hash, language, checkNumericalFacts = true)
        )
        candidates.firstOrNull { it != null }
    }

    /** True when this device has an explicit reviewed correction for this source. */
    fun isReviewed(
        context: Context, cardNum: String, kind: String,
        source: String, language: String
    ): Boolean = synchronized(lock) {
        if (source.isBlank() || kind !in listOf("meta", "text") ||
            language !in listOf("th", "en")) return@synchronized false
        val code = cardNum.trim().uppercase(Locale.ROOT)
        if (!code.matches(Regex("[A-Z0-9][A-Z0-9_-]{2,24}"))) return@synchronized false
        ensureLoaded(context)
        val item = user?.optJSONObject("cards")?.optJSONObject(code)?.optJSONObject(kind)
        val hash = sourceHash(source)
        val reviewedOnDevice = item != null && item.optString("sha256") == hash &&
            item.optBoolean("reviewed_$language", false)
        val reviewedInBundle = find(
            base, code, kind, hash, language, checkNumericalFacts = false
        ) != null
        reviewedOnDevice || reviewedInBundle
    }

    /** Persist only completed, validated AI translations; never write into assets. */
    fun save(
        context: Context, cardNum: String, kind: String,
        source: String, language: String, result: String
    ): Boolean = persist(context, cardNum, kind, source, language, result, reviewed = false)

    /** Persist a user-edited correction so it overrides the bundle on this device. */
    fun saveReviewed(
        context: Context, cardNum: String, kind: String,
        source: String, language: String, result: String
    ): Boolean = persist(context, cardNum, kind, source, language, result, reviewed = true)

    /** Save a card's reviewed metadata and effect text together in one atomic write. */
    fun saveReviewedCard(
        context: Context,
        cardNum: String,
        language: String,
        metaSource: String,
        metaResult: String,
        textSource: String,
        textResult: String
    ): Boolean = synchronized(lock) {
        if (validateReviewedCard(language, metaSource, metaResult, textSource, textResult).isNotEmpty()) {
            return@synchronized false
        }
        val code = cardNum.trim().uppercase(Locale.ROOT)
        if (!code.matches(Regex("[A-Z0-9][A-Z0-9_-]{2,24}"))) return@synchronized false
        ensureLoaded(context)
        val original = user ?: return@synchronized false
        val doc = JSONObject(original.toString())
        val cards = doc.optJSONObject("cards") ?: JSONObject().also { doc.put("cards", it) }
        val card = cards.optJSONObject(code) ?: JSONObject().also { cards.put(code, it) }

        fun putReviewed(kind: String, source: String, result: String) {
            if (source.isBlank()) return
            val hash = sourceHash(source)
            val existing = card.optJSONObject(kind)
            val entry = if (existing?.optString("sha256") == hash) existing else JSONObject().put("sha256", hash)
            entry.put(language, result.trim())
            entry.put("reviewed_$language", true)
            entry.remove("draft_$language")
            card.put(kind, entry)
        }
        putReviewed("meta", metaSource, metaResult)
        putReviewed("text", textSource, textResult)

        val atomic = atomicFile(context)
        val output = try {
            atomic.startWrite()
        } catch (error: Exception) {
            Log.e(TAG, "Cannot save reviewed card translation", error)
            return@synchronized false
        }
        try {
            output.write(doc.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(output)
            user = doc
            true
        } catch (error: Exception) {
            atomic.failWrite(output)
            Log.e(TAG, "Failed saving reviewed card translation", error)
            false
        }
    }

    /** Save unfinished edits separately so they survive leaving the editor without being approved. */
    fun saveDraftCard(
        context: Context,
        cardNum: String,
        language: String,
        metaSource: String,
        metaResult: String,
        textSource: String,
        textResult: String
    ): Boolean = synchronized(lock) {
        val metaParts = metaResult.split("|||")
        if (language !in listOf("th", "en") || metaParts.size != 3 ||
            metaParts.any { it.isBlank() } || (textSource.isNotBlank() && textResult.isBlank())) {
            return@synchronized false
        }
        val code = cardNum.trim().uppercase(Locale.ROOT)
        if (!code.matches(Regex("[A-Z0-9][A-Z0-9_-]{2,24}"))) return@synchronized false
        ensureLoaded(context)
        val original = user ?: return@synchronized false
        val doc = JSONObject(original.toString())
        val cards = doc.optJSONObject("cards") ?: JSONObject().also { doc.put("cards", it) }
        val card = cards.optJSONObject(code) ?: JSONObject().also { cards.put(code, it) }

        fun putDraft(kind: String, source: String, result: String) {
            if (source.isBlank()) return
            val hash = sourceHash(source)
            val existing = card.optJSONObject(kind)
            val entry = if (existing?.optString("sha256") == hash) existing
                else JSONObject().put("sha256", hash)
            entry.put("draft_$language", result.trim())
            card.put(kind, entry)
        }
        putDraft("meta", metaSource, metaResult)
        putDraft("text", textSource, textResult)

        val atomic = atomicFile(context)
        val output = try {
            atomic.startWrite()
        } catch (error: Exception) {
            Log.e(TAG, "Cannot save translation draft", error)
            return@synchronized false
        }
        try {
            output.write(doc.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(output)
            user = doc
            true
        } catch (error: Exception) {
            atomic.failWrite(output)
            Log.e(TAG, "Failed saving translation draft", error)
            false
        }
    }

    private fun persist(
        context: Context, cardNum: String, kind: String,
        source: String, language: String, result: String, reviewed: Boolean
    ): Boolean = synchronized(lock) {
        if (kind !in listOf("meta", "text") || language !in listOf("th", "en") ||
            !valid(source, result, language, kind)) return@synchronized false
        val code = cardNum.trim().uppercase(Locale.ROOT)
        if (!code.matches(Regex("[A-Z0-9][A-Z0-9_-]{2,24}"))) return@synchronized false
        ensureLoaded(context)
        val original = user ?: return@synchronized false
        // Work on a copy so a failed write cannot appear saved in memory.
        val doc = JSONObject(original.toString())
        val cards = doc.optJSONObject("cards") ?: JSONObject().also { doc.put("cards", it) }
        val card = cards.optJSONObject(code) ?: JSONObject().also { cards.put(code, it) }
        val hash = sourceHash(source)
        val existing = card.optJSONObject(kind)
        if (!reviewed && existing?.optString("sha256") == hash &&
            existing.optBoolean("reviewed_$language", false)
        ) return@synchronized true
        val entry = if (existing?.optString("sha256") == hash) existing else JSONObject().apply {
            put("sha256", hash)
        }
        entry.put(language, result.trim())
        if (reviewed) entry.put("reviewed_$language", true)
        card.put(kind, entry)
        val atomic = atomicFile(context)
        val output = try {
            atomic.startWrite()
        } catch (error: Exception) {
            Log.e(TAG, "Cannot write translation overlay", error)
            return@synchronized false
        }
        try {
            output.write(doc.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(output)
            user = doc
            Log.i(TAG, "Saved $code/$kind/$language in private overlay")
            true
        } catch (error: Exception) {
            atomic.failWrite(output)
            Log.e(TAG, "Failed saving translation", error)
            false
        }
    }
}
