package com.example.conantcg.utils

/**
 * Detective Conan TCG terminology, shared by Thai / English translation.
 *
 * The glossary helps the model keep official Japanese game terms consistent.
 * The post-processing pass ONLY fixes recognised leftover terms; it does not
 * rewrite conditions, numbers, card names, or the structure of card effects.
 *
 * Thai / English renderings here are app conventions, not official translations.
 */
object ConanTcgTerminology {

    private data class Term(val japanese: String, val thai: String, val english: String)

    // Use full phrases before short words. Do not use these as a general-purpose
    // Japanese-to-Thai translator: the model must translate sentence grammar.
    private val glossary = listOf(
        Term("カードの能力", "ความสามารถของการ์ด", "Card Ability"),
        Term("怪盗キッド", "จอมโจรคิด", "Kaitou Kid"),
        Term("黒羽快斗", "คุโรบะ ไคโตะ", "Kaito Kuroba"),
        Term("名乗り状態", "สถานะประกาศตัว", "Declared state"),
        Term("突撃", "จู่โจม", "Rush"),
        Term("ターン１回", "เทิร์นละ 1 ครั้ง", "Once per turn"),
        Term("ターン1回", "เทิร์นละ 1 ครั้ง", "Once per turn"),
        Term("事件解決", "ไขคดีสำเร็จ", "Case Resolved"),
        Term("解決編", "ช่วงไขคดี", "Resolution Phase"),
        Term("事件編", "ช่วงสืบคดี", "Case Phase"),
        Term("パートナーエリア", "โซนพาร์ทเนอร์", "Partner Area"),
        Term("FILEエリア", "โซน FILE", "FILE Area"),
        Term("ファイルエリア", "โซน FILE", "FILE Area"),
        Term("証拠エリア", "โซนหลักฐาน", "Evidence Area"),
        Term("リムーブエリア", "โซนรีมูฟ", "Remove Area"),
        Term("オートフェイズ", "ออโต้เฟส", "Auto Phase"),
        Term("メインフェイズ", "เมนเฟส", "Main Phase"),
        Term("エンドフェイズ", "เอนด์เฟส", "End Phase"),
        Term("ネクストヒント", "เน็กซ์ฮินต์", "Next Hint"),
        Term("パートナー", "พาร์ทเนอร์", "Partner"),
        Term("アシスト", "แอสซิสต์", "Assist"),
        Term("アクティブ", "แอ็กทีฟ", "Active"),
        Term("スリープ", "สลีป", "Sleep"),
        Term("カットイン", "คัตอิน", "Cut-in"),
        Term("ヒラメキ", "ฮิราเมกิ", "Hirameki"),
        Term("変装", "แปลงโฉม", "Disguise"),
        Term("推理", "สืบสวน", "Deduction"),
        Term("ミスリード", "มิสลีด", "Mislead"),
        Term("コンタクト", "คอนแทกต์", "Contact"),
        Term("アクション", "แอ็กชัน", "Action"),
        Term("リムーブ", "รีมูฟ", "Remove"),
        Term("事件カード", "การ์ดคดี", "Case Card"),
        Term("イベントカード", "การ์ดอีเวนต์", "Event Card"),
        Term("キャラクターカード", "การ์ดตัวละคร", "Character Card"),
        Term("キャラカード", "การ์ดตัวละคร", "Character Card"),
        Term("キャラクター", "ตัวละคร", "Character"),
        Term("キャラ", "ตัวละคร", "Character"),
        Term("証拠", "หลักฐาน", "Evidence"),
        Term("手札", "การ์ดบนมือ", "Hand"),
        Term("デッキ", "เด็ค", "Deck"),
        Term("カード", "การ์ด", "Card"),
        Term("エリア", "โซน", "Area"),
        Term("現場", "สนาม", "Field"),
        Term("登場", "ลงสนาม", "Play"),
        Term("宣言", "ประกาศ", "Declare"),
        Term("疾風", "ชิปปุ", "Shipu")
    )

