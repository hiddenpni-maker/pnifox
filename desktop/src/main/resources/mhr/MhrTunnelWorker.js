import { DurableObject } from "cloudflare:workers";
import { connect } from "cloudflare:sockets";

// Wire Frame Types (MHR-T v1)
const FRAME_OPEN = 0x01;
const FRAME_OPEN_OK = 0x02;
const FRAME_DATA = 0x03;
const FRAME_CLOSE = 0x04;
const FRAME_PING = 0x05;

const MAX_RESPONSE_BYTES = 384 * 1024; // 384 KB per HTTP response
const MAX_DOWN_QUEUE_BYTES = 4 * 1024 * 1024; // 4 MB backpressure cap (safe under 128 MB DO limit)
const MAX_WAIT_MS = 22000;             // Keep well under Apps Script 60s UrlFetch timeout
const IDLE_SESSION_MS = 65000;         // Auto-close idle sockets to save Free Plan GB-s
const PLACEHOLDER_APP_KEY = "CHANGE-ME-TO-A-LONG-RANDOM-SECRET-KEY-32CHARS";

// Fallback ProxyIPs used only when Cloudflare Workers refuses direct connect()
// to Cloudflare-fronted hosts/IPs (loop-prevention). Override via env.PROXY_IP
// (comma-separated host[:port]) or set PROXY_IP="off" to disable fallback.
const DEFAULT_PROXY_IPS = ["proxyip.us.cmliussss.net", "proxyip.sg.cmliussss.net"];
const CF_PROXY_PORTS = new Set([80, 443, 2052, 2053, 2082, 2083, 2086, 2087, 2095, 2096, 8080, 8443, 8880]);

function isValidAppKey(raw) {
  const clean = String(raw || "").trim();
  return clean.length >= 8 && clean !== PLACEHOLDER_APP_KEY;
}

function constantTimeEqual(a, b) {
  const s1 = String(a || "");
  const s2 = String(b || "");
  if (s1.length !== s2.length) return false;
  let diff = 0;
  for (let i = 0; i < s1.length; i++) {
    diff |= s1.charCodeAt(i) ^ s2.charCodeAt(i);
  }
  return diff === 0;
}

function isNonRoutableIp(host) {
  const h = String(host || "").trim().toLowerCase();
  const ipv4 = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(h);
  if (ipv4) {
    const a = Number(ipv4[1]);
    const b = Number(ipv4[2]);
    if (a === 0 || a === 10 || a === 127) return true;
    if (a === 100 && b >= 64 && b <= 127) return true; // RFC 6598 CGNAT
    if (a === 169 && b === 254) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 198 && (b === 18 || b === 19)) return true; // RFC 2544 / FakeIP
    if (a >= 224) return true;
    return false;
  }
  if (!h.includes(":")) {
    return h === "localhost" || h.endsWith(".localhost");
  }
  const v4MappedDot = /^::ffff:(\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3})$/.exec(h);
  if (v4MappedDot) return isNonRoutableIp(v4MappedDot[1]);
  const v4MappedHex = /^::ffff:([0-9a-f]{1,4}):([0-9a-f]{1,4})$/.exec(h);
  if (v4MappedHex) {
    const hi = parseInt(v4MappedHex[1], 16);
    const lo = parseInt(v4MappedHex[2], 16);
    return isNonRoutableIp(`${(hi >> 8) & 255}.${hi & 255}.${(lo >> 8) & 255}.${lo & 255}`);
  }
  if (
    h === "::1" ||
    h === "::" ||
    h.startsWith("fc") ||
    h.startsWith("fd") ||
    h.startsWith("fe80:") ||
    h.startsWith("ff")
  ) {
    return true;
  }
  return false;
}

