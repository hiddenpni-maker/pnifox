package ir.pnifox.core.model

enum class LogLevel { INFO, WARN, ERROR }

data class LogEntry(
    val timestamp: String,
    val tag: String,
    val level: LogLevel,
    val message: String,
)

enum class ParsedRuleKind {
    IP_OR_CIDR,
    DOMAIN_SUFFIX,
    DOMAIN_EXACT,
    DOMAIN_KEYWORD,
    DOMAIN_REGEX,
}

data class ParsedRuleEntry(
    val kind: ParsedRuleKind,
    val value: String,
    val rawToken: String,
)

/**
 * Shared curated rulesets & custom rule token parser for Xray, Sing-box, and AETHER routing engines.
 */
object PnifoxRulesetsCatalog {

    val privateCidrs: List<String> = listOf(
        "10.0.0.0/8",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "127.0.0.0/8",
        "169.254.0.0/16",
        "100.64.0.0/10",
    )

    val iranPopularNonIrDomains: List<String> = listOf(
        // E-commerce & Marketplace
        "digikala.com",
        "digikalajet.com",
        "digistyle.com",
        "digipay.com",
        "basalam.com",
        "torob.com",
        "sheypoor.com",
        "okala.com",
        "technolife.com",
        "banimode.com",
        "khanoumi.com",
        "modiseh.com",
        "meghdadit.com",
        "lioncomputer.com",
        "mobit.com",
        "kalatik.com",
        // Ride-hailing, Food, Travel & Services
        "snapp.cab",
        "snapp.market",
        "snapp.site",
        "snappbox.com",
        "snappexpress.com",
        "tapsi.cab",
        "mrbilit.com",
        "jabama.com",
        "otaghak.com",
        "jajiga.com",
        "shab.com",
        "achareh.co",
        "hamrah-mechanic.com",
        "khodro45.com",
        "azki.com",
        "bimebazar.com",
        "bimito.com",
        "paziresh24.com",
        "doctoreto.com",
        // Video, Streaming, Books & Entertainment
        "aparat.com",
        "filimo.com",
        "telewebion.com",
        "tamasha.com",
        "taaghche.com",
        "fidibo.com",
        "castbox.fm",
        // Messengers & Social
        "eitaa.com",
        "bale.ai",
        "rubika.com",
        "igap.net",
        "gap.im",
        "virasty.com",
        "ninisite.com",
        "blogfa.com",
        "mihanblog.com",
        // Banking, Payment & Fintech
        "blubank.com",
        "shaparak.com",
        "sb24.com",
        "bankmellat.com",
        "mellatbank.com",
        "bankpasargad.com",
        "samanbank.com",
        "zarinpal.com",
        "ramzinex.com",
        "tgju.org",
        "bonbast.com",
        // News, Sports & Tech
        "varzesh3.com",
        "tarafdari.com",
        "digiato.com",
        "zoomit.com",
        "vigiato.net",
        "shahrekhabar.com",
        "mehrnews.com",
        "tasnimnews.com",
        "donya-e-eqtesad.com",
        "eghtesadnews.com",
        "irantalent.com",
        "karlancer.com",
        // Downloads, Android Stores & Dev/Edu
        "downloadha.com",
        "yasdl.com",
        "sarzamindownload.com",
        "p30world.com",
        "farsroid.com",
        "virgool.io",
        "quera.org",
        "faradars.org",
        "maktabkhooneh.org",
        // Cloud, Hosting & Maps
        "arvancloud.com",
        "parspack.com",
        "iranhost.com",
        "iranserver.com",
        "hostiran.net",
        "neshan.org",
    )

