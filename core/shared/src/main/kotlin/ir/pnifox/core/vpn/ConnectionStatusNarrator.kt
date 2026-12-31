package ir.pnifox.core.vpn

import ir.pnifox.core.model.TunnelState
import kotlin.math.abs

data class FunStatusLine(val en: String, val fa: String)

/**
 * Generates witty, diverse, and genuinely funny Persian & English status lines
 * driven by real core logs and tunnel states so users smile while connecting.
 */
object ConnectionStatusNarrator {

    private val idleLines = listOf(
        FunStatusLine("Fox is napping — tap Power to wake it up 🦊", "روباهه خوابش برده! دکمه رو بزن بیدار شه 🦊"),
        FunStatusLine("Ready to outsmart the firewall! Tap connect ⚡", "آماده دور زدن فیلترینگیم! دکمه رو بزن بریم ⚡"),
        FunStatusLine("Tunnel is resting. Press Power to launch 🚀", "تونل در حالت استراحت — یه کلیک بزن بپریم 🚀"),
        FunStatusLine("No walls can stop this fox. Ready when you are 🐾", "هیچ دیواری جلوی این روباه رو نمی‌گیره! بزن بریم 🐾"),
        FunStatusLine("Standing by with fresh clean IPs 🛰️", "آی‌پی‌های تازه دمِ دستن، فقط اراده کن 🛰️"),
        FunStatusLine("Firewall thinks we're asleep... surprise it! 😈", "فیلترینگ فکر کرده خوابیم... غافلگیرش کن! 😈"),
    )

    private val connectedLines = listOf(
        FunStatusLine("Boom! Connected & flying past the wall 🦊🚀", "بوم! وصل شدیم، فیلترینگ موند تو خماری 🦊🚀"),
        FunStatusLine("Tunnel locked in — enjoy free internet 🌍✨", "تونل قفل شد! اینترنت آزاد نوش جونت 🌍✨"),
        FunStatusLine("We're through! Zero walls, full speed ⚡", "رد شدیم رفت! مسیر بازِ بازه ⚡"),
        FunStatusLine("Fox slipped right past DPI! Connected 🐾", "روباهه از لای DPI سر خورد رد شد! وصلی 🐾"),
        FunStatusLine("Green light! Surf, game & stream freely 🎉", "چراغ سبز شد! با خیال راحت بگرد و حال کن 🎉"),
        FunStatusLine("Firewall? Never heard of it. Connected 😎", "فیلترینگ؟ اصلاً نشنیدم اسمشو! وصلی 😎"),
        FunStatusLine("Mission accomplished — encrypted & zooming 🛡️", "ماموریت با موفقیت انجام شد! رمزنگاری و پرسرعت 🛡️"),
    )

    private val errorLines = listOf(
        FunStatusLine("Oops! The firewall pushed back — try a quick fix below 🛠️", "ای بابا! دیوار این بار مقاومت کرد — راه‌حل زیر رو بزن 🛠️"),
        FunStatusLine("Hit a speed bump! Pick a one-tap recovery below 🦊", "یه دست‌انداز خوردیم! از پیشنهاد فوری پایین سریع ردش کن 🦊"),
        FunStatusLine("That IP played hard to get — let's try another route 🔄", "این آی‌پی ناز کرد و جواب نداد! بیا مسیر دیگه بریم 🔄"),
        FunStatusLine("Connection tripped over ISP throttling ⚠️", "اتصال سکندری خورد به محدودیت اپراتور ⚠️"),
        FunStatusLine("No luck on this route — tap a quick fix below 👇", "از این مسیر نشد، ولی کلی راه دیگه داریم! پایین رو ببین 👇"),
    )

    private val scanningLines = listOf(
        FunStatusLine("Sniffing out the fastest clean edge IP... 🦊🔍", "روباهه داره دنبال تمیزترین آی‌پی بو می‌کشه... 🦊🔍"),
        FunStatusLine("Hunting ninja clean edge IPs... 🥷", "در حال شکار آی‌پی‌های نینجا و بی‌سروصدا... 🥷"),
        FunStatusLine("Testing secret tunnels past the wall... 🕳️", "داریم سوراخ‌سمبه‌های فیلترینگ رو چک می‌کنیم... 🕳️"),
        FunStatusLine("Sorting the speed demons from the turtles... 🐢⚡", "داریم آی‌پی‌های موشکی رو از لاک‌پشت‌ها جدا می‌کنیم... 🐢⚡"),
        FunStatusLine("Radar locked — scanning clean edges... 📡", "رادار قفل شد — اسکن آی‌پی‌های تمیز... 📡"),
    )

    private val handshakeLines = listOf(
        FunStatusLine("Whispering encrypted sweet nothings to the server... 🔐", "داریم رمزنگاری‌شده با سرور درگوشی حرف می‌زنیم... 🔐"),
        FunStatusLine("Knocking politely on port 443... 🚪", "تق‌تق! داریم مؤدبانه درِ پورت ۴۴۳ رو می‌زنیم... 🚪"),
        FunStatusLine("Putting on our TLS invisibility cloak... 🧥", "شنل نامرئی TLS رو پوشیدیم، داریم رد می‌شیم... 🧥"),
        FunStatusLine("Shaking hands with the edge server... 🤝", "در حال دست دادن رسمی با سرور لبه... 🤝"),
        FunStatusLine("Bending packets around DPI... 🌀", "داریم پکت‌ها رو از کنار DPI پیچ می‌دیم... 🌀"),
    )

