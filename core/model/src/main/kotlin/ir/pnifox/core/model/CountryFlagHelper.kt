package ir.pnifox.core.model

object CountryFlagHelper {

    private val isoCodeRegex = Regex("""\b([A-Za-z]{2})\b""")
    private val ambiguousEnglishIsoCodes = setOf("IN", "NO", "AT", "IT", "ID", "US", "BE", "IS", "OR", "TO", "DO", "ME", "BY", "AM", "AS", "GO", "SO")
    private val persianCzechRegex = Regex("(?<![\\u0600-\\u06FF])چک(?![\\u0600-\\u06FF])")

    private val keywordToIso = listOf(
        "GERMANY" to "DE", "FRANKFURT" to "DE", "BERLIN" to "DE", "MUNICH" to "DE", "آلمان" to "DE",
        "NETHERLANDS" to "NL", "HOLLAND" to "NL", "AMSTERDAM" to "NL", "هلند" to "NL",
        "UNITED STATES" to "US", "USA" to "US", "NEW YORK" to "US", "DALLAS" to "US", "CHICAGO" to "US", "MIAMI" to "US", "LOS ANGELES" to "US", "SEATTLE" to "US", "آمریکا" to "US",
        "UNITED KINGDOM" to "GB", "ENGLAND" to "GB", "LONDON" to "GB", "BRITAIN" to "GB", "انگلستان" to "GB", "انگلیس" to "GB", "لندن" to "GB",
        "FRANCE" to "FR", "PARIS" to "FR", "فرانسه" to "FR",
        "FINLAND" to "FI", "HELSINKI" to "FI", "فنلاند" to "FI",
        "SWEDEN" to "SE", "STOCKHOLM" to "SE", "سوئد" to "SE",
        "SWITZERLAND" to "CH", "ZURICH" to "CH", "سوئیس" to "CH",
        "AUSTRIA" to "AT", "VIENNA" to "AT", "اتریش" to "AT",
        "CANADA" to "CA", "TORONTO" to "CA", "MONTREAL" to "CA", "کانادا" to "CA",
        "TURKEY" to "TR", "ISTANBUL" to "TR", "ترکیه" to "TR",
        "EMIRATES" to "AE", "DUBAI" to "AE", "UAE" to "AE", "امارات" to "AE", "دبی" to "AE",
        "SINGAPORE" to "SG", "سنگاپور" to "SG",
        "JAPAN" to "JP", "TOKYO" to "JP", "ژاپن" to "JP",
        "NORWAY" to "NO", "OSLO" to "NO", "نروژ" to "NO",
        "DENMARK" to "DK", "دانمارک" to "DK",
        "BELGIUM" to "BE", "بلژیک" to "BE",
        "POLAND" to "PL", "WARSAW" to "PL", "لهستان" to "PL",
        "ITALY" to "IT", "MILAN" to "IT", "ایتالیا" to "IT",
        "SPAIN" to "ES", "MADRID" to "ES", "اسپانیا" to "ES",
        "CZECH" to "CZ", "PRAGUE" to "CZ",
        "ROMANIA" to "RO", "رومانی" to "RO",
        "BULGARIA" to "BG", "بلغارستان" to "BG",
        "ESTONIA" to "EE", "استونی" to "EE",
        "LITHUANIA" to "LT", "لیتوانی" to "LT",
        "IRELAND" to "IE", "DUBLIN" to "IE", "ایرلند" to "IE",
        "AUSTRALIA" to "AU", "SYDNEY" to "AU", "استرالیا" to "AU",
        "BRAZIL" to "BR", "برزیل" to "BR",
        "INDIA" to "IN", "MUMBAI" to "IN", "هند" to "IN",
        "INDONESIA" to "ID", "اندونزی" to "ID",
        "SERBIA" to "RS", "صربستان" to "RS",
        "UKRAINE" to "UA", "اوکراین" to "UA",
        "RUSSIA" to "RU", "MOSCOW" to "RU", "روسیه" to "RU",
        "KOREA" to "KR", "SEOUL" to "KR", "کره" to "KR",
        "HONG KONG" to "HK", "هنگ کنگ" to "HK",
        "HUNGARY" to "HU", "BUDAPEST" to "HU", "مجارستان" to "HU",
        "SLOVAKIA" to "SK", "BRATISLAVA" to "SK", "اسلواکی" to "SK",
        "LATVIA" to "LV", "RIGA" to "LV", "لتونی" to "LV",
        "CROATIA" to "HR", "ZAGREB" to "HR", "کرواسی" to "HR",
        "PORTUGAL" to "PT", "LISBON" to "PT", "پرتغال" to "PT",
        "MEXICO" to "MX", "مکزیک" to "MX",
        "NEW ZEALAND" to "NZ", "AUCKLAND" to "NZ", "نیوزیلند" to "NZ",
        "IRAN" to "IR", "TEHRAN" to "IR", "ایران" to "IR",
        "AUTO" to "AUTO", "FASTEST" to "AUTO",
    )