    // Bracketed keyword markers have stronger conventions than prose terms.
    // The tags on cards are NOT always identical to an action in a sentence.
    private val keywordLabels = listOf(
        Term("ターン１回", "[เทิร์นละ 1 ครั้ง]", "[Once per turn]"),
        Term("突撃", "[จู่โจม]", "[Rush]"),
        Term("ターン1回", "[เทิร์นละ 1 ครั้ง]", "[Once per turn]"),
        Term("事件解決", "[ไขคดีสำเร็จ]", "[Case Resolved]"),
        Term("スリープ", "[Sleep]", "[Sleep]"),
        Term("アクティブ", "[Active]", "[Active]"),
        Term("アシスト", "[Assist]", "[Assist]"),
        Term("カットイン", "[คัตอิน]", "[Cut-in]"),
        Term("ヒラメキ", "[ฮิราเมกิ]", "[Hirameki]"),
        Term("変装", "[แปลงโฉม]", "[Disguise]"),
        Term("解決編", "[ช่วงไขคดี]", "[Resolution Phase]"),
        Term("パートナー", "[พาร์ทเนอร์]", "[Partner]"),
        Term("カードの能力", "[ความสามารถของการ์ด]", "[Card Ability]"),
        Term("登場時", "[เมื่อลงสนาม]", "[When played]"),
        Term("宣言", "[ประกาศ]", "[Declare]")
    )

    /** Only full, unambiguous character names are mapped. Never replace short aliases
     *  such as Rei, Ai, Ran, Date, or Gin inside an ability sentence. */
    private data class CharacterName(
        val japanese: String,
        val thai: String,
        val romanized: List<String>
    )

    private val characterNames = listOf(
        CharacterName("降谷零", "ฟุรุยะ เรย์", listOf("Furuya Rei", "Rei Furuya")),
        CharacterName("諸伏景光", "โมโรฟุชิ ฮิโรมิตสึ", listOf("Morofushi Hiromitsu", "Hiromitsu Morofushi")),
        CharacterName("伊達航", "ดาเตะ วาตารุ", listOf("Date Wataru", "Wataru Date")),
        CharacterName("萩原研二", "ฮากิวาระ เคนจิ", listOf("Hagiwara Kenji", "Kenji Hagiwara")),
        CharacterName("松田陣平", "มัตสึดะ จินเปย์", listOf("Matsuda Jinpei", "Jinpei Matsuda")),
        CharacterName("江戸川コナン", "เอโดงาวะ โคนัน", listOf("Edogawa Conan", "Conan Edogawa")),
        CharacterName("工藤新一", "คุโด้ ชินอิจิ", listOf("Kudo Shinichi", "Shinichi Kudo")),
        CharacterName("毛利蘭", "โมริ รัน", listOf("Mouri Ran", "Ran Mouri", "Mori Ran", "Ran Mori")),
        CharacterName("灰原哀", "ไฮบาระ ไอ", listOf("Haibara Ai", "Ai Haibara")),
        CharacterName("安室透", "อามุโร่ โทรุ", listOf("Amuro Toru", "Toru Amuro")),
        CharacterName("赤井秀一", "อากาอิ ชูอิจิ", listOf("Akai Shuichi", "Shuichi Akai")),
        CharacterName("服部平次", "ฮัตโตริ เฮย์จิ", listOf("Hattori Heiji", "Heiji Hattori")),
        CharacterName("遠山和葉", "โทยามะ คาสึฮะ", listOf("Toyama Kazuha", "Kazuha Toyama")),
        CharacterName("黒羽快斗", "คุโรบะ ไคโตะ", listOf("Kuroba Kaito", "Kaito Kuroba")),
        CharacterName("怪盗キッド", "จอมโจรคิด", listOf("Kaitou Kid", "Kaito Kid", "Phantom Thief Kid")),
        CharacterName("世良真純", "เซระ มาสึมิ", listOf("Sera Masumi", "Masumi Sera"))
    )

