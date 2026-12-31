#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="$ROOT_DIR/desktop/cores/linux-x64"
ASSETS_OUT="$OUT_DIR/assets"
TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/pnifox_linux_cores.XXXXXX")"
trap 'rm -rf "$TMP_DIR"' EXIT

mkdir -p "$OUT_DIR" "$ASSETS_OUT"

download_if_missing() {
  local url="$1"
  local dest="$2"
  local expected_sha256="${3:-}"
  if [ ! -f "$dest" ]; then
    echo "Downloading $url ..."
    local tmp="${dest}.part"
    rm -f "$tmp"
    curl -fsSL -A "pnifox-build" "$url" -o "$tmp"
    if [ ! -s "$tmp" ]; then
      rm -f "$tmp"
      echo "ERROR: Downloaded file is empty: $url" >&2
      return 1
    fi
    mv -f "$tmp" "$dest"
  fi
  if [ -n "$expected_sha256" ]; then
    local want="${expected_sha256#sha256:}"
    want="$(printf '%s' "$want" | tr '[:upper:]' '[:lower:]')"
    local got=""
    if command -v sha256sum >/dev/null 2>&1; then
      got="$(sha256sum "$dest" | awk '{print tolower($1)}')"
    elif command -v shasum >/dev/null 2>&1; then
      got="$(shasum -a 256 "$dest" | awk '{print tolower($1)}')"
    else
      rm -f "$dest"
      echo "ERROR: Neither sha256sum nor shasum available to verify $dest" >&2
      return 1
    fi
    if [ "$got" != "$want" ]; then
      rm -f "$dest"
      echo "ERROR: SHA-256 mismatch for $dest (expected $want, got $got)" >&2
      return 1
    fi
  fi
}

extract_asset_sha256() {
  local json_text="$1"
  local asset_name="$2"
  python3 -c '
import json, sys
data = json.load(sys.stdin)
target = sys.argv[1]
for a in data.get("assets", []):
    if a.get("name") == target:
        d = str(a.get("digest") or "")
        if d:
            print(d)
            break
' "$asset_name" <<<"$json_text" 2>/dev/null || true
}

github_api() {
  local url="$1"
  if [ -n "${GITHUB_TOKEN:-}" ]; then
    curl -fsSL -H "Authorization: Bearer ${GITHUB_TOKEN}" -H "Accept: application/vnd.github+json" -A "pnifox-build" "$url"
  else
    curl -fsSL -H "Accept: application/vnd.github+json" -A "pnifox-build" "$url"
  fi
}

extract_json_urls() {
  grep -ioE '"browser_download_url":[[:space:]]*"[^"]+"' | cut -d'"' -f4 || true
}

