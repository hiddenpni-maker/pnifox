package router

import (
	"net"
	"strings"
)

// Lane represents the routing decision made by the PNIFOX Smart 3-Lane Router.
type Lane string

const (
	// LaneDirectIR bypasses Iran & private LAN traffic directly at full line speed (1ms).
	LaneDirectIR Lane = "DIRECT_IR"
	// LaneCleanExit routes IP-sensitive & geo-sanctioned domains (AI, gaming, finance, dev)
	// through the clean foreign-IP exit upstream (e.g., Psiphon / non-sanctioned exit).
	LaneCleanExit Lane = "CLEAN_EXIT"
	// LaneFastTunnel routes high-bandwidth streaming, social, downloads & general web
	// through the max-speed WARP/MASQUE tunnel (or direct anti-DPI split if standalone).
	LaneFastTunnel Lane = "FAST_TUNNEL"
)

// SmartRouter classifies target addresses into Direct-IR, Clean-Exit, or Fast-Tunnel lanes.
type SmartRouter struct {
	BypassIran            bool
	HasCleanExit          bool
	GlobalCleanExit       bool
	ExtraCleanHosts       []string
	ExtraStrictCleanHosts []string
}

var irDirectSuffixes = []string{
	".ir",
	// E-commerce, classifieds & rideshare
	"digikala.com",
	"digistyle.com",
	"digikala-static.com",
	"dkstatics-public.com",
	"snapp.ir",
	"snapp.cab",
	"snapp.market",
	"snapp.express",
	"snappfood.ir",
	"snappbox.com",
	"snapppay.ir",
	"divar.ir",
	"divarcdn.com",
	"sheypoor.com",
	"torob.com",
	"emalls.ir",
	"basalam.com",
	"technolife.ir",
	"tapsi.ir",
	"tapsi.cab",
	"alibaba.ir",
	"flightio.com",
	"mrbilit.com",
	"jabama.com",
	"jajiga.com",
	"fidibo.com",
	"taaghche.com",
	// Video, streaming & media
	"aparat.com",
	"aparatsport.com",
	"filimo.com",
	"filimo.school",
	"namava.ir",
	"filmnet.ir",
	"telewebion.com",
	"tamasha.com",
	"varzesh3.com",
	"anten.ir",
	"football360.ir",
	// Messengers & app stores
	"bale.ai",
	"eitaa.com",
	"eitaayar.ir",
	"rubika.ir",
	"igap.net",
	"splus.ir",
	"cafebazaar.ir",
	"myket.ir",
	"sibapp.com",
	"sibche.com",
	// Banking, fintech & exchanges
	"shaparak.ir",
	"sep.ir",
	"behpardakht.com",
	"bpmellat.ir",
	"sadadpsp.ir",
	"pec.ir",
	"zarinpal.com",
	"zibal.ir",
	"idpay.ir",
	"blubank.com",
	"blubank.sb24.ir",
	"wepod.ir",
	"nobitex.ir",
	"wallex.ir",
	"ramzinex.com",
	"bitpin.ir",
	"tabdeal.org",
	// Telecom, cloud & tech
	"mci.ir",
	"irancell.ir",
	"rightel.ir",
	"shatel.ir",
	"asiatech.ir",
	"tci.ir",
	"arvancloud.ir",
	"arvancloud.com",
	"arvangp.com",
	"sotoon.ir",
	"abrarvan.com",
	"iranhost.com",
	"parspack.com",
	"mihanwebhost.com",
	"soft98.ir",
	"downloadha.com",
	"yasdl.com",
	"p30download.ir",
	"zoomit.ir",
	"digiato.com",
	"irna.ir",
	"isna.ir",
	"tasnimnews.com",
	"farsnews.ir",
	"khabaronline.ir",
	"asriran.com",
	"tabnak.ir",
	"digikalajet.com",
	"neshan.org",
	"balad.ir",
	"farsroid.com",
	"virgool.io",
	"zoomg.ir",
	"yjc.ir",
	"iribnews.ir",
	"varzesh3.ir",
	"melligold.com",
	"faradars.org",
	"maktabkhooneh.org",
	"quera.org",
	"snapp.doctor",
	"doctoreto.com",
	"paziresh24.com",
	"delino.com",
	"okala.com",
	"takhfifan.com",
	"iranserver.com",
}