    private val psiphonLines = listOf(
        FunStatusLine("Waking up Psiphon layer for anti-sanction exit... 🛡️", "داریم لایه سایفون رو بیدار می‌کنیم تحریم‌ها بپرن... 🛡️"),
        FunStatusLine("Negotiating encrypted Psiphon tunnel... ⚡", "در حال برقراری تونل رمزنگاری‌شده سایفون... ⚡"),
        FunStatusLine("Psiphon is picking the cleanest foreign exit... 🌍", "سایفون داره بهترین خروجی خارجی رو سوا می‌کنه... 🌍"),
        FunStatusLine("Almost there — Psiphon is warming up its engines 🔥", "یه کم دیگه مونده — موتور سایفون گرم شد 🔥"),
    )

    private val akamaiLines = listOf(
        FunStatusLine("Sneaking through Akamai/CDN fronting... 🌐🕵️", "در حال عبور مخفیانه از لبه Akamai/CDN... 🌐🕵️"),
        FunStatusLine("Testing clean CDN fronting routes... 🚀", "در حال تست مسیرهای CDN Fronting... 🚀"),
        FunStatusLine("Disguising traffic as normal CDN requests... 🎭", "ترافیک رو شبیه درخواست عادی CDN گریم کردیم... 🎭"),
    )

    private val torLines = listOf(
        FunStatusLine("Peeling Tor onion layers... 🧅", "داریم لایه‌های پیاز شبکه تور رو رد می‌کنیم... 🧅"),
        FunStatusLine("Building 3-hop Tor circuit inside WARP... 🧅🔐", "ساخت مدار ۳ لایه تور داخل تونل WARP... 🧅🔐"),
    )

    private fun pick(list: List<FunStatusLine>, seed: Long): FunStatusLine {
        val idx = abs(seed % list.size.toLong()).toInt()
        return list[idx]
    }

    fun headlineForState(
        state: TunnelState,
        isFa: Boolean,
        latestLogLine: String = "",
        rotationSeed: Long = System.currentTimeMillis() / 4500L,
    ): String {
        if (state is TunnelState.Connecting && latestLogLine.isNotBlank()) {
            fromLogLine(latestLogLine)?.let { return if (isFa) it.fa else it.en }
        }
        val line = when (state) {
            is TunnelState.Disconnected -> pick(idleLines, rotationSeed)
            is TunnelState.Connected -> pick(connectedLines, rotationSeed)
            is TunnelState.Error -> pick(errorLines, rotationSeed)
            is TunnelState.Connecting -> {
                val lower = state.stageLabelEn.lowercase()
                when {
                    lower.contains("akamai cdn") || lower.contains("akamai / psiphon") || lower.contains("cdn fronting") -> pick(akamaiLines, rotationSeed)
                    lower.contains("psiphon") -> pick(psiphonLines, rotationSeed)
                    Regex("\\btor\\b").containsMatchIn(lower) || lower.contains("onion") -> pick(torLines, rotationSeed)
                    lower.contains("scan") -> pick(scanningLines, rotationSeed)
                    else -> pick(handshakeLines, rotationSeed)
                }
            }
        }
        return if (isFa) line.fa else line.en
    }

    fun fromLogLine(rawLine: String): FunStatusLine? {
        val line = rawLine.lowercase()
        if (line.contains("launching:") || line.contains("aether::sysprofile")) return null
        val seed = System.nanoTime() / 1_000_000L
        return when {
            line.contains("registering") || line.contains("no warp identity") ->
                FunStatusLine("Minting fresh WARP identity keys... 🔑", "داریم کلید هویت تازه WARP می‌سازیم... 🔑")
            line.contains("scanning") || line.contains("probing") || line.contains("evaluating") ->
                pick(scanningLines, seed)
            line.contains("selected masque") || line.contains("best gateway") || line.contains("selected endpoint") ->
                FunStatusLine("Jackpot! Found a clean fast IP — locking in 🎯", "ایول! یه آی‌پی تمیز و موشکی پیدا شد — قفلش کردیم 🎯")
            line.contains("no tunnel underneath") || line.contains("psiphon shape: cdn") || line.contains("fronted-meek") ->
                pick(akamaiLines, seed)
            line.contains("starting psiphon") || line.contains("dialing psiphon") || line.contains("psiphon can leave") ->
                pick(psiphonLines, seed)
            line.contains("psiphon through the tunnel exit") ->
                FunStatusLine("Psiphon exit locked! Almost ready... 🌍✨", "آی‌پی خروجی سایفون قفل شد! یه لحظه دیگه وصلی... 🌍✨")
            line.contains("masque exit:") ->
                FunStatusLine("MASQUE tunnel is live! Verifying exit... ⚡", "تونل MASQUE برقرار شد! در حال تایید خروجی... ⚡")
            line.contains("aether::tor") || line.contains("bootstrapped ") || line.contains("tor is ready") || line.contains("starting tor") || line.contains("tor circuit") ->
                pick(torLines, seed)
            line.contains("tunnel startup timed out") || line.contains("validation timed out") ->
                FunStatusLine("That IP ghosted us — hunting a fresher one! 👻🔍", "این آی‌پی جواب نداد و پیچوند — داریم یکی تازه پیدا می‌کنیم! 👻🔍")
            line.contains("trydatastoreopendb") ->
                FunStatusLine("Unjamming Psiphon cache — give me 2 seconds 🔧", "کش سایفون گیر کرده بود، الان بازش می‌کنیم 🔧")
            line.contains("socks5 server listening") || line.contains("psiphon is ready") ->
                FunStatusLine("Engines green! Opening tunnel... 🦊🚀", "همه موتورها سبز شدن! تونل باز شد... 🦊🚀")
            else -> null
        }
    }
}
