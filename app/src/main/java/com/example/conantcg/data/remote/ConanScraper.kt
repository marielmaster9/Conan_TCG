package com.example.conantcg.data.remote

import android.util.Log
import com.example.conantcg.data.model.WebCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.IOException

object ConanScraper {
    private const val TAG = "ConanScraper"
    private const val BASE_URL = "https://www.takaratomy.co.jp/products/conan-cardgame/cardlist/"
    private const val MAX_PAGES = 200
    const val MINIMUM_CATALOG_SIZE = 500

    /** Returns only after pagination ends normally and the catalog passes a size sanity check. */
    suspend fun fetchAllCards(onProgress: (Float, String) -> Unit): List<WebCard> =
        withContext(Dispatchers.IO) {
            val allCards = linkedMapOf<String, WebCard>()
            var page = 1
            var emptyPageCount = 0
            var paginationEnded = false
            Log.d(TAG, "Starting card catalog download")

            try {
                while (page <= MAX_PAGES) {
                    val progress = (page / 30f).coerceAtMost(0.95f)
                    onProgress(progress, "Downloading")

                    val doc = try {
                        Jsoup.connect(BASE_URL)
                            .data("page", page.toString())
                            .userAgent("Mozilla/5.0")
                            .timeout(20000)
                            .maxBodySize(0)
                            .get()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        throw IOException("Could not download page $page", error)
                    }

                    val pageCards = parseHtml(doc.html())
                        .filter { it.id.isNotBlank() && it.cardNum.isNotBlank() }

                    if (pageCards.isEmpty()) {
                        emptyPageCount++
                        Log.d(TAG, "Page $page had no valid cards ($emptyPageCount/2)")
                        if (emptyPageCount >= 2) {
                            paginationEnded = true
                            break
                        }
                    } else {
                        emptyPageCount = 0
                        val sizeBefore = allCards.size
                        pageCards.forEach { card -> allCards.putIfAbsent(card.id, card) }
                        if (allCards.size == sizeBefore) {
                            Log.d(TAG, "Page $page repeated existing cards; pagination ended")
                            paginationEnded = true
                            break
                        }
                        Log.d(TAG, "Page $page: ${pageCards.size} cards, ${allCards.size} unique total")
                    }
                    page++
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Catalog fetch stopped at page $page", error)
                throw if (error is IOException) error else IOException(
                    "Could not read the card catalog at page $page", error
                )
            }

            if (!paginationEnded) {
                throw IOException("Catalog pagination did not finish within $MAX_PAGES pages")
            }
            if (allCards.size < MINIMUM_CATALOG_SIZE) {
                throw IOException(
                    "Only ${allCards.size} cards were found; refusing an incomplete catalog"
                )
            }

            Log.d(TAG, "Catalog complete: ${allCards.size} unique cards")
            onProgress(1f, "Downloaded ${allCards.size} cards")
            allCards.values.toList()
        }

    private fun parseHtml(html: String): List<WebCard> {
        val cards = mutableListOf<WebCard>()
        var idx = 0

        while (true) {
            val dataIndex = html.indexOf("data=", idx)
            if (dataIndex == -1) break
            val open = html.indexOf("{", dataIndex)
            if (open == -1 || open - dataIndex > 50) {
                idx = dataIndex + 5
                continue
            }

            var brace = 0
            var i = open
            var inString = false
            var escaped = false
            var close = -1
            while (i < html.length) {
                val char = html[i]
                if (char == '"' && !escaped) inString = !inString
                if (!inString) {
                    if (char == '{') brace++ else if (char == '}') brace--
                }
                escaped = char == '\\' && !escaped
                if (brace == 0) {
                    close = i
                    break
                }
                i++
            }

            if (close != -1) {
                try {
                    val rawJson = html.substring(open, close + 1)
                        .replace("&quot;", "\"")
                        .replace("\\&quot;", "\\\"")
                    val json = JSONObject(rawJson)
                    if (json.has("card_num")) {
                        val card = WebCard.fromJson(json).copy(
                            imageUrl = "https://www.takaratomy.co.jp/products/conan-cardgame/storage/card/" +
                                json.optString("main_path")
                        )
                        if (card.id.isNotBlank() && card.cardNum.isNotBlank()) cards.add(card)
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "Skipping an unreadable card record", error)
                }
                idx = close + 1
            } else {
                idx = open + 1
            }
        }
        return cards
    }
}