// Curated IP-sensitive & geo-sanctioned domains that require a clean non-Iran/non-blocked IP.
var cleanExitSuffixes = []string{
	// AI & LLM Platforms
	"openai.com",
	"chatgpt.com",
	"oaistatic.com",
	"oaiusercontent.com",
	"sora.com",
	"challenges.cloudflare.com",
	"anthropic.com",
	"claude.ai",
	"gemini.google.com",
	"geminiweb-pa.clients6.google.com",
	"robinfrontend-pa.googleapis.com",
	"signaler-pa.googleapis.com",
	"bard.google.com",
	"aistudio.google.com",
	"ai.google.dev",
	"deepmind.google",
	"generativelanguage.googleapis.com",
	"alkalimakersuite-pa.clients6.google.com",
	"proactivebackend-pa.googleapis.com",
	"notebooklm.google.com",
	"labs.google",
	"copilot.microsoft.com",
	"bing.com",
	"perplexity.ai",
	"grok.com",
	"x.ai",
	"midjourney.com",
	"elevenlabs.io",
	"cursor.sh",
	"cursor.com",
	"windsurf.ai",
	"codeium.com",
	"huggingface.co",
	// Developer, Cloud & Sanctions-Sensitive Infra
	"developer.android.com",
	"dl.google.com",
	"firebase.google.com",
	"firebaseio.com",
	"cloud.google.com",
	"console.cloud.google.com",
	"npmjs.org",
	"npmjs.com",
	"docker.io",
	"docker.com",
	"aws.amazon.com",
	"oracle.com",
	"nvidia.com",
	"amd.com",
	"gitlab.com",
	"atlassian.com",
	"jira.com",
	"trello.com",
	"notion.so",
	"figma.com",
	"adobe.com",
	"canva.com",
	"jetbrains.com",
	"vercel.com",
	"netlify.com",
	"supabase.com",
	"stripe.com",
	// Music, Streaming & Gaming Platforms
	"spotify.com",
	"scdn.co",
	"spotifycdn.com",
	"netflix.com",
	"nflxvideo.net",
	"disneyplus.com",
	"hulu.com",
	"hbomax.com",
	"max.com",
	"twitch.tv",
	"soundcloud.com",
	"steampowered.com",
	"steamcommunity.com",
	"steamstatic.com",
	"epicgames.com",
	"unrealengine.com",
	"riotgames.com",
	"leagueoflegends.com",
	"valorant.com",
	"ea.com",
	"origin.com",
	"battle.net",
	"blizzard.com",
	"ubisoft.com",
	"rockstargames.com",
	"playstation.com",
	"playstation.net",
	"xbox.com",
	"xboxlive.com",
	"supercell.com",
	"discord.com",
	"discordapp.com",
	// Finance & Exchanges
	"binance.com",
	"bnbstatic.com",
	"coinbase.com",
	"kraken.com",
	"okx.com",
	"bybit.com",
	"kucoin.com",
	"paypal.com",
	"wise.com",
	"payoneer.com",
	"upwork.com",
	"fiverr.com",
	"freelancer.com",
	"linkedin.com",
	// IP & Leak Checkers
	"browserleaks.com",
	"ipleak.net",
	"ipinfo.io",
	"ipwho.is",
	"ipify.org",
	"ifconfig.me",
	"icanhazip.com",
	"whoer.net",
	"ip-api.com",
	"whatismyipaddress.com",
}