    /** Add to the Gemini prompt, not as a substitute for translating grammar. */
    fun promptGlossary(languageCode: String): String {
        val thai = languageCode.equals("th", ignoreCase = true)
        val target = if (thai) "Thai" else "English"
        val definitions = glossary.joinToString("\n") { term ->
            "${term.japanese} = ${if (thai) term.thai else term.english}"
        }
        val tags = keywordLabels.joinToString("\n") { term ->
            "【${term.japanese}】 = ${if (thai) term.thai else term.english}"
        }
        val nameRules = if (thai) characterNames.joinToString("\n") { character ->
            "${character.japanese} / ${character.romanized.joinToString(" / ")} = ${character.thai}"
        } else ""
        return """
            Mandatory Conan TCG glossary ($target):
            $definitions

            Keyword markers (preserve square brackets exactly):
            $tags

            Thai character name spellings (apply when translating into Thai; preserve existing square brackets):
            $nameRules

            Translate the WHOLE original sentence and every heading into $target.
            Translate Japanese fragments even when adjacent to translated text.
            Keep every number, AP, LP, FILE, card count, condition, timing and negation unchanged.
            Do not translate proper card names by blindly replacing substrings.
            IMPORTANT: 怪盗キッド is a PRINTED CARD NAME meaning จอมโจรคิด (Kaitou Kid), NOT 黒羽快斗 (คุโรบะ ไคโตะ).
            Do not substitute an alter ego / civilian identity for the name written on the card.
            〖突撃〗 is a keyword, not a declaration of the character's actual name.
            Interpret every card effect from the original Japanese: preserve triggers, costs (before colon), targets, conditional clauses, and timing.
            Write smooth complete Thai/English sentences without adding extra effects or changing game actions.
            No commentary, no invented effects, and no unfinished Japanese clauses.
        """.trimIndent()
    }

    /**
     * Deterministically cleans up *known* unconverted terminology in Gemini output.
     * Should be run BEFORE validating and saving the translated result to cache.
     */
    fun normalizeTranslation(result: String, languageCode: String): String {
        if (result.isBlank()) return result
        val thai = languageCode.equals("th", ignoreCase = true)
        var output = result

        // Full names only, so words like "Date" and "Rei" cannot corrupt effect text.
        // Keep existing [brackets] around card-name references and preserve numbers.
        if (thai) {
            for (character in characterNames) {
                output = output.replace(character.japanese, character.thai)
                for (alias in character.romanized) {
                    val regex = Regex(
                        "(?<![A-Za-z])" + Regex.escape(alias) + "(?![A-Za-z])",
                        RegexOption.IGNORE_CASE
                    )
                    output = regex.replace(output, character.thai)
                }
            }
        }

        // Repair bilingual compounds BEFORE a generic エリア replacement can split them.
        if (thai) {
            output = output
                .replace("พาร์ทเนอร์エリア", "โซนพาร์ทเนอร์")
                .replace("Partnerエリア", "โซนพาร์ทเนอร์")
                .replace("พาร์ทเนอร์Area", "โซนพาร์ทเนอร์")
                .replace("PartnerArea", "โซนพาร์ทเนอร์")
        }

        // Resolve complete Japanese keyword labels first, before generic terms.
        for (term in keywordLabels) {
            val replacement = if (thai) term.thai else term.english
            for ((left, right) in listOf("【" to "】", "〖" to "〗", "［" to "］", "[" to "]")) {
                output = output.replace(left + term.japanese + right, replacement)
            }
        }

        // Prioritize long terms so パートナーエリア doesn't become a mixed word.
        val ordered = glossary.sortedByDescending { it.japanese.length }
        for (term in ordered) {
            output = output.replace(term.japanese, if (thai) term.thai else term.english)
        }

        // The prior v3 translator sometimes left half-translated compound words.
        if (thai) {
            output = output
                .replace("พาร์ทเนอร์Area", "โซนพาร์ทเนอร์")
                .replace("PartnerArea", "โซนพาร์ทเนอร์")
                .replace("พาร์ทเนอร์エリア", "โซนพาร์ทเนอร์")
                .replace("Partnerエリア", "โซนพาร์ทเนอร์")
                .replace("ความสามารถของCard", "ความสามารถของการ์ด")
                .replace("ความสามารถของカード", "ความสามารถของการ์ด")
                // Canonical tag spelling, even if Gemini wrote the Thai transliteration.
                .replace("[สลีป]", "[Sleep]")
                .replace("[แอ็กทีฟ]", "[Active]")
                .replace("[แอสซิสต์]", "[Assist]")
                // Standalone English conjunction only: won't modify Hand, Sand, etc.
                .replace(Regex("(?<![A-Za-z])and(?![A-Za-z])", RegexOption.IGNORE_CASE), "และ")
        }

        return normalizeCardNameReferenceBrackets(
            normalizeKnownKeywordBrackets(output, languageCode),
            languageCode
        )
    }

