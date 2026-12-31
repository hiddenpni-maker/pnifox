#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
ASSETS="$ROOT_DIR/app/src/main/assets"
mkdir -p "$ASSETS/geo" "$ASSETS/tor" "$ASSETS/scanner"

download_asset() {
  local dest="$1"
  local url="$2"
  local tmp="${dest}.tmp.$$"
  if curl -fsSL --retry 2 --connect-timeout 15 --max-time 120 -o "$tmp" "$url" && [ -s "$tmp" ]; then
    mv -f "$tmp" "$dest"
    return 0
  else
    rm -f "$tmp"
    if [ -s "$dest" ]; then
      echo "WARN: Failed to refresh $url; keeping existing bundled $dest." >&2
      return 0
    fi
    echo "ERROR: Failed to download $url" >&2
    return 1
  fi
}

echo "[1/3] Fetching Iran GeoIP & GeoSite databases..."
download_asset "$ASSETS/geo/geoip.dat" "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geoip.dat"
download_asset "$ASSETS/geo/geosite.dat" "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geosite.dat"

echo "[2/3] Fetching Iran Tor Moat bridges..."
response="$(curl -fsSL --retry 2 --connect-timeout 15 --max-time 45 -X POST \
  -H 'Content-Type: application/vnd.api+json' \
  -d '{"country":"ir","transports":["webtunnel","obfs4","snowflake"]}' \
  https://bridges.torproject.org/moat/circumvention/settings || true)"

if [ -n "$response" ]; then
  bridges=()
  while IFS= read -r line; do
    [ -n "$line" ] && bridges+=("$line")
  done < <(printf '%s\n' "$response" | grep -oE '"(webtunnel|obfs4|snowflake) [^"]+ [0-9A-F]{40}[^"]*"' | tr -d '"' | sort -u || true)
  if [ "${#bridges[@]}" -gt 0 ]; then
    tmp_bridges="$ASSETS/tor/bridges.json.tmp.$$"
    {
      echo '{'
      echo '  "country": "ir",'
      echo '  "bridges": ['
      for i in "${!bridges[@]}"; do
        sep=','; [ "$i" -eq $((${#bridges[@]} - 1)) ] && sep=''
        escaped="${bridges[$i]//\\/\\\\}"
        escaped="${escaped//\"/\\\"}"
        printf '    "%s"%s\n' "$escaped" "$sep"
      done
      echo '  ]'
      echo '}'
    } > "$tmp_bridges"
    mv -f "$tmp_bridges" "$ASSETS/tor/bridges.json"
    echo "Fetched ${#bridges[@]} Tor bridges."
  fi
else
  echo "WARN: Tor Moat endpoint unreachable; keeping existing bridges.json if present." >&2
fi

echo "[3/3] Refreshing CDN CIDR lists (Cloudflare / Akamai / WARP)..."
download_asset "$ASSETS/scanner/cf_v4.txt" "https://raw.githubusercontent.com/MatinSenPai/SenPaiScanner/main/internal/ipsrc/ranges_v4.txt"
download_asset "$ASSETS/scanner/akamai_v4.txt" "https://raw.githubusercontent.com/SecOps-Institute/Akamai-ASN-and-IPs-List/master/akamai_ip_cidr_blocks.lst"
download_asset "$ASSETS/scanner/warp_cidrs.txt" "https://raw.githubusercontent.com/bia-pain-bache/BPB-VPN/main/assets/scanner/warp-cidrs.txt"
