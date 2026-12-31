package ir.pnifox.core.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID

data class WorkerProxyIpPreset(
    val labelEn: String,
    val labelFa: String,
    val value: String,
)

data class WorkerCleanEdgePreset(
    val labelEn: String,
    val labelFa: String,
    val address: String,
)

data class WorkerPortPreset(
    val labelEn: String,
    val labelFa: String,
    val port: Int,
    val tls: Boolean,
)

data class WorkerDeployRequest(
    val apiToken: String,
    val accountId: String = "",
    val workerName: String = "",
    val uuid: String = UUID.randomUUID().toString(),
    val wsPath: String = "",
    val proxyIp: String = "ProxyIP.DE.CMLiussss.net:443",
    val cleanEdgeAddress: String = "104.16.132.229",
    val serverPort: Int = 443,
    val activeSocksPort: Int? = null,
)

data class WorkerDeployResult(
    val success: Boolean,
    val workerUrl: String = "",
    val workerName: String = "",
    val accountId: String = "",
    val uuid: String = "",
    val wsPath: String = "",
    val proxyIp: String = "",
    val vlessUri: String = "",
    val messageEn: String = "",
    val messageFa: String = "",
)

/**
 * Direct, client-side Cloudflare Worker VLESS-over-WebSocket deployer (zero third-party middleman).
 *
 * - Auto-discovers Account ID & `*.workers.dev` subdomain using the user's own Cloudflare API Token
 * - Deploys a clean, self-contained ES module (`worker.mjs`) with zero KV/D1 dependencies (eliminates Error 1101)
 * - Generates a unique random UUID & WebSocket path per deployment with dynamic Proxy IP fallback
 * - Optional routing through pnifox's active SOCKS5 tunnel when `api.cloudflare.com` is throttled locally
 */
object CloudflareWorkerDeployer {

    const val SIGNUP_URL: String = "https://dash.cloudflare.com/sign-up"
    const val TOKEN_CREATE_URL: String =
        "https://dash.cloudflare.com/profile/api-tokens?permissionGroupKeys=%5B%7B%22key%22%3A%22workers_scripts%22%2C%22type%22%3A%22edit%22%7D%2C%7B%22key%22%3A%22account_settings%22%2C%22type%22%3A%22read%22%7D%5D&accountId=*&zoneId=all&name=pnifox-worker"
    const val DASHBOARD_URL: String = "https://dash.cloudflare.com/"
    private const val CF_API_BASE: String = "https://api.cloudflare.com/client/v4"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val rng = SecureRandom()

    val proxyIpPresets: List<WorkerProxyIpPreset> = listOf(
        WorkerProxyIpPreset("Germany Relay (DE)", "رله آلمان (DE - پیشنهادی)", "ProxyIP.DE.CMLiussss.net:443"),
        WorkerProxyIpPreset("United States Relay (US)", "رله آمریکا (US)", "ProxyIP.US.CMLiussss.net:443"),
        WorkerProxyIpPreset("Singapore Relay (SG)", "رله سنگاپور (SG)", "ProxyIP.SG.CMLiussss.net:443"),
        WorkerProxyIpPreset("Oracle Cloud Relay", "رله اوراکل (Oracle)", "ProxyIP.Oracle.CMLiussss.net:443"),
        WorkerProxyIpPreset("Direct Only (No Proxy IP)", "بدون Proxy IP (فقط سایت‌های غیرکلادفلر)", ""),
    )

    val cleanEdgePresets: List<WorkerCleanEdgePreset> = listOf(
        WorkerCleanEdgePreset("Cloudflare Clean IP (104.16.132.229)", "آی‌پی تمیز پیش‌فرض (104.16.132.229)", "104.16.132.229"),
        WorkerCleanEdgePreset("Cloudflare Clean IP (104.17.3.81)", "آی‌پی تمیز جایگزین (104.17.3.81)", "104.17.3.81"),
        WorkerCleanEdgePreset("chatgpt.com (CF Anycast)", "دامنه chatgpt.com (کلادفلر)", "chatgpt.com"),
        WorkerCleanEdgePreset("Worker Domain Directly", "مستقیم دامنه خود ورکر", ""),
    )

    val nonTlsPorts: Set<Int> = setOf(80, 8080, 8880, 2052, 2082, 2086, 2095)