    /**
     * Source-aware correction for only a SMALL, reviewed set of printed card titles.
     * This intentionally does not rewrite effect-body card references or alias names.
     * Only modify a metadata result with the expected NAME ||| TYPE ||| COLOR format.
     */
    fun correctPrintedCardName(source: String, translated: String, languageCode: String): String {
        if (!languageCode.equals("th", ignoreCase = true)) return translated
        // Effect-body references are corrected only when the original Japanese
        // contains 怪盗キッド and does NOT mention 黒羽快斗, so two real card names
        // never get conflated when both characters are referenced together.
        if (!source.contains(" ||| ")) {
            return if (source.contains("怪盗キッド") && !source.contains("黒羽快斗")) {
                translated.replace("คุโรบะ ไคโตะ", "จอมโจรคิด")
            } else translated
        }
        val sourceName = source.substringBefore(" ||| ").trim()
        val officialName = when (sourceName) {
            "服部平次＆怪盗キッド", "服部平次&怪盗キッド" -> "ฮัตโตริ เฮย์จิ & จอมโจรคิด"
            "キャンティ＆コルン", "キャンティ&コルン" -> "เคียนติ & คอร์น"
            else -> null
        } ?: return translated
        val fields = translated.split("|||", limit = 3).map { it.trim() }
        if (fields.size != 3 || fields.any { it.isBlank() }) return translated
        return listOf(officialName, fields[1], fields[2]).joinToString(" ||| ")
    }

    /**
     * An inexpensive safety check: no existing ASCII/fullwidth digits may disappear;
     * AP+ / LP+ figures cannot change. Kanji numerals are not compared here.
     * Only used for NEW model responses, not for displaying older cached results.
     */
    fun preservesNumericalFacts(source: String, translated: String): Boolean =
        numericalFactsIssue(source, translated) == null