// Classify returns the optimal lane for a `host:port` or bare host target.
func (r *SmartRouter) Classify(addr string) Lane {
	host := extractHost(addr)
	if host == "" {
		return LaneFastTunnel
	}

	_, port, _ := net.SplitHostPort(addr)
	if ip := net.ParseIP(host); ip != nil {
		if ip.IsLoopback() || (r.BypassIran && isPrivateOrLocalIP(ip)) {
			return LaneDirectIR
		}
		// Never trap raw-IP DNS (:53) behind fail-closed GlobalCleanExit warmup.
		if port == "53" {
			return LaneFastTunnel
		}
		if r.HasCleanExit && r.GlobalCleanExit {
			return LaneCleanExit
		}
		return LaneFastTunnel
	}

	lower := strings.ToLower(strings.TrimSuffix(host, "."))

	if r.BypassIran {
		for _, s := range irDirectSuffixes {
			if matchDomain(lower, s) {
				return LaneDirectIR
			}
		}
	}

	if r.HasCleanExit {
		if r.GlobalCleanExit || r.IsStrictCleanExit(addr) {
			return LaneCleanExit
		}
		for _, s := range r.ExtraCleanHosts {
			s = strings.ToLower(strings.TrimSpace(s))
			if s != "" && matchDomain(lower, s) {
				return LaneCleanExit
			}
		}
		for _, s := range cleanExitSuffixes {
			if matchDomain(lower, s) {
				return LaneCleanExit
			}
		}
	}

	return LaneFastTunnel
}

// IsExplicitCleanExit returns true ONLY when the target explicitly matches a
// geo-sanctioned / IP-sensitive domain (AI, banking, leak checkers, or user-configured
// ExtraCleanHosts / strict-clean hosts) — NOT general web traffic routed to CleanExit
// solely because GlobalCleanExit is enabled. Used so regular browsing falls back to
// Native MASQUE Fast Lane while CleanExit is warming up or stalled, without ever
// leaking WARP IR IPs to sanctioned services.
func (r *SmartRouter) IsExplicitCleanExit(addr string) bool {
	host := extractHost(addr)
	if host == "" {
		return false
	}
	if net.ParseIP(host) != nil {
		return false
	}
	lower := strings.ToLower(strings.TrimSuffix(host, "."))
	if r.IsStrictCleanExit(addr) {
		return true
	}
	for _, s := range r.ExtraCleanHosts {
		s = strings.ToLower(strings.TrimSpace(s))
		if s != "" && matchDomain(lower, s) {
			return true
		}
	}
	for _, s := range cleanExitSuffixes {
		if matchDomain(lower, s) {
			return true
		}
	}
	return false
}

func extractHost(addr string) string {
	host, _, err := net.SplitHostPort(addr)
	if err == nil {
		return host
	}
	return strings.Trim(addr, "[]")
}

func matchDomain(host, suffix string) bool {
	if strings.HasPrefix(suffix, ".") {
		return strings.HasSuffix(host, suffix)
	}
	return host == suffix || strings.HasSuffix(host, "."+suffix)
}

func isPrivateOrLocalIP(ip net.IP) bool {
	return ip.IsLoopback() || ip.IsPrivate() || ip.IsLinkLocalUnicast() || ip.IsLinkLocalMulticast()
}

// strictCleanExitSuffixes lists geo-strict AI/Gemini service domains that Google rejects
// on shared free Opera VPN IP ranges and must always route through a non-Opera clean exit (Psiphon),
// without affecting general googleapis.com services like Play Store.
var strictCleanExitSuffixes = []string{
	"gemini.google.com",
	"geminiweb-pa.clients6.google.com",
	"robinfrontend-pa.googleapis.com",
	"proactivebackend-pa.googleapis.com",
	"signaler-pa.googleapis.com",
	"aistudio.google.com",
	"ai.google.dev",
	"deepmind.google",
	"generativelanguage.googleapis.com",
	"alkalimakersuite-pa.clients6.google.com",
	"notebooklm.google.com",
	"labs.google",
	"bard.google.com",
}

// IsStrictCleanExit reports whether addr belongs to the geo-strict service group (e.g. Gemini)
// that must bypass Opera's shared IP pool and use the dedicated non-Opera clean exit.
func (r *SmartRouter) IsStrictCleanExit(addr string) bool {
	host := extractHost(addr)
	if host == "" || net.ParseIP(host) != nil {
		return false
	}
	lower := strings.ToLower(strings.TrimSuffix(host, "."))
	for _, s := range r.ExtraStrictCleanHosts {
		s = strings.ToLower(strings.TrimSpace(s))
		if s != "" && matchDomain(lower, s) {
			return true
		}
	}
	for _, s := range strictCleanExitSuffixes {
		if matchDomain(lower, s) {
			return true
		}
	}
	return false
}
