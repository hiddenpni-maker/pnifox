/**
 * MHR-Tunnel — Google Apps Script Bridge (Code.gs)
 *
 * 1) Replace WORKER_URL with your deployed Cloudflare Worker URL (or VPS relay URL).
 * 2) Replace GATE_KEY with the 16-char gate key printed by `mhr-tunnel -print-gate-key -key YOUR_APP_KEY`.
 *    (Google Apps Script NEVER sees your real APP_KEY or decrypted traffic!)
 * 3) Deploy -> New deployment -> Web app -> Execute as: Me -> Who has access: Anyone.
 */

var WORKER_URL = "https://mhr-tunnel-worker.YOUR-SUBDOMAIN.workers.dev/";
var GATE_KEY   = "PASTE_16_CHAR_GATE_KEY_HERE";

function doGet(e) {
  return ContentService
    .createTextOutput(JSON.stringify({ ok: true, bridge: "mhr-tunnel-gas", v: 1 }))
    .setMimeType(ContentService.MimeType.JSON);
}

function doPost(e) {
  try {
    var raw = (e && e.postData && e.postData.contents) ? e.postData.contents : "";
    if (!raw || raw.length < 10) {
      return jsonOut({ ok: false, err: "empty body" });
    }
    if (!GATE_KEY || GATE_KEY === "PASTE_16_CHAR_GATE_KEY_HERE" || !WORKER_URL || WORKER_URL.indexOf("YOUR-SUBDOMAIN") !== -1) {
      return jsonOut({ ok: false, err: "bridge not configured" });
    }
    var parsed = JSON.parse(raw);
    if (!parsed || parsed.k !== GATE_KEY) {
      return jsonOut({ ok: false, err: "invalid gate key" });
    }

    var resp = UrlFetchApp.fetch(WORKER_URL, {
      method: "post",
      contentType: "application/json",
      payload: raw,
      muteHttpExceptions: true,
      followRedirects: false
    });

    var code = resp.getResponseCode();
    var text = resp.getContentText();
    if (code >= 200 && code < 300 && text) {
      return ContentService
        .createTextOutput(text)
        .setMimeType(ContentService.MimeType.JSON);
    }
    return jsonOut({ ok: false, err: "upstream HTTP " + code, body: (text || "").slice(0, 200) });
  } catch (err) {
    return jsonOut({ ok: false, err: String(err) });
  }
}

function jsonOut(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}