    /** Explain the first mismatch so the mobile editor can show the user what to fix. */
    fun numericalFactsIssue(source: String, translated: String): String? {
        // NFKC handles full-width digits; remove grouping commas, e.g. AP8,000.
        fun normalize(value: String): String =
            java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
                .replace(Regex("(?<=\\d),(?=\\d{3}(?!\\d))"), "")

        fun normalizeNumberWords(value: String): String {
            val small = mapOf(
                "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4,
                "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
                "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13,
                "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17,
                "eighteen" to 18, "nineteen" to 19
            )
            val tens = mapOf(
                "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
                "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90
            )
            val thai = mapOf(
                "ศูนย์" to "0", "หนึ่ง" to "1", "เอ็ด" to "1", "สอง" to "2",
                "สาม" to "3", "สี่" to "4", "ห้า" to "5", "หก" to "6",
                "เจ็ด" to "7", "แปด" to "8", "เก้า" to "9", "สิบ" to "10",
                "ยี่สิบ" to "20", "สามสิบ" to "30", "สี่สิบ" to "40",
                "ห้าสิบ" to "50", "หกสิบ" to "60", "เจ็ดสิบ" to "70",
                "แปดสิบ" to "80", "เก้าสิบ" to "90"
            )
            var output = value
            // Convert complete English number phrases (e.g. "twenty-one", "three hundred").
            val numberWords = (small.keys + tens.keys + listOf("hundred", "thousand"))
                .sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
            val phrase = Regex(
                "\\b(?:$numberWords)(?:[ -]+(?:and[ -]+)?(?:$numberWords))*\\b",
                RegexOption.IGNORE_CASE
            )
            output = phrase.replace(output) { match ->
                var total = 0
                var current = 0
                for (word in match.value.lowercase().split(Regex("[ -]+"))) {
                    when {
                        word == "and" -> Unit
                        small[word] != null -> current += small.getValue(word)
                        tens[word] != null -> current += tens.getValue(word)
                        word == "hundred" -> current = maxOf(current, 1) * 100
                        word == "thousand" -> {
                            total += maxOf(current, 1) * 1000
                            current = 0
                        }
                    }
                }
                (total + current).toString()
            }
            for ((word, digit) in thai.entries.sortedByDescending { it.key.length }) {
                output = output.replace(word, digit)
            }
            return output
        }

        val normalizedSource = normalize(source)
        val normalizedResult = normalize(normalizeNumberWords(translated))

        // [Once per turn] is equivalent to 【ターン1】 / 【ターン1回】.
        // Ignore only the '1' within those exact Japanese keyword markers.
        // Never ignore arbitrary '1' elsewhere, such as the number of cards.
        val oncePerTurnSource = Regex("""[【\[（(〖［]\s*ターン\s*1\s*回?\s*[】\]）)〗］]""")
        val turnOnceCount = oncePerTurnSource.findAll(normalizedSource).count()
        val sourceWithoutTurnMarkers = oncePerTurnSource.replace(normalizedSource, "")

        if (turnOnceCount > 0) {
            val oncePerTurnResult = Regex(
                """(?i)(?:once\s+(?:per|each)\s+turn|one\s+time\s+per\s+turn|1\s+time\s+per\s+turn|เทิร์นละ\s*(?:1|หนึ่ง)\s*ครั้ง|ターン\s*1\s*回?)"""
            )
            if (oncePerTurnResult.findAll(normalizedResult).count() < turnOnceCount) {
                return "คำแปลยังไม่ระบุเงื่อนไข ‘เทิร์นละ 1 ครั้ง’ ให้ครบ"
            }
        }

        // Keep all remaining numerical quantities, including repeated counts.
        val sourceNumbers = Regex("\\d+")
            .findAll(sourceWithoutTurnMarkers).map { it.value }.toList()
        val availableNumbers = Regex("\\d+")
            .findAll(normalizedResult).map { it.value }.toMutableList()
        val missingNumbers = mutableListOf<String>()
        for (number in sourceNumbers) {
            if (!availableNumbers.remove(number)) missingNumbers += number
        }
        if (missingNumbers.isNotEmpty()) {
            return "ตัวเลขในคำแปลไม่ครบ: ${missingNumbers.joinToString(", ")}" 
        }
        if (availableNumbers.isNotEmpty()) {
            return "พบตัวเลขเพิ่มจากต้นฉบับ: ${availableNumbers.joinToString(", ")}" 
        }

        // Verify every explicit AP/LP value AND its +/- sign separately.
        // Merely having the same digits elsewhere in the text is not enough.
        val statRegex = Regex("""(?i)(?<![A-Za-z])(?:AP|LP)\s*[+-]?\s*\d+""")
        fun stats(value: String) = statRegex.findAll(value)
            .map { it.value.uppercase().replace(Regex("\\s+"), "") }.toList()
        val availableStats = stats(normalizedResult).toMutableList()
        for (stat in stats(normalizedSource)) {
            if (!availableStats.remove(stat)) return "ค่า AP/LP ไม่ตรงต้นฉบับ (ต้องตรวจ $stat)"
        }
        if (availableStats.isNotEmpty()) return "พบค่า AP/LP เพิ่มจากต้นฉบับ (${availableStats.joinToString(", ")})"
        return null
    }