    val portPresets: List<WorkerPortPreset> = listOf(
        WorkerPortPreset("443 (TLS Default)", "۴۴۳ (TLS پیش‌فرض)", 443, true),
        WorkerPortPreset("8443 (Alt TLS)", "۸۴۴۳ (TLS جایگزین)", 8443, true),
        WorkerPortPreset("2053 (Alt TLS)", "۲۰۵۳ (TLS جایگزین)", 2053, true),
        WorkerPortPreset("8080 (No-TLS / Anti-DPI)", "۸۰۸۰ (بدون TLS — ضد اختلال)", 8080, false),
        WorkerPortPreset("8880 (Alt No-TLS)", "۸۸۸۰ (بدون TLS جایگزین)", 8880, false),
    )

    fun generateRandomWorkerName(): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val suffix = buildString {
            repeat(6) { append(alphabet[rng.nextInt(alphabet.length)]) }
        }
        return "edge-node-$suffix"
    }

    fun generateRandomWsPath(): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val token = buildString {
            repeat(8) { append(alphabet[rng.nextInt(alphabet.length)]) }
        }
        return "/ws-$token"
    }

    fun sanitizeWorkerName(raw: String): String {
        val cleaned = raw.trim().lowercase()
            .replace(Regex("[^a-z0-9-]"), "-")
            .replace(Regex("-+"), "-")
            .trim('-')
        return if (cleaned.length in 3..54) cleaned else generateRandomWorkerName()
    }

    fun buildVlessUri(
        workerHost: String,
        uuid: String,
        wsPath: String,
        cleanEdgeAddress: String = "",
        port: Int = 443,
        proxyIp: String = "",
        remark: String = "pnifox Personal Worker",
    ): String {
        val targetAddr = cleanEdgeAddress.trim().ifBlank { workerHost }
        val normalizedPath = if (wsPath.startsWith("/")) wsPath else "/$wsPath"
        val fullPath = if (proxyIp.isNotBlank()) {
            "$normalizedPath?ed=2048&proxyip=${urlEncode(proxyIp.trim())}"
        } else {
            "$normalizedPath?ed=2048"
        }
        val encPath = urlEncode(fullPath)
        val encRemark = urlEncode(remark)
        val useTls = port !in nonTlsPorts
        return if (useTls) {
            "vless://$uuid@$targetAddr:$port?encryption=none&security=tls&sni=$workerHost&fp=chrome&alpn=http%2F1.1&type=ws&host=$workerHost&path=$encPath#$encRemark"
        } else {
            "vless://$uuid@$targetAddr:$port?encryption=none&security=none&type=ws&host=$workerHost&path=$encPath#$encRemark"
        }
    }

    suspend fun deployPersonalWorker(req: WorkerDeployRequest): WorkerDeployResult = withContext(Dispatchers.IO) {
        val token = req.apiToken.trim()
        if (token.length < 16) {
            return@withContext WorkerDeployResult(
                success = false,
                messageEn = "Please paste a valid Cloudflare API Token first.",
                messageFa = "لطفاً ابتدا یک Cloudflare API Token معتبر وارد کنید.",
            )
        }

        val client = RealSpeedTestEngine.buildSpeedOkHttpClient(
            socksPort = req.activeSocksPort?.takeIf { it in 1..65535 },
            connectTimeoutMs = 12_000L,
            readTimeoutMs = 20_000L,
            writeTimeoutMs = 20_000L,
            maxIdleConnections = 2,
        ).newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(35, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        try {
            // 1. Resolve Account ID (manual or auto-discovered from Cloudflare API)
            val accountId = req.accountId.trim().ifBlank {
                fetchPrimaryAccountId(client, token)
                    ?: return@withContext WorkerDeployResult(
                        success = false,
                        messageEn = "Could not auto-detect Account ID. Check token permissions (Account Settings: Read + Workers Scripts: Edit) or enter Account ID manually.",
                        messageFa = "شناسه اکانت (Account ID) خودکار پیدا نشد. دسترسی توکن را چک کنید (Workers Scripts: Edit + Account: Read) یا Account ID را دستی وارد کنید.",
                    )
            }

            if (!accountId.matches(Regex("^[0-9a-fA-F]{32}$"))) {
                return@withContext WorkerDeployResult(
                    success = false,
                    messageEn = "Invalid Cloudflare Account ID format. Expected a 32-character hex ID.",
                    messageFa = "فرمت Account ID کلادفلر نامعتبر است (باید ۳۲ کاراکتر هگز باشد).",
                )
            }

            // 2. Discover or ensure workers.dev subdomain
            val subdomain = fetchWorkersSubdomain(client, token, accountId)
                ?: return@withContext WorkerDeployResult(
                    success = false,
                    accountId = accountId,
                    messageEn = "No workers.dev subdomain found on this account. Open Cloudflare Dashboard -> Workers & Pages once to activate your free workers.dev subdomain.",
                    messageFa = "ساب‌دامین workers.dev روی این اکانت فعال نیست. یک بار در داشبورد کلادفلر وارد بخش Workers & Pages شوید تا ساب‌دامین رایگان شما فعال شود.",
                )

            val workerName = sanitizeWorkerName(req.workerName)
            val uuid = req.uuid.trim().ifBlank { UUID.randomUUID().toString() }
            if (!uuid.replace("-", "").matches(Regex("^[0-9a-fA-F]{32}$"))) {
                return@withContext WorkerDeployResult(
                    success = false,
                    accountId = accountId,
                    messageEn = "Invalid UUID format. Expected a standard 32-hex UUID.",
                    messageFa = "فرمت UUID نامعتبر است. یک UUID استاندارد ۳۲ کاراکتری وارد کنید.",
                )
            }
            val wsPath = req.wsPath.trim().ifBlank { generateRandomWsPath() }.let {
                if (it.startsWith("/")) it else "/$it"
            }
            val proxyIp = req.proxyIp.trim()
            val scriptJs = generateWorkerModuleJs(
                uuid = uuid,
                wsPath = wsPath,
                defaultProxyIp = proxyIp,
            )

            // 3. Upload ES Module Worker via Cloudflare Workers API (no KV/D1 required -> zero Error 1101)
            val metadataJson = """{"main_module":"worker.mjs","compatibility_date":"2024-09-23"}"""
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "metadata",
                    null,
                    metadataJson.toRequestBody("application/json".toMediaType()),
                )
                .addFormDataPart(
                    "worker.mjs",
                    "worker.mjs",
                    scriptJs.toRequestBody("application/javascript+module".toMediaType()),
                )
                .build()

            val deployHttpReq = Request.Builder()
                .url("$CF_API_BASE/accounts/$accountId/workers/scripts/$workerName")
                .header("Authorization", "Bearer $token")
                .put(multipart)
                .build()

            val deployRespBody = client.newCall(deployHttpReq).execute().use { resp ->
                val bodyStr = readBoundedText(resp.body)
                if (!resp.isSuccessful) {
                    val cfErr = extractCloudflareError(bodyStr)
                    return@withContext WorkerDeployResult(
                        success = false,
                        accountId = accountId,
                        messageEn = "Deploy failed (HTTP ${resp.code}): $cfErr",
                        messageFa = "خطا در دیپلوی ورکر (HTTP ${resp.code}): $cfErr",
                    )
                }
                bodyStr
            }
            if (!isCloudflareSuccess(deployRespBody)) {
                val cfErr = extractCloudflareError(deployRespBody)
                return@withContext WorkerDeployResult(
                    success = false,
                    accountId = accountId,
                    messageEn = "Cloudflare rejected worker script: $cfErr",
                    messageFa = "کلادفلر اسکریپت را رد کرد: $cfErr",
                )
            }

            // 4. Enable workers.dev route for this script
            val enableReq = Request.Builder()
                .url("$CF_API_BASE/accounts/$accountId/workers/scripts/$workerName/subdomain")
                .header("Authorization", "Bearer $token")
                .post("""{"enabled":true}""".toRequestBody("application/json".toMediaType()))
                .build()
            val subdomainEnabledOk = runCatching {
                client.newCall(enableReq).execute().use { resp ->
                    val ok = resp.isSuccessful
                    resp.body?.close()
                    ok
                }
            }.getOrDefault(false)

            val workerHost = "$workerName.$subdomain.workers.dev"
            val vlessUri = buildVlessUri(
                workerHost = workerHost,
                uuid = uuid,
                wsPath = wsPath,
                cleanEdgeAddress = req.cleanEdgeAddress,
                port = req.serverPort.coerceIn(1, 65535),
                proxyIp = proxyIp,
                remark = "CF-Worker-$workerName",
            )

            WorkerDeployResult(
                success = true,
                workerUrl = "https://$workerHost",
                workerName = workerName,
                accountId = accountId,
                uuid = uuid,
                wsPath = wsPath,
                proxyIp = proxyIp,
                vlessUri = vlessUri,
                messageEn = if (subdomainEnabledOk) {
                    "Personal Worker '$workerHost' deployed & ready! Added directly to your Servers list."
                } else {
                    "Worker '$workerHost' uploaded, but enabling workers.dev route failed. Enable the route in Cloudflare Dashboard -> Workers."
                },
                messageFa = if (subdomainEnabledOk) {
                    "سرور شخصی '$workerHost' با موفقیت ساخته شد و مستقیم به لیست سرورهای شما اضافه شد!"
                } else {
                    "اسکریپت '$workerHost' آپلود شد ولی فعال‌سازی مسیر workers.dev ناموفق بود؛ از داشبورد کلادفلر مسیر workers.dev را فعال کنید."
                },
            )
        } catch (t: Throwable) {
            val detail = t.message ?: t.javaClass.simpleName
            WorkerDeployResult(
                success = false,
                messageEn = "Connection error to Cloudflare API: $detail (if blocked on your ISP, connect AETHER or Firefox VPN first and retry).",
                messageFa = "خطا در ارتباط با API کلادفلر: $detail (اگر روی اینترنت شما باز نمی‌شود، اول AETHER یا Firefox VPN را روشن کنید و دوباره بزنید).",
            )
        } finally {
            runCatching { client.dispatcher.executorService.shutdown() }
            runCatching { client.connectionPool.evictAll() }
        }
    }

    private fun readBoundedText(body: okhttp3.ResponseBody?, maxBytes: Long = 1024L * 1024L): String {
        if (body == null) return ""
        val src = body.source()
        src.request(maxBytes + 1L)
        val buf = src.buffer
        return buf.clone().readUtf8(minOf(buf.size, maxBytes))
    }

    private fun fetchPrimaryAccountId(client: okhttp3.OkHttpClient, token: String): String? = runCatching {
        val req = Request.Builder()
            .url("$CF_API_BASE/accounts?per_page=5")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val root = json.parseToJsonElement(readBoundedText(resp.body)).jsonObject
            val arr = root["result"]?.jsonArray ?: return@use null
            arr.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    private fun fetchWorkersSubdomain(client: okhttp3.OkHttpClient, token: String, accountId: String): String? = runCatching {
        val req = Request.Builder()
            .url("$CF_API_BASE/accounts/$accountId/workers/subdomain")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val root = json.parseToJsonElement(readBoundedText(resp.body)).jsonObject
            root["result"]?.jsonObject?.get("subdomain")?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    private fun isCloudflareSuccess(body: String): Boolean = runCatching {
        json.parseToJsonElement(body).jsonObject["success"]?.jsonPrimitive?.booleanOrNull == true
    }.getOrDefault(false)

    private fun extractCloudflareError(body: String): String = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val errs = root["errors"]?.jsonArray
        val first = errs?.firstOrNull()?.jsonObject
        val code = first?.get("code")?.jsonPrimitive?.content
        val msg = first?.get("message")?.jsonPrimitive?.content
        if (!msg.isNullOrBlank()) {
            val cleanMsg = DiagnosticReportBuilder.sanitizeText(msg).take(160)
            if (!code.isNullOrBlank()) "[$code] $cleanMsg" else cleanMsg
        } else {
            "Unexpected Cloudflare API response"
        }
    }.getOrElse { "Unexpected Cloudflare API response" }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun jsStringLiteral(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\r' -> append("\\r")
                '\n' -> append("\\n")
                '\t' -> append("\\t")
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                else -> append(ch)
            }
        }
        append('"')
    }

    /**
     * Generates a clean, zero-dependency Cloudflare Workers ES Module (`worker.mjs`)
     * implementing standard VLESS-over-WebSocket with dynamic Proxy IP fallback and safe error handling.
     */
    fun generateWorkerModuleJs(
        uuid: String,
        wsPath: String = "/ws-edge",
        defaultProxyIp: String = "",
    ): String {
        val hexId = uuid.replace("-", "").lowercase()
        require(hexId.matches(Regex("^[0-9a-f]{32}$"))) { "Invalid UUID for Cloudflare Worker: must contain 32 hex digits." }
        val safePath = wsPath.trim().ifBlank { "/ws-edge" }.let { if (it.startsWith("/")) it else "/$it" }
            .substringBefore('?')
            .substringBefore('#')
        val safeProxy = defaultProxyIp.trim()
        val nodeIdLit = jsStringLiteral(hexId)
        val wsPathLit = jsStringLiteral(safePath)
        val proxyLit = jsStringLiteral(safeProxy)
        return """
import { connect } from 'cloudflare:sockets';

const NODE_ID = $nodeIdLit;
const DEFAULT_WS_PATH = $wsPathLit;
const DEFAULT_RELAY = $proxyLit;
const DOH_URL = "https://dns.google/dns-query";
const ALLOWED_PORTS = new Set([
  53, 80, 123, 443, 465, 587, 853, 993, 995,
  2053, 2083, 2087, 2096,
  5222, 5223, 5228, 5229, 5242, 5269,
  8080, 8443, 8880,
]);
const OPEN_TIMEOUT_MS = 2500;
const FIRST_BYTE_MS = 3000;

export default {
  async fetch(request) {
    try {
      const url = new URL(request.url);
      if ((request.headers.get('Upgrade') || '').toLowerCase() !== 'websocket') {
        return new Response('<html><head><title>Edge Service</title></head><body><h3>Service Online</h3></body></html>', {
          status: 200,
          headers: { 'content-type': 'text/html; charset=utf-8' },
        });
      }
      if (DEFAULT_WS_PATH && DEFAULT_WS_PATH !== '/' && url.pathname !== DEFAULT_WS_PATH) {
        return new Response('Not Found', { status: 404 });
      }
      const reqRelay = (url.searchParams.get('proxyip') || '').trim();
      const relay = (reqRelay && isSafeRelayAddr(reqRelay)) ? reqRelay : DEFAULT_RELAY;
      return handleWs(request, relay);
    } catch (_) {
      return new Response('Edge error', { status: 500 });
    }
  },
};

function handleWs(request, relayAddr) {
  const [client, server] = Object.values(new WebSocketPair());
  try { server.accept({ allowHalfOpen: true }); } catch (_) { server.accept(); }

  const early = request.headers.get('sec-websocket-protocol') || '';
  let remote = null;
  let opened = null;
  let isDns = false;
  let dnsWrite = null;

  const readable = new ReadableStream({
    start(ctrl) {
      server.addEventListener('message', (ev) => {
        const d = ev.data;
        if (typeof d === 'string') return;
        if (ArrayBuffer.isView(d)) {
          ctrl.enqueue(new Uint8Array(d.buffer, d.byteOffset, d.byteLength));
        } else if (d instanceof ArrayBuffer || (d && typeof d.byteLength === 'number')) {
          ctrl.enqueue(new Uint8Array(d));
        } else if (d && typeof d.arrayBuffer === 'function') {
          d.arrayBuffer().then((ab) => { try { ctrl.enqueue(new Uint8Array(ab)); } catch (_) {} }).catch(() => {});
        }
      });
      server.addEventListener('close', () => { try { ctrl.close(); } catch (_) {} });
      server.addEventListener('error', (err) => { try { ctrl.error(err); } catch (_) {} });
      if (early) {
        try {
          const b = decodeB64Url(early);
          if (b.byteLength > 0) ctrl.enqueue(b);
        } catch (_) {}
      }
    },
    cancel() { safeClose(server); },
  });

  readable.pipeTo(new WritableStream({
    async write(chunk) {
      if (isDns) return dnsWrite(chunk);
      if (remote) {
        await opened;
        const w = remote.writable.getWriter();
        try { await w.write(chunk); } finally { try { w.releaseLock(); } catch (_) {} }
        return;
      }
      const p = parseVless(chunk, NODE_ID);
      if (!p.ok) throw new Error('bad header');
      if (!ALLOWED_PORTS.has(p.port)) throw new Error('port blocked');
      const resp = new Uint8Array([p.version, 0]);
      const payload = chunk.slice(p.payloadOffset);
      if (p.isUdp) {
        if (p.port !== 53) throw new Error('udp non-53');
        isDns = true;
        dnsWrite = makeDns(server, resp);
        return dnsWrite(payload);
      }
      await dial(p.host, p.port, payload, server, resp, relayAddr, (sock, prom) => {
        remote = sock;
        opened = prom;
      });
    },
  })).catch(() => safeClose(server));

  return new Response(null, { status: 101, webSocket: client });
}

async function openWithTimeout(host, port, ms) {
  const sock = connect({ hostname: host, port });
  sock.closed.catch(() => {});
  let timer;
  try {
    await Promise.race([
      sock.opened,
      new Promise((_, rej) => { timer = setTimeout(() => rej(new Error('open-timeout')), ms); }),
    ]);
    return sock;
  } catch (e) {
    sock.opened.catch(() => {});
    try { sock.close(); } catch (_) {}
    throw e;
  } finally {
    clearTimeout(timer);
  }
}

async function dial(host, port, initial, ws, resp, relay, register) {
  async function openAndSend(h, p) {
    const sock = await openWithTimeout(h, p, OPEN_TIMEOUT_MS);
    register(sock, Promise.resolve());
    if (initial.byteLength > 0) {
      const w = sock.writable.getWriter();
      try { await w.write(initial); } finally { try { w.releaseLock(); } catch (_) {} }
    }
    return sock;
  }
  async function retryViaRelay() {
    if (!relay || !isSafeRelayAddr(relay)) { safeClose(ws); return; }
    const [rh, rp] = splitHP(relay, 443);
    try {
      const s2 = await openAndSend(rh, rp);
      pumpOut(s2, ws, resp, null).catch(() => safeClose(ws));
    } catch (_) { safeClose(ws); }
  }
  try {
    const sock = await openAndSend(host, port);
    pumpOut(sock, ws, resp, retryViaRelay).catch(() => safeClose(ws));
  } catch (_) {
    await retryViaRelay();
  }
}

async function pumpOut(sock, ws, resp, retryFn) {
  let header = resp;
  let hasData = false;
  const firstByte = setTimeout(() => {
    if (!hasData) { try { sock.close(); } catch (_) {} }
  }, FIRST_BYTE_MS);
  try {
    await sock.readable.pipeTo(new WritableStream({
      write(chunk) {
        if (ws.readyState !== 1 && ws.readyState !== 2) throw new Error('ws closed');
        const u8 = chunk instanceof Uint8Array ? chunk : new Uint8Array(chunk);
        if (!hasData) { hasData = true; clearTimeout(firstByte); }
        if (header) {
          const out = new Uint8Array(header.length + u8.byteLength);
          out.set(header, 0);
          out.set(u8, header.length);
          ws.send(out.buffer);
          header = null;
        } else {
          ws.send(u8.buffer.slice(u8.byteOffset, u8.byteOffset + u8.byteLength));
        }
      },
    }));
  } catch (_) {
  } finally {
    clearTimeout(firstByte);
  }
  if (!hasData && retryFn) { try { await retryFn(); } catch (_) { safeClose(ws); } }
  else safeClose(ws);
}

function makeDns(ws, resp) {
  let sent = false;
  let buf = new Uint8Array(0);
  const MAX_DNS_BUF = 65536;
  return async (chunk) => {
    const a = chunk instanceof Uint8Array ? chunk : new Uint8Array(chunk);
    if (buf.length + a.length > MAX_DNS_BUF) { safeClose(ws); return; }
    const m = new Uint8Array(buf.length + a.length);
    m.set(buf, 0); m.set(a, buf.length); buf = m;
    while (buf.length >= 2) {
      const len = (buf[0] << 8) | buf[1];
      if (len === 0) { buf = buf.slice(2); continue; }
      if (len > 4096) { safeClose(ws); return; }
      if (buf.length < 2 + len) break;
      const q = buf.slice(2, 2 + len);
      buf = buf.slice(2 + len);
      const ctrl = new AbortController();
      const dnsTimer = setTimeout(() => ctrl.abort(), 8000);
      let r;
      try {
        r = await fetch(DOH_URL, {
          method: 'POST',
          headers: { 'content-type': 'application/dns-message', 'accept': 'application/dns-message' },
          body: q,
          signal: ctrl.signal,
        });
      } catch (_) {
        continue;
      } finally {
        clearTimeout(dnsTimer);
      }
      if (!r.ok) continue;
      if (ws.readyState !== 1 && ws.readyState !== 2) return;
      const ans = new Uint8Array(await r.arrayBuffer());
      if (ans.length === 0 || ans.length > 65535) continue;
      const pfx = new Uint8Array([(ans.length >> 8) & 0xff, ans.length & 0xff]);
      const head = sent ? new Uint8Array(0) : resp;
      const out = new Uint8Array(head.length + 2 + ans.length);
      out.set(head, 0); out.set(pfx, head.length); out.set(ans, head.length + 2);
      ws.send(out.buffer);
      sent = true;
    }
  };
}

function safeClose(ws) { try { if (ws.readyState <= 1) ws.close(); } catch (_) {} }
function isPrivateOrLocalHost(h) {
  const s = (h || '').trim().toLowerCase().replace(/^\[|\]$/g, '');
  if (!s || s === 'localhost' || s.endsWith('.local') || s.endsWith('.internal')) return true;
  if (s === '::1' || s === '::' || s.startsWith('fc') || s.startsWith('fd') || s.startsWith('fe80')) return true;
  const m = s.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
  if (m) {
    const [a, b] = [parseInt(m[1], 10), parseInt(m[2], 10)];
    if (a === 0 || a === 10 || a === 127 || (a === 169 && b === 254) || (a === 192 && b === 168) || (a === 172 && b >= 16 && b <= 31)) return true;
  }
  return false;
}
function isSafeRelayAddr(addr) {
  if (!addr || addr.length > 256) return false;
  const [h, p] = splitHP(addr, 443);
  if (!h || isPrivateOrLocalHost(h)) return false;
  return ALLOWED_PORTS.has(p);
}
function splitHP(s, d) {
  const t = s.trim();
  if (t.startsWith('[')) {
    const end = t.indexOf(']');
    if (end > 1) {
      const host = t.slice(1, end);
      const rest = t.slice(end + 1);
      if (rest.startsWith(':')) {
        const p = parseInt(rest.slice(1), 10);
        return [host, Number.isFinite(p) && p > 0 && p <= 65535 ? p : d];
      }
      return [host, d];
    }
  }
  const i = t.lastIndexOf(':');
  if (i > 0 && t.indexOf(':') === i) {
    const p = parseInt(t.slice(i + 1), 10);
    return [t.slice(0, i), Number.isFinite(p) && p > 0 && p <= 65535 ? p : d];
  }
  return [t, d];
}
function decodeB64Url(s) {
  let b = s.trim().replace(/-/g, '+').replace(/_/g, '/');
  while (b.length % 4 !== 0) b += '=';
  const bin = atob(b);
  const u = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i);
  return u;
}
function parseVless(chunk, expectedHex) {
  const b = chunk instanceof Uint8Array ? chunk : new Uint8Array(chunk);
  if (b.byteLength < 24) return { ok: false };
  const ver = b[0];
  let hex = '';
  for (let i = 1; i <= 16; i++) hex += b[i].toString(16).padStart(2, '0');
  if (hex !== expectedHex) return { ok: false };
  const optLen = b[17];
  if (18 + optLen + 3 > b.byteLength) return { ok: false };
  const cmd = b[18 + optLen];
  if (cmd !== 1 && cmd !== 2) return { ok: false };
  const pi = 19 + optLen;
  if (pi + 3 > b.byteLength) return { ok: false };
  const port = (b[pi] << 8) | b[pi + 1];
  if (port <= 0) return { ok: false };
  const at = b[pi + 2];
  let i = pi + 3, host = '';
  if (at === 1) {
    if (i + 4 > b.byteLength) return { ok: false };
    host = b.slice(i, i + 4).join('.'); i += 4;
  } else if (at === 2) {
    if (i >= b.byteLength) return { ok: false };
    const l = b[i++];
    if (l === 0 || i + l > b.byteLength) return { ok: false };
    host = new TextDecoder().decode(b.slice(i, i + l)); i += l;
  } else if (at === 3) {
    if (i + 16 > b.byteLength) return { ok: false };
    const p = [];
    for (let k = 0; k < 8; k++) p.push(((b[i + k * 2] << 8) | b[i + k * 2 + 1]).toString(16));
    host = p.join(':'); i += 16;
  } else return { ok: false };
  return { ok: true, version: ver, isUdp: cmd === 2, host, port, payloadOffset: i };
}
""".trimIndent()
    }
}
