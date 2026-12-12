package com.example.conantcg.data.repository

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.example.conantcg.data.model.Deck
import com.example.conantcg.data.model.WebCard
import com.example.conantcg.data.remote.ConanScraper
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException

data class CardCatalogLoadResult(
    val cards: List<WebCard>,
    /** True only when a complete catalog was downloaded and safely written to cache. */
    val cacheUpdated: Boolean
)

class CardRepository(private val context: Context) {
    private val cacheFileName = "conan_cards_cache.json"
    private val collectionFileName = "user_collection.json"
    private val decksFileName = "user_decks.json"
    private val gson = Gson()

    suspend fun getCards(
        force: Boolean,
        onProgress: (Float, String) -> Unit
    ): CardCatalogLoadResult = withContext(Dispatchers.IO) {
        val cacheFile = File(context.cacheDir, cacheFileName)
        val backupCache = readCardCache(cacheFile)

        if (!force && backupCache.isNotEmpty()) {
            onProgress(1f, "Loaded ${backupCache.size} cards from cache")
            return@withContext CardCatalogLoadResult(backupCache, cacheUpdated = false)
        }

        var downloaded: List<WebCard> = emptyList()
        var lastError: Exception? = null
        for (attemptIndex in 0 until MAX_UPDATE_ATTEMPTS) {
            try {
                val attempt = attemptIndex + 1
                onProgress(0.05f, "Connecting to server (Attempt $attempt)...")
                val result = ConanScraper.fetchAllCards(onProgress)
                validateDownloadedCatalog(result, backupCache.size)
                downloaded = result
                break
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
                Log.w(TAG, "Catalog update attempt ${attemptIndex + 1} failed validation", error)
                if (attemptIndex + 1 < MAX_UPDATE_ATTEMPTS) {
                    onProgress(0f, "Update incomplete. Retrying in 2 seconds...")
                    delay(2000)
                }
            }
        }

        if (downloaded.isNotEmpty()) {
            return@withContext try {
                writeCatalogAtomically(cacheFile, downloaded)
                CardCatalogLoadResult(downloaded, cacheUpdated = true)
            } catch (error: Exception) {
                Log.e(TAG, "New catalog loaded, but safe cache write failed", error)
                onProgress(1f, "New cards loaded, but the offline copy could not be saved")
                CardCatalogLoadResult(downloaded, cacheUpdated = false)
            }
        }

        val reason = lastError?.message?.takeIf(String::isNotBlank)
        if (backupCache.isNotEmpty()) {
            onProgress(
                1f,
                "Update incomplete; kept saved catalog (${backupCache.size} cards). ${reason.orEmpty()}"
            )
            CardCatalogLoadResult(backupCache, cacheUpdated = false)
        } else {
            onProgress(1f, "Catalog update failed; no saved catalog is available. ${reason.orEmpty()}")
            CardCatalogLoadResult(emptyList(), cacheUpdated = false)
        }
    }

    private fun readCardCache(file: File): List<WebCard> {
        if (!file.exists()) return emptyList()
        return try {
            val json = file.readText()
            if (json.isBlank()) return emptyList()
            val array = JSONArray(json)
            val cards = buildList {
                for (index in 0 until array.length()) {
                    val card = WebCard.fromJson(array.getJSONObject(index)).decodedHtmlEntities()
                    if (card.id.isNotBlank() && card.cardNum.isNotBlank()) add(card)
                }
            }.distinctBy { it.id }
            if (cards.size < ConanScraper.MINIMUM_CATALOG_SIZE) {
                Log.w(TAG, "Ignoring undersized card cache (${cards.size} cards)")
                emptyList()
            } else cards
        } catch (error: Exception) {
            Log.w(TAG, "Saved card catalog could not be read", error)
            emptyList()
        }
    }

    private fun validateDownloadedCatalog(cards: List<WebCard>, previousCount: Int) {
        val validUnique = cards.asSequence()
            .filter { it.id.isNotBlank() && it.cardNum.isNotBlank() }
            .distinctBy { it.id }
            .count()
        require(validUnique >= ConanScraper.MINIMUM_CATALOG_SIZE) {
            "Only $validUnique valid cards were downloaded"
        }
        if (previousCount >= ConanScraper.MINIMUM_CATALOG_SIZE) {
            val minimumExpected = (previousCount * MINIMUM_RETAINED_CATALOG_RATIO).toInt()
            require(validUnique >= minimumExpected) {
                "Downloaded $validUnique cards, below the safe threshold of $minimumExpected"
            }
        }
    }

    private fun writeCatalogAtomically(file: File, cards: List<WebCard>) {
        val array = JSONArray().apply { cards.forEach { put(it.toJson()) } }
        val atomic = AtomicFile(file)
        val output = atomic.startWrite()
        try {
            output.write(array.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(output)
        } catch (error: Exception) {
            atomic.failWrite(output)
            throw IOException("Could not safely save the new card catalog", error)
        }
    }

    fun loadCollection(): Map<String, Int> {
        val file = File(context.filesDir, collectionFileName)
        if (!file.exists()) return emptyMap()
        return try {
            val type = object : TypeToken<Map<String, Int>>() {}.type
            gson.fromJson(file.readText(), type) ?: emptyMap()
        } catch (error: Exception) {
            Log.e(TAG, "Could not read collection", error)
            emptyMap()
        }
    }

    fun saveCollection(map: Map<String, Int>) {
        try {
            context.openFileOutput(collectionFileName, Context.MODE_PRIVATE).use {
                it.write(gson.toJson(map).toByteArray())
            }
        } catch (error: Exception) {
            Log.e(TAG, "Could not save collection", error)
        }
    }

    fun loadDecks(): List<Deck> {
        val file = File(context.filesDir, decksFileName)
        if (!file.exists()) return emptyList()
        return try {
            val type = object : TypeToken<List<Deck>>() {}.type
            gson.fromJson(file.readText(), type) ?: emptyList()
        } catch (error: Exception) {
            Log.e(TAG, "Could not read decks", error)
            emptyList()
        }
    }

    fun saveDecks(list: List<Deck>) {
        try {
            context.openFileOutput(decksFileName, Context.MODE_PRIVATE).use {
                it.write(gson.toJson(list).toByteArray())
            }
        } catch (error: Exception) {
            Log.e(TAG, "Could not save decks", error)
        }
    }

    private companion object {
        const val TAG = "CardRepository"
        const val MAX_UPDATE_ATTEMPTS = 2
        const val MINIMUM_RETAINED_CATALOG_RATIO = 0.90
    }
}
