package app.querr.lumix.core.parser

/**
 * Extracts ISO 3166-1 alpha-2 country code and Unicode emoji flag from a server remark/name.
 */
object CountryFlagResolver {

    data class CountryMatch(
        val countryCode: String,
        val flagEmoji: String,
    )

    private val keywordToIso: Map<String, String> = mapOf(
        "germany" to "DE", "frankfurt" to "DE", "berlin" to "DE", "munich" to "DE", "германия" to "DE",
        "netherlands" to "NL", "amsterdam" to "NL", "нидерланды" to "NL", "голландия" to "NL",
        "finland" to "FI", "helsinki" to "FI", "финляндия" to "FI",
        "sweden" to "SE", "stockholm" to "SE", "швеция" to "SE",
        "switzerland" to "CH", "zurich" to "CH", "швейцария" to "CH",
        "united states" to "US", "usa" to "US", "america" to "US", "new york" to "US", "los angeles" to "US", "dallas" to "US", "сша" to "US",
        "united kingdom" to "GB", "uk" to "GB", "london" to "GB", "великобритания" to "GB",
        "france" to "FR", "paris" to "FR", "франция" to "FR",
        "poland" to "PL", "warsaw" to "PL", "польша" to "PL",
        "austria" to "AT", "vienna" to "AT", "австрия" to "AT",
        "spain" to "ES", "madrid" to "ES", "испания" to "ES",
        "italy" to "IT", "milan" to "IT", "италия" to "IT",
        "turkey" to "TR", "istanbul" to "TR", "турция" to "TR",
        "kazakhstan" to "KZ", "almaty" to "KZ", "казахстан" to "KZ",
        "estonia" to "EE", "tallinn" to "EE", "эстония" to "EE",
        "latvia" to "LV", "riga" to "LV", "латвия" to "LV",
        "lithuania" to "LT", "vilnius" to "LT", "литва" to "LT",
        "singapore" to "SG", "сингапур" to "SG",
        "japan" to "JP", "tokyo" to "JP", "япония" to "JP",
        "hong kong" to "HK", "гонконг" to "HK",
        "korea" to "KR", "seoul" to "KR", "корея" to "KR",
        "canada" to "CA", "toronto" to "CA", "канада" to "CA",
        "uae" to "AE", "dubai" to "AE", "оаэ" to "AE",
        "israel" to "IL", "израиль" to "IL",
        "norway" to "NO", "oslo" to "NO", "норвегия" to "NO",
        "czech" to "CZ", "prague" to "CZ", "чехия" to "CZ",
        "romania" to "RO", "румыния" to "RO",
        "bulgaria" to "BG", "болгария" to "BG",
        "serbia" to "RS", "сербия" to "RS",
        "moldova" to "MD", "молдова" to "MD",
        "russia" to "RU", "moscow" to "RU", "россия" to "RU",
    )

    private val knownIsoCodes: Set<String> = keywordToIso.values.toSet() + setOf(
        "AU", "BE", "BR", "CY", "DK", "GE", "GR", "HU", "IE", "IN", "IS", "LU", "MX", "PT", "SK", "TH", "TW", "UA", "VN",
    )

    private val isoTokenRegex = Regex("""(?:^|[\s\[\(\-_|:])([A-Z]{2})(?:$|[\s\]\)\-_|:0-9])""")

    fun resolve(name: String): CountryMatch? {
        // 1. Check if name already contains a Unicode Regional Indicator flag (e.g. 🇩🇪)
        extractFlagEmoji(name)?.let { return it }

        // 2. Check country/city keywords (case-insensitive)
        val lower = name.lowercase()
        for ((keyword, iso) in keywordToIso) {
            if (lower.contains(keyword)) {
                return CountryMatch(iso, isoToFlagEmoji(iso))
            }
        }

        // 3. Check standalone 2-letter uppercase ISO tokens like "DE-01", "[NL]", "US | Fast"
        val match = isoTokenRegex.find(name)
        if (match != null) {
            val code = match.groupValues[1]
            if (code in knownIsoCodes) {
                return CountryMatch(code, isoToFlagEmoji(code))
            }
        }

        return null
    }

    fun isoToFlagEmoji(isoCode: String): String {
        val upper = isoCode.uppercase()
        if (upper.length != 2) return "🌐"
        val first = 0x1F1E6 + (upper[0].code - 'A'.code)
        val second = 0x1F1E6 + (upper[1].code - 'A'.code)
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    private fun extractFlagEmoji(text: String): CountryMatch? {
        var i = 0
        while (i < text.length) {
            val cp1 = text.codePointAt(i)
            val len1 = Character.charCount(cp1)
            if (cp1 in 0x1F1E6..0x1F1FF && i + len1 < text.length) {
                val cp2 = text.codePointAt(i + len1)
                if (cp2 in 0x1F1E6..0x1F1FF) {
                    val c1 = ('A'.code + (cp1 - 0x1F1E6)).toChar()
                    val c2 = ('A'.code + (cp2 - 0x1F1E6)).toChar()
                    val iso = "$c1$c2"
                    val flag = String(Character.toChars(cp1)) + String(Character.toChars(cp2))
                    return CountryMatch(iso, flag)
                }
            }
            i += len1
        }
        return null
    }
}