function parseProxyEntry(entry, fallbackPort) {
  const s = entry.trim();
  if (!s) return null;
  if (s.startsWith("[")) {
    const end = s.indexOf("]");
    if (end <= 1) return null;
    const hostname = s.slice(1, end);
    const rest = s.slice(end + 1);
    if (rest.startsWith(":")) {
      const p = parseInt(rest.slice(1), 10);
      if (Number.isFinite(p) && p >= 1 && p <= 65535) return { hostname, port: p };
    }
    return { hostname, port: fallbackPort };
  }
  const idx = s.lastIndexOf(":");
  if (idx > 0 && s.indexOf(":") === idx) {
    const hostname = s.slice(0, idx).trim();
    const p = parseInt(s.slice(idx + 1), 10);
    if (hostname && Number.isFinite(p) && p >= 1 && p <= 65535) {
      return { hostname, port: p };
    }
  }
  return { hostname: s, port: fallbackPort };
}

function isCloudflareLoopError(errMsg) {
  const m = String(errMsg || "").toLowerCase();
  return (
    m.includes("proxy request failed") ||
    m.includes("cannot connect to the specified address") ||
    m.includes("not allowed") ||
    m.includes("cloudflare") ||
    m.includes("loop")
  );
}

function getProxyCandidates(env, port, directErrMsg) {
  const raw = String((env && env.PROXY_IP) || "").trim();
  if (raw) {
    const lower = raw.toLowerCase();
    if (lower === "off" || lower === "none" || lower === "false") return [];
    return raw
      .split(/[\s,]+/)
      .map((e) => parseProxyEntry(e, port))
      .filter(Boolean);
  }
  if (!CF_PROXY_PORTS.has(port) || !isCloudflareLoopError(directErrMsg)) {
    return [];
  }
  return DEFAULT_PROXY_IPS.map((e) => parseProxyEntry(e, port)).filter(Boolean);
}

const encoder = new TextEncoder();
const decoder = new TextDecoder();