    val adBlockDomains: List<String> = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "app-measurement.com",
        "google-analytics.com",
        "analytics.google.com",
        "yektanet.com",
        "adivery.com",
        "tapsell.ir",
        "applovin.com",
        "applvn.com",
        "unityads.unity3d.com",
        "vungle.com",
        "ironsrc.com",
        "is.com",
        "adjust.com",
        "appsflyer.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "pubmatic.com",
        "adnxs.com",
        "rubiconproject.com",
        "moatads.com",
        "adsrvr.org",
        "bidswitch.net",
        "scorecardresearch.com",
    )

    val adBlockKeywords: List<String> = listOf(
        "doubleclick",
        "googlesyndication",
        "googleadservices",
        "adservice",
    )

    private val httpSchemeRegex = Regex("^(?i)https?://")

    fun parseCustomRules(rawMultiline: String): List<ParsedRuleEntry> {
        if (rawMultiline.isBlank()) return emptyList()
        return rawMultiline
            .lineSequence()
            .flatMap { rawLine ->
                val cleanLine = rawLine.substringBefore('#').trim()
                if (cleanLine.isBlank()) {
                    emptySequence()
                } else if (cleanLine.startsWith("regexp:", ignoreCase = true)) {
                    // Preserve commas inside regex quantifiers like {2,5}
                    sequenceOf(cleanLine)
                } else {
                    cleanLine.split(',').asSequence().map { it.trim() }.filter { it.isNotBlank() }
                }
            }
            .mapNotNull(::classifyRuleToken)
            .distinctBy { it.rawToken }
            .toList()
    }

    private fun sanitizeHostToken(raw: String): String {
        var v = raw.trim()
            .replaceFirst(httpSchemeRegex, "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        // Strip :port from hostnames/IPv4 (and bracketed IPv6)
        if (v.startsWith("[")) {
            val end = v.indexOf(']')
            if (end > 1) v = v.substring(1, end)
        } else if (v.count { it == ':' } == 1) {
            v = v.substringBefore(':')
        }
        return v.removePrefix("*.").removePrefix(".").trimEnd('.').lowercase()
    }

    private fun classifyRuleToken(token: String): ParsedRuleEntry? {
        val trimmed = token.trim()
        if (trimmed.isBlank()) return null

        return when {
            trimmed.startsWith("full:", ignoreCase = true) -> {
                val v = sanitizeHostToken(trimmed.substringAfter(':'))
                if (v.isBlank() || v.any { it.isWhitespace() }) null
                else ParsedRuleEntry(ParsedRuleKind.DOMAIN_EXACT, v, "full:$v")
            }
            trimmed.startsWith("keyword:", ignoreCase = true) -> {
                val v = trimmed.substringAfter(':').trim().lowercase()
                if (v.isBlank() || v.any { it.isWhitespace() }) null
                else ParsedRuleEntry(ParsedRuleKind.DOMAIN_KEYWORD, v, "keyword:$v")
            }
            trimmed.startsWith("regexp:", ignoreCase = true) -> {
                val v = trimmed.substringAfter(':').trim()
                if (v.isBlank() || runCatching { Regex(v) }.isFailure) null
                else ParsedRuleEntry(ParsedRuleKind.DOMAIN_REGEX, v, "regexp:$v")
            }
            trimmed.startsWith("domain:", ignoreCase = true) -> {
                val v = sanitizeHostToken(trimmed.substringAfter(':'))
                if (v.isBlank() || v.any { it.isWhitespace() }) null
                else ParsedRuleEntry(ParsedRuleKind.DOMAIN_SUFFIX, v, v)
            }
            else -> {
                val noScheme = trimmed
                    .replaceFirst(httpSchemeRegex, "")
                    .substringBefore('?')
                    .substringBefore('#')
                    .trim()
                // Preserve CIDR slash if it is an IP/CIDR; strip bracketed IPv6 :port cleanly
                val ipCandidate = when {
                    noScheme.startsWith("[") -> {
                        val end = noScheme.indexOf(']')
                        if (end > 1) noScheme.substring(1, end) else noScheme.removePrefix("[").removeSuffix("]")
                    }
                    noScheme.count { it == ':' } == 1 -> noScheme.substringBefore(':')
                    else -> noScheme
                }
                if (isIpOrCidr(ipCandidate)) {
                    ParsedRuleEntry(ParsedRuleKind.IP_OR_CIDR, ipCandidate, ipCandidate)
                } else {
                    val v = sanitizeHostToken(trimmed)
                    if (v.isBlank() || v.any { it.isWhitespace() } || !validDomainRegex.matches(v)) null
                    else ParsedRuleEntry(ParsedRuleKind.DOMAIN_SUFFIX, v, v)
                }
            }
        }
    }

    private val ipv4OrCidrRegex = Regex("""^\d{1,3}(?:\.\d{1,3}){3}(?:/\d{1,2})?$""")
    private val ipv6OrCidrRegex = Regex("""^[0-9a-fA-F:]+(?:/\d{1,3})?$""")
    private val validDomainRegex = Regex("""^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$""")

    private fun isIpOrCidr(token: String): Boolean {
        if (ipv4OrCidrRegex.matches(token)) {
            val parts = token.substringBefore('/').split('.')
            if (parts.any { (it.toIntOrNull() ?: 999) > 255 }) return false
            val prefix = token.substringAfter('/', "").toIntOrNull()
            return prefix == null || prefix in 0..32
        }
        if (token.count { it == ':' } >= 2 && ipv6OrCidrRegex.matches(token)) {
            val prefix = token.substringAfter('/', "").toIntOrNull()
            return prefix == null || prefix in 0..128
        }
        return false
    }
}
