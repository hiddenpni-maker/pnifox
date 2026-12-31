package ir.pnifox.core.model

data class CryptoDonationOption(
    val id: String,
    val coinSymbol: String,
    val titleEn: String,
    val titleFa: String,
    val networkBadge: String,
    val networkNoteEn: String,
    val networkNoteFa: String,
    val address: String,
)

/**
 * Verified self-custody cryptocurrency addresses for supporting open-source pnifox development
 * and server/mirror infrastructure.
 */
object PnifoxDonationCatalog {

    val options: List<CryptoDonationOption> = listOf(
        CryptoDonationOption(
            id = "usdt_bep20",
            coinSymbol = "USDT",
            titleEn = "Tether (USDT) — BNB Smart Chain",
            titleFa = "تتر (USDT) — شبکه کم‌کارمزد BEP-20",
            networkBadge = "BEP-20 (BSC)",
            networkNoteEn = "Lowest fee (~$0.05). Send on BNB Smart Chain (BEP-20) only.",
            networkNoteFa = "کمترین کارمزد انتقال (~۵ سنت). حتماً شبکه BEP-20 را انتخاب کنید.",
            address = "0x7e694537a9C4dD8BBC96595b565d01F0bB09dCc5",
        ),
        CryptoDonationOption(
            id = "usdt_trc20",
            coinSymbol = "USDT / TRX",
            titleEn = "Tether (USDT) / TRON (TRX)",
            titleFa = "تتر (USDT) یا ترون (TRX) — شبکه TRC-20",
            networkBadge = "TRON (TRC-20)",
            networkNoteEn = "Supported by all Iranian & global exchanges on TRON TRC-20.",
            networkNoteFa = "سازگار با تمام صرافی‌های ایرانی و جهانی (حتماً شبکه TRC-20).",
            address = "TCuD7E935AWL88gT1yq2J4mYWZF68B4dBr",
        ),
        CryptoDonationOption(
            id = "monero_xmr",
            coinSymbol = "XMR",
            titleEn = "Monero (XMR) — Privacy Subaddress",
            titleFa = "مونرو (XMR) — ناشناس و ضدردیابی",
            networkBadge = "Monero Mainnet",
            networkNoteEn = "Private by default, zero public chain trace, minimal fee.",
            networkNoteFa = "کاملاً مخفی روی بلاکچین و بدون نیاز به کوین کارمزد جدا.",
            address = "86zNpdtxmsRDooZYp9DzANWUuQp3bYwY333fCVn5WXqMRH9xxCD7pfUaWsd9DBfu7uLLSn85RBZu6d8uGE3Fo6tEHcMXYUK",
        ),
    )
}
