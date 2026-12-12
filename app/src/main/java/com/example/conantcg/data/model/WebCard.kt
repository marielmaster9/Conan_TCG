package com.example.conantcg.data.model

import com.example.conantcg.utils.CategoryMap
import com.google.gson.annotations.SerializedName
import org.json.JSONObject
import org.jsoup.parser.Parser

data class WebCard(
    @SerializedName("id") val id: String = "",
    @SerializedName(value = "cardId", alternate = ["card_id"]) val cardId: String = "",
    @SerializedName(value = "cardNum", alternate = ["card_num"]) val cardNum: String = "",
    @SerializedName(value = "name", alternate = ["title"]) val name: String = "",
    @SerializedName("type") val type: String = "",
    @SerializedName("color") val color: String = "",
    @SerializedName("rarity") val rarity: String = "",
    @SerializedName("ap") val ap: String = "",
    @SerializedName("lp") val lp: String = "",
    @SerializedName("cost") val cost: String = "",
    @SerializedName("feature") val feature: String = "",
    @SerializedName("cut_in") val cut_in: String = "",
    @SerializedName("hirameki") val hirameki: String = "",
    @SerializedName("henso") val henso: String = "",
    @SerializedName(value = "imageUrl", alternate = ["image_url", "image"]) val imageUrl: String = "",
    @SerializedName(value = "pack", alternate = ["package"]) val pack: String = "",

    // ฟิลด์สำหรับคำแปลภาษาไทยและข้อมูลเสริม
    @SerializedName(value = "nameTh", alternate = ["name_th"]) val nameTh: String? = null,
    @SerializedName("text") val text: String? = null,
    @SerializedName("text_formatted") val textFormatted: String? = null,

    @SerializedName("category1") val category1: String? = null,
    @SerializedName("category2") val category2: String? = null,
    @SerializedName("category3") val category3: String? = null
) {
    /** Decodes HTML entities from older cached records and current scraper data. */
    fun decodedHtmlEntities(): WebCard = copy(
        id = decodeHtml(id), cardId = decodeHtml(cardId), cardNum = decodeHtml(cardNum),
        name = decodeHtml(name), type = decodeHtml(type), color = decodeHtml(color),
        rarity = decodeHtml(rarity), ap = decodeHtml(ap), lp = decodeHtml(lp),
        cost = decodeHtml(cost), feature = decodeHtml(feature), cut_in = decodeHtml(cut_in),
        hirameki = decodeHtml(hirameki), henso = decodeHtml(henso),
        imageUrl = decodeHtml(imageUrl), pack = decodeHtml(pack),
        nameTh = nameTh?.let(::decodeHtml), text = text?.let(::decodeHtml),
        textFormatted = textFormatted?.let(::decodeHtml),
        category1 = category1?.let(::decodeHtml), category2 = category2?.let(::decodeHtml),
        category3 = category3?.let(::decodeHtml)
    )

    val categories: List<String> get() = listOfNotNull(category1, category2, category3)
        .flatMap { it.split(",", "、") }.map { it.trim() }
        .filter { it.isNotEmpty() && !it.equals("null", true) }
        .map { CategoryMap.translate(it) }.distinct().ifEmpty { listOf("Others") }

    fun getPackCategory(): PackCategory = when {
        pack.contains("CT-D", true) || pack.contains("Start", true) -> PackCategory.STARTER
        pack.contains("CT-P", true) || pack.contains("Booster", true) -> PackCategory.BOOSTER
        else -> PackCategory.PROMO
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("card_id", cardId); put("card_num", cardNum); put("name", name)
        put("type", type); put("color", color); put("rarity", rarity); put("ap", ap)
        put("lp", lp); put("cost", cost); put("feature", feature); put("cut_in", cut_in)
        put("hirameki", hirameki); put("henso", henso); put("imageUrl", imageUrl)
        put("pack", pack)
        put("name_th", nameTh)
        put("text", text); put("text_formatted", textFormatted)
        put("category1", category1); put("category2", category2); put("category3", category3)
    }

    companion object {
        private fun decodeHtml(value: String): String {
            var decoded = value
            repeat(3) {
                val next = Parser.unescapeEntities(decoded, false)
                if (next == decoded) return decoded
                decoded = next
            }
            return decoded
        }

        fun fromJson(json: JSONObject): WebCard = WebCard(
            id = decodeHtml(json.optString("id")),
            cardId = decodeHtml(json.optString("card_id").ifEmpty { json.optString("cardId") }),
            cardNum = decodeHtml(json.optString("card_num").ifEmpty { json.optString("cardNum") }),
            name = decodeHtml(json.optString("title").ifEmpty { json.optString("name") }),
            type = decodeHtml(json.optString("type")),
            color = decodeHtml(json.optString("color")),
            rarity = decodeHtml(json.optString("rarity")),
            ap = decodeHtml(json.optString("ap")),
            lp = decodeHtml(json.optString("lp")),
            cost = decodeHtml(json.optString("cost")),
            feature = decodeHtml(json.optString("feature")),
            cut_in = decodeHtml(json.optString("cut_in")),
            hirameki = decodeHtml(json.optString("hirameki")),
            henso = decodeHtml(json.optString("henso")),
            imageUrl = decodeHtml(json.optString("imageUrl").ifEmpty { json.optString("image_url") }),
            pack = decodeHtml(json.optString("package").ifEmpty { json.optString("pack") }),
            nameTh = decodeHtml(json.optString("name_th").ifEmpty { json.optString("nameTh") }).ifEmpty { null },
            text = decodeHtml(json.optString("text")).ifEmpty { null },
            textFormatted = decodeHtml(json.optString("text_formatted")).ifEmpty { null },
            category1 = decodeHtml(json.optString("category1")).ifEmpty { null },
            category2 = decodeHtml(json.optString("category2")).ifEmpty { null },
            category3 = decodeHtml(json.optString("category3")).ifEmpty { null }
        )
    }
}

enum class PackCategory(val title: String) { STARTER("Starter Deck"), BOOSTER("Booster Pack"), PROMO("Promo Cards") }