    private val commonFlagCodes = setOf(
        "AUTO", "DE", "NL", "GB", "UK", "US", "FR", "AT", "CH", "FI", "SE", "NO", "DK", "BE",
        "CA", "AU", "JP", "SG", "IT", "ES", "PL", "CZ", "RO", "BG", "EE", "LT", "IE", "BR",
        "IN", "ID", "RS", "TR", "IR", "AE", "UA", "RU", "KR", "HK", "HU", "SK", "LV", "HR", "PT", "MX", "NZ",
    )

    fun extractCountryCode(location: String): String? {
        val raw = location.trim()
        if (raw.isBlank()) return null

        // 1. Regional Indicator Unicode Emoji pair (e.g. 🇩🇪 -> DE)
        val flagEmojiIso = decodeRegionalEmojiToIso(raw)
        if (flagEmojiIso != null) return flagEmojiIso

        val upper = raw.uppercase()
        if (upper == "AUTO") return "AUTO"
        if (upper.length == 2 && upper in commonFlagCodes) {
            return if (upper == "UK") "GB" else upper
        }

        // 2. Country/city keyword match in English or Persian (prioritized before 2-letter tokens
        //    so phrases like "Server in Germany" match DE rather than IN)
        for ((needle, iso) in keywordToIso) {
            if (upper.contains(needle) || raw.contains(needle)) {
                return iso
            }
        }
        if (persianCzechRegex.containsMatchIn(raw)) {
            return "CZ"
        }

        // 3. Two-letter ISO token match (e.g. "DE - Frankfurt", "Frankfurt (DE)").
        //    For ambiguous English words (in/no/at/it/id/us), require explicit UPPERCASE in raw input.
        isoCodeRegex.findAll(raw).forEach { m ->
            val rawToken = m.groupValues[1]
            val candidate = rawToken.uppercase()
            if (candidate in commonFlagCodes) {
                if (candidate in ambiguousEnglishIsoCodes && rawToken != candidate) {
                    return@forEach
                }
                return if (candidate == "UK") "GB" else candidate
            }
        }
        return null
    }

    private fun decodeRegionalEmojiToIso(text: String): String? {
        var i = 0
        while (i < text.length) {
            val cp1 = text.codePointAt(i)
            val charCount1 = Character.charCount(cp1)
            if (cp1 in 0x1F1E6..0x1F1FF && i + charCount1 < text.length) {
                val cp2 = text.codePointAt(i + charCount1)
                if (cp2 in 0x1F1E6..0x1F1FF) {
                    val c1 = ('A'.code + (cp1 - 0x1F1E6)).toChar()
                    val c2 = ('A'.code + (cp2 - 0x1F1E6)).toChar()
                    return "$c1$c2"
                }
            }
            i += charCount1
        }
        return null
    }

    fun flagForLocation(location: String): String {
        val code = extractCountryCode(location) ?: return "🌐"
        if (code == "AUTO") return "⚡"
        return isoToFlagEmoji(code)
    }

    fun formatExitIpPlain(exitIp: String, exitLocation: String): String {
        if (exitIp.isBlank()) return ""
        return if (exitLocation.isNotBlank()) "$exitIp ($exitLocation)" else exitIp
    }

    fun isoToFlagEmoji(iso2: String): String {
        val clean = iso2.trim().uppercase()
        if (clean.length != 2 || !clean.all { it in 'A'..'Z' }) return "🌐"
        val first = 0x1F1E6 + (clean[0].code - 'A'.code)
        val second = 0x1F1E6 + (clean[1].code - 'A'.code)
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    fun formatExitIpWithFlag(exitIp: String, exitLocation: String): String {
        if (exitIp.isBlank()) return ""
        val flag = flagForLocation(exitLocation)
        return if (exitLocation.isNotBlank()) {
            "$flag $exitIp ($exitLocation)"
        } else {
            "$flag $exitIp"
        }
    }
}
