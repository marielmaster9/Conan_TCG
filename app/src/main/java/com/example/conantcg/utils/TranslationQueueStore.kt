package com.example.conantcg.utils

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.example.conantcg.data.model.WebCard
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class TranslationQueueStatus { QUEUED, TRANSLATING, READY, REVIEWED, FAILED }

data class TranslationQueueEntry(
    val id: String,
    val cardNum: String,
    val cardId: String,
    val cardName: String,
    val language: String,
    val metaSource: String,
    val textSource: String,
    val status: TranslationQueueStatus,
    val error: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

data class TranslationQueueSnapshot(val entries: List<TranslationQueueEntry>, val paused: Boolean) {
    val total: Int get() = entries.size
    val queued: Int get() = entries.count { it.status == TranslationQueueStatus.QUEUED }
    val translating: Int get() = entries.count { it.status == TranslationQueueStatus.TRANSLATING }
    val ready: Int get() = entries.count { it.status == TranslationQueueStatus.READY }
    val reviewed: Int get() = entries.count { it.status == TranslationQueueStatus.REVIEWED }
    val failed: Int get() = entries.count { it.status == TranslationQueueStatus.FAILED }
    val completed: Int get() = ready + reviewed
}

/** Persistent, source-hash-aware queue for newly discovered card translations. */
object TranslationQueueStore {
    private const val TAG = "TranslationQueueStore"
    private const val FILE_NAME = "translation_queue.json"
    private const val PREFS = "TranslationQueue"
    private const val PAUSED_KEY = "paused"
    private val lock = Any()

    fun metaSource(card: WebCard): String =
        "${card.name} ||| ${card.type} ||| ${card.color}"

    fun textSource(card: WebCard): String {
        fun clean(value: String): String = value.replace(Regex("<.*?>"), "").trim()
        val feature = clean(card.feature)
        val cutIn = clean(card.cut_in)
        val hirameki = clean(card.hirameki)
        val henso = clean(card.henso)
        return buildString {
            if (feature.isNotBlank() && feature != "null") append("★[カードの能力]\n").append(feature).append("\n\n")
            if (cutIn.isNotBlank() && cutIn != "null") append("♣[カットイン]\n").append(cutIn).append("\n\n")
            if (hirameki.isNotBlank() && hirameki != "null") append("♦[ヒラメキ]\n").append(hirameki).append("\n\n")
            if (henso.isNotBlank() && henso != "null") append("♠[変装]\n").append(henso)
        }.trim()
    }

    /** Finds only missing or stale translations; reviewed and valid bundled text is left untouched. */
    fun enqueueMissing(context: Context, cards: List<WebCard>): Int = synchronized(lock) {
        val app = context.applicationContext
        val current = read(app).associateBy { it.id }.toMutableMap()
        var added = 0

        for (card in cards) {
            val number = card.cardNum.trim().uppercase(Locale.ROOT)
            if (!number.matches(Regex("[A-Z0-9][A-Z0-9_-]{2,24}"))) continue
            val meta = metaSource(card)
            if (card.name.isBlank() || card.type.isBlank() || card.color.isBlank()) continue
            val text = textSource(card)

            for (language in listOf("th", "en")) {
                val storedMeta = OfflineTranslationStore.get(app, number, "meta", meta, language)
                val storedText = if (text.isNotBlank()) {
                    OfflineTranslationStore.get(app, number, "text", text, language)
                } else "not-needed"
                val id = identity(number, language, meta, text)
                // Drop queued work for the previous source even when this new source
                // already has a bundled or locally saved translation.
                current.entries.removeAll {
                    it.value.cardNum == number && it.value.language == language && it.key != id
                }
                if (storedMeta != null && storedText != null) {
                    val old = current[id]
                    if (old != null && old.status !in listOf(TranslationQueueStatus.READY, TranslationQueueStatus.REVIEWED)) {
                        val reviewed = OfflineTranslationStore.isReviewed(app, number, "meta", meta, language) &&
                            (text.isBlank() || OfflineTranslationStore.isReviewed(app, number, "text", text, language))
                        current[id] = old.copy(
                            status = if (reviewed) TranslationQueueStatus.REVIEWED else TranslationQueueStatus.READY,
                            error = "",
                            updatedAt = System.currentTimeMillis()
                        )
                    }
                    continue
                }
                val old = current[id]
                if (old == null || old.status in listOf(TranslationQueueStatus.READY, TranslationQueueStatus.REVIEWED)) {
                    current[id] = TranslationQueueEntry(
                        id = id,
                        cardNum = number,
                        cardId = card.cardId.ifBlank { number },
                        cardName = card.name,
                        language = language,
                        metaSource = meta,
                        textSource = text,
                        status = TranslationQueueStatus.QUEUED
                    )
                    if (old == null) added++
                }
            }
        }
        write(app, current.values.toList())
        added
    }

    fun snapshot(context: Context): TranslationQueueSnapshot = synchronized(lock) {
        val entries = read(context.applicationContext).sortedWith(
            compareBy<TranslationQueueEntry> {
                when (it.status) {
                    TranslationQueueStatus.TRANSLATING -> 0
                    TranslationQueueStatus.QUEUED -> 1
                    TranslationQueueStatus.FAILED -> 2
                    TranslationQueueStatus.READY -> 3
                    TranslationQueueStatus.REVIEWED -> 4
                }
            }.thenByDescending { it.updatedAt }
        )
        TranslationQueueSnapshot(entries, isPaused(context))
    }

    fun isPaused(context: Context): Boolean = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PAUSED_KEY, false)

    fun setPaused(context: Context, paused: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(PAUSED_KEY, paused).apply()
    }

    fun claimNext(context: Context): TranslationQueueEntry? = synchronized(lock) {
        val app = context.applicationContext
        if (isPaused(app)) return@synchronized null
        val entries = read(app).toMutableList()
        val index = entries.indexOfFirst { it.status == TranslationQueueStatus.QUEUED }
        if (index < 0) return@synchronized null
        val claimed = entries[index].copy(
            status = TranslationQueueStatus.TRANSLATING,
            error = "",
            updatedAt = System.currentTimeMillis()
        )
        entries[index] = claimed
        write(app, entries)
        claimed
    }

    fun setStatus(context: Context, id: String, status: TranslationQueueStatus, error: String = "") {
        synchronized(lock) {
            val app = context.applicationContext
            val entries = read(app).map {
                if (it.id == id) it.copy(status = status, error = error.take(300), updatedAt = System.currentTimeMillis()) else it
            }
            write(app, entries)
        }
    }

    fun resetInterrupted(context: Context) {
        synchronized(lock) {
            val app = context.applicationContext
            val entries = read(app).map {
                if (it.status == TranslationQueueStatus.TRANSLATING) {
                    it.copy(status = TranslationQueueStatus.QUEUED, error = "", updatedAt = System.currentTimeMillis())
                } else it
            }
            write(app, entries)
        }
    }

    fun retryFailed(context: Context): Int = synchronized(lock) {
        val app = context.applicationContext
        var count = 0
        val entries = read(app).map {
            if (it.status == TranslationQueueStatus.FAILED) {
                count++
                it.copy(status = TranslationQueueStatus.QUEUED, error = "", updatedAt = System.currentTimeMillis())
            } else it
        }
        write(app, entries)
        count
    }

    private fun identity(cardNum: String, language: String, meta: String, text: String): String {
        val source = "$cardNum|$language|$meta|$text"
        return MessageDigest.getInstance("SHA-256").digest(source.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun atomicFile(context: Context) = AtomicFile(File(context.filesDir, FILE_NAME))

    private fun read(context: Context): List<TranslationQueueEntry> = try {
        val root = atomicFile(context).openRead().bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        val array = root.optJSONArray("items") ?: JSONArray()
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val language = item.optString("language")
                val status = runCatching { TranslationQueueStatus.valueOf(item.optString("status")) }.getOrNull()
                if (language !in listOf("th", "en") || status == null) continue
                add(TranslationQueueEntry(
                    id = item.optString("id"),
                    cardNum = item.optString("cardNum"),
                    cardId = item.optString("cardId"),
                    cardName = item.optString("cardName"),
                    language = language,
                    metaSource = item.optString("metaSource"),
                    textSource = item.optString("textSource"),
                    status = status,
                    error = item.optString("error"),
                    updatedAt = item.optLong("updatedAt", 0L)
                ))
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun write(context: Context, entries: List<TranslationQueueEntry>) {
        val root = JSONObject().put("schema", 1).put("items", JSONArray().apply {
            entries.forEach { item ->
                put(JSONObject()
                    .put("id", item.id)
                    .put("cardNum", item.cardNum)
                    .put("cardId", item.cardId)
                    .put("cardName", item.cardName)
                    .put("language", item.language)
                    .put("metaSource", item.metaSource)
                    .put("textSource", item.textSource)
                    .put("status", item.status.name)
                    .put("error", item.error)
                    .put("updatedAt", item.updatedAt))
            }
        })
        val atomic = atomicFile(context)
        val output = atomic.startWrite()
        try {
            output.write(root.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(output)
        } catch (error: Exception) {
            atomic.failWrite(output)
            Log.e(TAG, "Could not persist translation queue", error)
            throw error
        }
    }
}