function toHex(buf) {
  return Array.from(new Uint8Array(buf))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function bytesToBase64(bytes) {
  let bin = "";
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    bin += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(bin);
}

function base64ToBytes(b64) {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

async function deriveAesKey(appKey) {
  const hash = await crypto.subtle.digest("SHA-256", encoder.encode(appKey));
  return crypto.subtle.importKey("raw", hash, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
}

async function deriveGateKey(appKey) {
  const hash = await crypto.subtle.digest("SHA-256", encoder.encode("gate:" + appKey));
  return toHex(hash).slice(0, 16);
}

async function encryptPayload(cryptoKey, sessionId, plainBytes) {
  const nonce = crypto.getRandomValues(new Uint8Array(12));
  const aad = encoder.encode(sessionId);
  const ct = new Uint8Array(
    await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce, additionalData: aad }, cryptoKey, plainBytes)
  );
  const out = new Uint8Array(12 + ct.length);
  out.set(nonce, 0);
  out.set(ct, 12);
  return bytesToBase64(out);
}

async function decryptPayload(cryptoKey, sessionId, b64) {
  const raw = base64ToBytes(b64);
  if (raw.length < 28) throw new Error("ciphertext too short");
  const nonce = raw.subarray(0, 12);
  const ct = raw.subarray(12);
  const aad = encoder.encode(sessionId);
  const plain = await crypto.subtle.decrypt({ name: "AES-GCM", iv: nonce, additionalData: aad }, cryptoKey, ct);
  return new Uint8Array(plain);
}

function decodeFrames(buf) {
  const frames = [];
  const view = new DataView(buf.buffer, buf.byteOffset, buf.byteLength);
  let off = 0;
  while (off + 13 <= buf.length) {
    const type = buf[off];
    const streamId = view.getUint32(off + 1, false);
    const seq = view.getUint32(off + 5, false);
    const len = view.getUint32(off + 9, false);
    off += 13;
    if (off + len > buf.length) break;
    frames.push({ type, streamId, seq, payload: buf.subarray(off, off + len) });
    off += len;
  }
  return frames;
}

function encodeFrames(frames) {
  let total = 0;
  for (const f of frames) total += 13 + f.payload.length;
  const out = new Uint8Array(total);
  const view = new DataView(out.buffer);
  let off = 0;
  for (const f of frames) {
    out[off] = f.type;
    view.setUint32(off + 1, f.streamId >>> 0, false);
    view.setUint32(off + 5, f.seq >>> 0, false);
    view.setUint32(off + 9, f.payload.length >>> 0, false);
    out.set(f.payload, off + 13);
    off += 13 + f.payload.length;
  }
  return out;
}

export class TunnelSession extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.env = env;
    this.streams = new Map();       // streamId -> { socket, writer, downSeq, closed }
    this.pendingStreams = new Set(); // streamIds currently awaiting socket.opened
    this.cancelledStreams = new Set(); // streamIds closed before socket.opened resolved
    this.downQueue = [];            // queued downlink frames
    this.downBytes = 0;
    this.waiters = [];              // pending long-poll resolvers
    this.spaceWaiters = [];         // pending backpressure resolvers
    this.lastActivity = Date.now();
    this.cryptoKeyPromise = null;
    this.cleanupTimer = null;
    this.proxyRR = 0;
  }

  getCryptoKey() {
    if (!this.cryptoKeyPromise) {
      const cleanKey = String((this.env && this.env.APP_KEY) || "").trim();
      this.cryptoKeyPromise = deriveAesKey(cleanKey);
    }
    return this.cryptoKeyPromise;
  }

  touch() {
    this.lastActivity = Date.now();
    if (!this.cleanupTimer) {
      this.cleanupTimer = setInterval(() => {
        if (Date.now() - this.lastActivity > IDLE_SESSION_MS) {
          this.closeAllStreams();
          clearInterval(this.cleanupTimer);
          this.cleanupTimer = null;
        }
      }, 15000);
    }
  }

  closeAllStreams() {
    for (const id of this.pendingStreams) {
      this.cancelledStreams.add(id);
    }
    this.pendingStreams.clear();
    for (const [id, st] of this.streams.entries()) {
      st.closed = true;
      try { st.writer?.close(); } catch {}
      try { st.socket?.close(); } catch {}
      this.streams.delete(id);
    }
    this.notifyWaiters();
    this.notifySpaceWaiters();
  }

  enqueueDown(frame) {
    this.downQueue.push(frame);
    this.downBytes += 13 + frame.payload.length;
    this.notifyWaiters();
  }

  notifyWaiters() {
    while (this.waiters.length > 0) {
      const fn = this.waiters.shift();
      try { fn(); } catch {}
    }
  }

  notifySpaceWaiters() {
    while (this.spaceWaiters.length > 0) {
      const fn = this.spaceWaiters.shift();
      try { fn(); } catch {}
    }
  }

  waitForDownSpace() {
    if (this.downBytes < MAX_DOWN_QUEUE_BYTES) return Promise.resolve();
    return new Promise((resolve) => {
      let done = false;
      const finish = () => {
        if (done) return;
        done = true;
        clearTimeout(t);
        resolve();
      };
      const t = setTimeout(() => {
        const idx = this.spaceWaiters.indexOf(finish);
        if (idx >= 0) this.spaceWaiters.splice(idx, 1);
        finish();
      }, 2000);
      this.spaceWaiters.push(finish);
    });
  }

  drainDownFrames() {
    const out = [];
    let bytes = 0;
    while (this.downQueue.length > 0) {
      const next = this.downQueue[0];
      const sz = 13 + next.payload.length;
      if (out.length > 0 && bytes + sz > MAX_RESPONSE_BYTES) break;
      this.downQueue.shift();
      this.downBytes = Math.max(0, this.downBytes - sz);
      out.push(next);
      bytes += sz;
    }
    if (this.downBytes < MAX_DOWN_QUEUE_BYTES) {
      this.notifySpaceWaiters();
    }
    return out;
  }

  waitForDown(waitMs) {
    if (this.downQueue.length > 0 || waitMs <= 0) return Promise.resolve();
    return new Promise((resolve) => {
      let done = false;
      const finish = () => {
        if (done) return;
        done = true;
        clearTimeout(t);
        resolve();
      };
      const t = setTimeout(() => {
        const idx = this.waiters.indexOf(finish);
        if (idx >= 0) this.waiters.splice(idx, 1);
        finish();
      }, Math.min(waitMs, MAX_WAIT_MS));
      this.waiters.push(finish);
    });
  }

  async openStream(streamId, targetStr) {
    const lastColon = targetStr.lastIndexOf(":");
    if (lastColon <= 0) {
      this.enqueueDown({ type: FRAME_CLOSE, streamId, seq: 0, payload: encoder.encode("invalid target") });
      return;
    }
    let hostname = targetStr.slice(0, lastColon).trim();
    if (hostname.startsWith("[") && hostname.endsWith("]")) {
      hostname = hostname.slice(1, -1);
    }
    const port = parseInt(targetStr.slice(lastColon + 1), 10);
    if (!hostname || !Number.isFinite(port) || port < 1 || port > 65535) {
      this.enqueueDown({ type: FRAME_CLOSE, streamId, seq: 0, payload: encoder.encode("invalid port") });
      return;
    }

    if (isNonRoutableIp(hostname)) {
      this.enqueueDown({ type: FRAME_CLOSE, streamId, seq: 0, payload: encoder.encode("non-routable ip") });
      return;
    }

    const existing = this.streams.get(streamId);
    if (existing) {
      existing.closed = true;
      this.streams.delete(streamId);
      try { existing.writer?.close(); } catch {}
      try { existing.socket?.close(); } catch {}
    }
    this.cancelledStreams.delete(streamId);
    this.pendingStreams.add(streamId);
    try {
      let socket;
      try {
        socket = connect({ hostname, port });
        await socket.opened;
      } catch (directErr) {
        const directMsg = directErr && directErr.message ? directErr.message : String(directErr);
        const proxies = getProxyCandidates(this.env, port, directMsg);
        if (proxies.length === 0) {
          throw directErr;
        }
        // Try at most 1 ProxyIP fallback so we stay well under the 50-subrequest Free plan cap.
        const proxy = proxies[this.proxyRR++ % proxies.length];
        socket = connect({ hostname: proxy.hostname, port: proxy.port });
        await socket.opened;
      }
      this.pendingStreams.delete(streamId);
      if (this.cancelledStreams.delete(streamId)) {
        try { socket.close(); } catch {}
        return;
      }
      const writer = socket.writable.getWriter();
      const st = { socket, writer, downSeq: 1, closed: false };
      this.streams.set(streamId, st);
      this.enqueueDown({ type: FRAME_OPEN_OK, streamId, seq: 0, payload: new Uint8Array(0) });

      // Background pump from remote TCP socket -> downQueue
      (async () => {
        const reader = socket.readable.getReader();
        try {
          while (!st.closed) {
            while (!st.closed && this.downBytes >= MAX_DOWN_QUEUE_BYTES) {
              await this.waitForDownSpace();
            }
            if (st.closed) break;
            const { value, done } = await reader.read();
            if (done) break;
            if (value && value.length > 0) {
              this.touch();
              // Split into max 64 KB frames for smooth multiplexing
              let off = 0;
              while (off < value.length && !st.closed) {
                const end = Math.min(off + 65536, value.length);
                const slice = value.slice(off, end);
                this.enqueueDown({ type: FRAME_DATA, streamId, seq: st.downSeq++, payload: slice });
                off = end;
              }
            }
          }
        } catch (err) {
          // Socket closed or reset
        } finally {
          if (!st.closed) {
            st.closed = true;
            this.streams.delete(streamId);
            this.enqueueDown({ type: FRAME_CLOSE, streamId, seq: st.downSeq++, payload: new Uint8Array(0) });
          }
          try { reader.releaseLock(); } catch {}
          try { writer.close(); } catch {}
          try { socket.close(); } catch {}
        }
      })();
    } catch (err) {
      this.pendingStreams.delete(streamId);
      if (this.cancelledStreams.delete(streamId)) return;
      const msg = (err && err.message ? err.message : String(err)).slice(0, 120);
      this.enqueueDown({ type: FRAME_CLOSE, streamId, seq: 0, payload: encoder.encode(msg) });
    }
  }

  async handleClientFrames(frames) {
    for (const f of frames) {
      if (f.type === FRAME_OPEN) {
        const target = decoder.decode(f.payload);
        // Kick off connection asynchronously so batch processing stays fast
        this.openStream(f.streamId, target);
      } else if (f.type === FRAME_DATA) {
        const st = this.streams.get(f.streamId);
        if (st && !st.closed) {
          try {
            await st.writer.write(f.payload);
          } catch (err) {
            st.closed = true;
            this.streams.delete(f.streamId);
            try { st.writer?.close(); } catch {}
            try { st.socket?.close(); } catch {}
            this.enqueueDown({ type: FRAME_CLOSE, streamId: f.streamId, seq: st.downSeq++, payload: encoder.encode("write failed") });
          }
        }
      } else if (f.type === FRAME_CLOSE) {
        if (this.pendingStreams.has(f.streamId)) {
          this.cancelledStreams.add(f.streamId);
        }
        const st = this.streams.get(f.streamId);
        if (st) {
          st.closed = true;
          this.streams.delete(f.streamId);
          try { await st.writer.close(); } catch {}
          try { st.socket.close(); } catch {}
        }
      } else if (f.type === FRAME_PING) {
        this.enqueueDown({ type: FRAME_PING, streamId: 0, seq: f.seq, payload: f.payload });
      }
    }
  }

  async fetch(request) {
    this.touch();
    try {
      const body = await request.json();
      const sessionId = String(body.s || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 32);
      const mode = body.m === "poll" ? "poll" : "push";
      const waitMs = Math.max(0, Math.min(Number(body.w || 0), MAX_WAIT_MS));
      const cryptoKey = await this.getCryptoKey();

      if (body.p && typeof body.p === "string" && body.p.length > 0) {
        const plain = await decryptPayload(cryptoKey, sessionId, body.p);
        const frames = decodeFrames(plain);
        await this.handleClientFrames(frames);
      }

      if (mode === "poll") {
        await this.waitForDown(waitMs || 18000);
      } else if (this.downQueue.length === 0 && waitMs > 0) {
        // Short piggyback grace window on push (e.g. 60ms) to reduce extra polls
        await this.waitForDown(Math.min(waitMs, 250));
      }

      const outFrames = this.drainDownFrames();
      const outPlain = encodeFrames(outFrames);
      const outEnc = await encryptPayload(cryptoKey, sessionId, outPlain);
      return Response.json({ ok: true, p: outEnc, n: outFrames.length });
    } catch (err) {
      return Response.json({ ok: false, err: err?.message || "internal error" }, { status: 400 });
    }
  }
}

export default {
  async fetch(request, env) {
    if (request.method === "GET") {
      return Response.json({ ok: true, service: "mhr-tunnel-worker", v: 1 });
    }
    if (request.method !== "POST") {
      return new Response("Method Not Allowed", { status: 405 });
    }
    try {
      if (!isValidAppKey(env && env.APP_KEY)) {
        return Response.json({ ok: false, err: "worker APP_KEY is not configured" }, { status: 503 });
      }
      const rawText = await request.text();
      const body = JSON.parse(rawText);
      const expectedGate = await deriveGateKey(String(env.APP_KEY).trim());
      if (!body.k || !constantTimeEqual(body.k, expectedGate)) {
        return Response.json({ ok: false, err: "unauthorized" }, { status: 403 });
      }
      const sessionId = String(body.s || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 32);
      if (!sessionId) {
        return Response.json({ ok: false, err: "missing session" }, { status: 400 });
      }
      const id = env.TUNNEL_SESSION.idFromName(sessionId);
      const stub = env.TUNNEL_SESSION.get(id);
      return stub.fetch(new Request(request.url, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: rawText,
      }));
    } catch (err) {
      return Response.json({ ok: false, err: err?.message || "bad request" }, { status: 400 });
    }
  },
};