echo "[1/7] Fetching CluvexStudio/Aether Linux x86_64..."
AETHER_REL_JSON="$(github_api https://api.github.com/repos/CluvexStudio/Aether/releases/latest 2>/dev/null || true)"
AETHER_TAG="$(printf '%s' "$AETHER_REL_JSON" | grep -oE '"tag_name":[[:space:]]*"[^"]+"' | head -1 | cut -d'"' -f4 || true)"
AETHER_TAG="${AETHER_TAG:-v2.5.0}"
AETHER_ASSET_URL="$(printf '%s' "$AETHER_REL_JSON" | extract_json_urls | grep -iE 'linux.*(x86_64|amd64).*\.(tar\.gz|tgz|zip)$' | head -1 || true)"
if [ -z "$AETHER_ASSET_URL" ]; then
  AETHER_ASSET_URL="https://github.com/CluvexStudio/Aether/releases/download/${AETHER_TAG}/aether-linux-x86_64.tar.gz"
fi
AETHER_SHA256="$(extract_asset_sha256 "$AETHER_REL_JSON" "$(basename "$AETHER_ASSET_URL")")"
AETHER_FILE="$TMP_DIR/$(basename "$AETHER_ASSET_URL")"
download_if_missing "$AETHER_ASSET_URL" "$AETHER_FILE" "$AETHER_SHA256"
rm -rf "$TMP_DIR/aether_ext" && mkdir -p "$TMP_DIR/aether_ext"
if [[ "$AETHER_FILE" == *.tar.gz ]] || [[ "$AETHER_FILE" == *.tgz ]]; then
  tar -xzf "$AETHER_FILE" -C "$TMP_DIR/aether_ext"
else
  unzip -qo "$AETHER_FILE" -d "$TMP_DIR/aether_ext"
fi
find "$TMP_DIR/aether_ext" -type f -name "aether" -exec cp -f {} "$OUT_DIR/aether" \;
find "$TMP_DIR/aether_ext" -type f -name "psiphon-tunnel-core" -exec cp -f {} "$OUT_DIR/psiphon-tunnel-core" \;
find "$TMP_DIR/aether_ext" -type f -name "lyrebird" -exec cp -f {} "$OUT_DIR/lyrebird" \;

echo "[2/7] Fetching Tor Linux Expert Bundle..."
TOR_VER="$(curl -fsSL https://dist.torproject.org/torbrowser/ | grep -oE 'href="[0-9]+\.[0-9]+\.[0-9]+/"' | tr -d 'href="/' | sort -V | tail -1 || echo '16.0.3')"
TOR_TAR="$TMP_DIR/tor-linux-$TOR_VER.tar.gz"
download_if_missing "https://dist.torproject.org/torbrowser/$TOR_VER/tor-expert-bundle-linux-x86_64-$TOR_VER.tar.gz" "$TOR_TAR"
if [ -f "$TOR_TAR" ]; then
  rm -rf "$TMP_DIR/tor_ext" && mkdir -p "$TMP_DIR/tor_ext"
  tar -xzf "$TOR_TAR" -C "$TMP_DIR/tor_ext"
  find "$TMP_DIR/tor_ext" -type f -name "tor" -exec cp -f {} "$OUT_DIR/tor" \;
  find "$TMP_DIR/tor_ext" -type f -name "lyrebird" -exec cp -f {} "$OUT_DIR/lyrebird" \;
fi

echo "[3/7] Fetching XTLS/Xray-core Linux 64-bit..."
XRAY_REL_JSON="$(github_api https://api.github.com/repos/XTLS/Xray-core/releases/latest 2>/dev/null || true)"
XRAY_URL="$(printf '%s' "$XRAY_REL_JSON" | extract_json_urls | grep -E 'Xray-linux-64\.zip$' | head -1 || true)"
XRAY_URL="${XRAY_URL:-https://github.com/XTLS/Xray-core/releases/latest/download/Xray-linux-64.zip}"
XRAY_SHA256="$(extract_asset_sha256 "$XRAY_REL_JSON" "$(basename "$XRAY_URL")")"
download_if_missing "$XRAY_URL" "$TMP_DIR/xray-linux.zip" "$XRAY_SHA256"
rm -rf "$TMP_DIR/xray_ext" && mkdir -p "$TMP_DIR/xray_ext"
unzip -qo "$TMP_DIR/xray-linux.zip" -d "$TMP_DIR/xray_ext"
cp -f "$TMP_DIR/xray_ext/xray" "$OUT_DIR/xray"

echo "[4/7] Fetching SagerNet/sing-box Linux amd64..."
SB_REL_JSON="$(github_api https://api.github.com/repos/SagerNet/sing-box/releases/latest 2>/dev/null || true)"
SB_URL="$(printf '%s' "$SB_REL_JSON" | extract_json_urls | grep -E 'linux-amd64\.tar\.gz$' | head -1 || true)"
SB_URL="${SB_URL:-https://github.com/SagerNet/sing-box/releases/download/v1.14.4/sing-box-1.14.4-linux-amd64.tar.gz}"
SB_SHA256="$(extract_asset_sha256 "$SB_REL_JSON" "$(basename "$SB_URL")")"
download_if_missing "$SB_URL" "$TMP_DIR/singbox-linux.tar.gz" "$SB_SHA256"
rm -rf "$TMP_DIR/sb_ext" && mkdir -p "$TMP_DIR/sb_ext"
tar -xzf "$TMP_DIR/singbox-linux.tar.gz" -C "$TMP_DIR/sb_ext"
find "$TMP_DIR/sb_ext" -type f -name "sing-box" -exec cp -f {} "$OUT_DIR/sing-box" \;

echo "[5/7] Fetching MasterHttpRelayVPN-RUST (mhrv-rs)..."
MHR_URL="$(github_api https://api.github.com/repos/therealaleph/MasterHttpRelayVPN-RUST/releases/latest 2>/dev/null | extract_json_urls | grep -iE 'linux.*(amd64|x86_64)\.(tar\.gz|tgz|zip)$' | head -1 || true)"
if [ -n "$MHR_URL" ]; then
  MHR_FILE="$TMP_DIR/$(basename "$MHR_URL")"
  download_if_missing "$MHR_URL" "$MHR_FILE"
  rm -rf "$TMP_DIR/mhr_ext" && mkdir -p "$TMP_DIR/mhr_ext"
  if [[ "$MHR_FILE" == *.tar.gz ]] || [[ "$MHR_FILE" == *.tgz ]]; then
    tar -xzf "$MHR_FILE" -C "$TMP_DIR/mhr_ext"
  elif [[ "$MHR_FILE" == *.zip ]]; then
    unzip -qo "$MHR_FILE" -d "$TMP_DIR/mhr_ext"
  else
    cp -f "$MHR_FILE" "$TMP_DIR/mhr_ext/mhrv-rs"
  fi
  find "$TMP_DIR/mhr_ext" -type f -name "mhrv-rs*" -exec cp -f {} "$OUT_DIR/mhrv-rs" \;
fi

rm -f "$OUT_DIR/dnstt-client"
if command -v go >/dev/null 2>&1; then
  echo "[6/7] Building firefox-vpn-core for Linux amd64..."
  if [ ! -d "$TMP_DIR/firefox-vpn" ]; then
    git clone --depth=1 https://github.com/armanlife/arman-vpn-client.git "$TMP_DIR/firefox-vpn"
  fi
  (cd "$TMP_DIR/firefox-vpn/core" && GOTOOLCHAIN=auto CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o "$OUT_DIR/firefox-vpn-core" ./cmd/arman-vpn-core)

  if [ ! -d "$TMP_DIR/opera-proxy" ]; then
    git clone --depth=1 https://github.com/snawoot-proxies-forks/opera-proxy.git "$TMP_DIR/opera-proxy"
  fi
  (cd "$TMP_DIR/opera-proxy" && GOTOOLCHAIN=auto CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o "$OUT_DIR/opera-proxy" .)
else
  echo "ERROR: Go toolchain is required to build firefox-vpn-core and opera-proxy." >&2
  exit 1
fi

if command -v go >/dev/null 2>&1 && [ -d "$ROOT_DIR/core-go/pnifox-core" ]; then
  echo "[6b/7] Building pnifox-core (proprietary Go engine) for Linux amd64..."
  (cd "$ROOT_DIR/core-go/pnifox-core" && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go test -tags PSIPHON_DISABLE_QUIC ./... && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -tags PSIPHON_DISABLE_QUIC -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o "$OUT_DIR/pnifox-core" ./cmd/pnifox-core)
fi

if command -v go >/dev/null 2>&1 && [ -d "$ROOT_DIR/core-go/openrung-bridge" ]; then
  echo "[6c/7] Building openrung-bridge for Linux amd64..."
  (cd "$ROOT_DIR/core-go/openrung-bridge" && go mod verify && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go test ./... && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o "$OUT_DIR/openrung-bridge" ./cmd/openrung-bridge)
fi

if command -v go >/dev/null 2>&1 && [ -d "$ROOT_DIR/core-go/proton-bridge" ]; then
  echo "[6d/7] Building proton-bridge for Linux amd64..."
  (cd "$ROOT_DIR/core-go/proton-bridge" && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go test ./... && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o "$OUT_DIR/proton-bridge" ./cmd/proton-bridge)
fi

if command -v go >/dev/null 2>&1 && [ -d "$ROOT_DIR/core-go/singbox-lantern" ]; then
  echo "[6e/7] Building pnisingbox (sing-box with OpenVPN for TunnelBear) for Linux amd64..."
  (cd "$ROOT_DIR/core-go/singbox-lantern" && CGO_ENABLED=1 GOOS=linux GOARCH=amd64 go build -tags "with_quic,with_wireguard,with_utls,with_gvisor,with_openvpn" -trimpath -buildvcs=false -ldflags "-s -w -buildid= -checklinkname=0" -o "$OUT_DIR/pnisingbox" .)
fi

if command -v go >/dev/null 2>&1 && [ -d "$ROOT_DIR/core-go/mhr-tunnel" ]; then
  echo "[6f/7] Building mhr-tunnel (Zero-CA Encrypted TCP Mux) for Linux amd64..."
  (cd "$ROOT_DIR/core-go/mhr-tunnel" && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go test ./... && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o "$OUT_DIR/mhr-tunnel" ./cmd/mhr-tunnel)
fi

echo "[7/7] Copying shared geo/scanner/MHR assets..."
APP_ASSETS="$ROOT_DIR/app/src/main/assets"
cp -rf "$APP_ASSETS"/geo/* "$ASSETS_OUT"/ 2>/dev/null || true
cp -rf "$APP_ASSETS"/scanner/* "$ASSETS_OUT"/ 2>/dev/null || true
cp -rf "$APP_ASSETS"/mhr/* "$ASSETS_OUT"/ 2>/dev/null || true
cp -rf "$APP_ASSETS"/dns/* "$ASSETS_OUT"/ 2>/dev/null || true
download_if_missing "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geoip.dat" "$ASSETS_OUT/geoip.dat"
download_if_missing "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geosite.dat" "$ASSETS_OUT/geosite.dat"

chmod +x "$OUT_DIR"/* 2>/dev/null || true
for req_bin in aether xray sing-box pnisingbox pnifox-core openrung-bridge proton-bridge firefox-vpn-core opera-proxy tor mhrv-rs mhr-tunnel; do
  if [ ! -s "$OUT_DIR/$req_bin" ]; then
    echo "ERROR: Required Linux core missing or empty: $OUT_DIR/$req_bin" >&2
    exit 1
  fi
done
echo "Linux x64 cores ready in $OUT_DIR:"
ls -lh "$OUT_DIR"