    /**
     * Normalize nested mixed wrappers only for known keyword labels:
     * [〖Sleep〗] -> [Sleep], [【ประกาศ】] -> [ประกาศ].
     * Does not change arbitrary card-name square brackets or effect body text.
     */
    private fun normalizeKnownKeywordBrackets(text: String, languageCode: String): String {
        var output = text
        val thai = languageCode.equals("th", ignoreCase = true)
        val canonical = listOf(
            "Sleep" to "[Sleep]", "สลีป" to "[Sleep]", "スリープ" to "[Sleep]",
            "Active" to "[Active]", "แอ็กทีฟ" to "[Active]", "アクティブ" to "[Active]",
            "Assist" to "[Assist]", "แอสซิสต์" to "[Assist]", "アシスト" to "[Assist]",
            "คัตอิน" to (if (thai) "[คัตอิน]" else "[Cut-in]"),
            "カットイン" to (if (thai) "[คัตอิน]" else "[Cut-in]"),
            "ประกาศ" to (if (thai) "[ประกาศ]" else "[Declare]"),
            "宣言" to (if (thai) "[ประกาศ]" else "[Declare]"),
            "จู่โจม" to (if (thai) "[จู่โจม]" else "[Rush]"),
            "突撃" to (if (thai) "[จู่โจม]" else "[Rush]"),
            "เทิร์นละ 1 ครั้ง" to (if (thai) "[เทิร์นละ 1 ครั้ง]" else "[Once per turn]"),
            // English labels sometimes remain in otherwise complete Thai AI output.
            // Change only bracketed tags; never rewrite ordinary effect sentences.
            "Once per turn" to (if (thai) "[เทิร์นละ 1 ครั้ง]" else "[Once per turn]"),
            "Card Ability" to (if (thai) "[ความสามารถของการ์ด]" else "[Card Ability]"),
            "Cut-in" to (if (thai) "[คัตอิน]" else "[Cut-in]"),
            "Declare" to (if (thai) "[ประกาศ]" else "[Declare]"),
            "Rush" to (if (thai) "[จู่โจม]" else "[Rush]"),
            "When played" to (if (thai) "[เมื่อลงสนาม]" else "[When played]"),
            "Next Hint" to (if (thai) "[เน็กซ์ฮินต์]" else "[Next Hint]"),
        )
        val opening = "(?:\\[|【|〖|［)"
        val closing = "(?:\\]|】|〗|］)"
        for ((key, target) in canonical) {
            val expression = Regex(
                "(?:$opening\\s*){1,3}${Regex.escape(key)}(?:\\s*$closing){1,3}",
                RegexOption.IGNORE_CASE
            )
            output = expression.replace(output, target)
        }
        if (thai) {
            // Normalize a partner-color keyword only when it is a full tag.
            // Do not change "Green" in prose or a character's printed name.
            val partnerColors = mapOf(
                "green" to "เขียว", "blue" to "น้ำเงิน", "red" to "แดง",
                "yellow" to "เหลือง", "white" to "ขาว", "black" to "ดำ",
                "gray" to "เทา", "grey" to "เทา",
                "緑" to "เขียว", "青" to "น้ำเงิน", "赤" to "แดง",
                "黄" to "เหลือง", "白" to "ขาว", "黒" to "ดำ", "灰" to "เทา",
                "เขียว" to "เขียว", "น้ำเงิน" to "น้ำเงิน", "แดง" to "แดง",
                "เหลือง" to "เหลือง", "ขาว" to "ขาว", "ดำ" to "ดำ", "เทา" to "เทา"
            )
            val partnerColorTag = Regex(
                """(?:\[|【|〖|［){1,3}\s*(?:Partner|พาร์ทเนอร์|パートナー)\s*(?:สี\s*)?(Green|Blue|Red|Yellow|White|Black|Gray|Grey|緑|青|赤|黄|白|黒|灰|เขียว|น้ำเงิน|แดง|เหลือง|ขาว|ดำ|เทา)\s*(?:\]|】|〗|］){1,3}""",
                RegexOption.IGNORE_CASE
            )
            output = partnerColorTag.replace(output) { match ->
                val color = partnerColors[match.groupValues[1].lowercase()]
                if (color != null) "[พาร์ทเนอร์สี$color]" else match.value
            }
        }
        return output
    }

    /** Remove only redundant name-reference wrappers in Thai card effects. */
    private fun normalizeCardNameReferenceBrackets(text: String, languageCode: String): String {
        if (!languageCode.equals("th", ignoreCase = true)) return text

        // [[ชื่อการ์ด [โทยามะ คาสึฮะ]]] -> [ชื่อการ์ด: โทยามะ คาสึฮะ]
        // This matches a complete one-name reference, never arbitrary nested effects.
        val labelledName = Regex(
            """\[{1,2}\s*(?:ชื่อการ์ด|Card\s+Name)\s*[:：]?\s*\[\s*([^\[\]\r\n]+?)\s*\]\s*\]{1,2}""",
            RegexOption.IGNORE_CASE
        )
        var output = labelledName.replace(text) { match ->
            "[ชื่อการ์ด: ${match.groupValues[1].trim()}]"
        }

        // [[โทยามะ คาสึฮะ]] -> [โทยามะ คาสึฮะ] only for known names.
        // Do not strip layers from unknown or intentionally nested card syntax.
        val repeatedKnownName = Regex("""\[\[\s*([^\[\]\r\n]+?)\s*\]\]""")
        output = repeatedKnownName.replace(output) { match ->
            val name = match.groupValues[1].trim()
            if (characterNames.any { it.thai == name }) "[$name]" else match.value
        }
        return output
    }

}
