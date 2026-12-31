#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Set ANDROID_HOME to Android SDK}}"
NDK="${ANDROID_NDK_HOME:-$(ls -d "$SDK"/ndk/* | sort -V | tail -1)}"
HOST=$(ls "$NDK/toolchains/llvm/prebuilt" | head -1)
BIN="$NDK/toolchains/llvm/prebuilt/$HOST/bin"
EXT=""; [[ "$HOST" == windows* ]] && EXT=".cmd"
JNI_OUT="$ROOT_DIR/app/src/main/jniLibs"
export CGO_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 ${CGO_LDFLAGS:-}"

# Remove any legacy pni-core.aar so ca.psiphon.aar has exclusive ownership of go.Seq + libgojni.so
rm -f "$ROOT_DIR/app/libs/pni-core.aar" "$ROOT_DIR/app/libs/pni-core-sources.jar"

echo "[1/6] Building libxray.so (Xray + SNI Spoof standalone binary)..."
cd "$ROOT_DIR/core-go/xray-scanner"
go mod verify
go test -tags PSIPHON_DISABLE_QUIC ./...

build_xray() {
  local abi="$1" goarch="$2" clang_target="$3" goarm="${4:-}"
  mkdir -p "$JNI_OUT/$abi"
  echo "  -> libxray.so for $abi"
  CGO_ENABLED=1 GOOS=android GOARCH="$goarch" GOARM="$goarm" CC="$BIN/${clang_target}24-clang$EXT" \
    go build -trimpath -buildvcs=false -ldflags "-s -w -buildid= -checklinkname=0" \
    -o "$JNI_OUT/$abi/libxray.so" ./cmd/pnixray
}

build_xray arm64-v8a arm64 aarch64-linux-android
build_xray armeabi-v7a arm armv7a-linux-androideabi 7
build_xray x86_64 amd64 x86_64-linux-android

echo "[2/6] Building libpnisingbox.so (Lantern sing-box-minimal + outline-sdk)..."
cd "$ROOT_DIR/core-go/singbox-lantern"
go mod verify

build_sb() {
  local abi="$1" goarch="$2" clang_target="$3" goarm="${4:-}"
  mkdir -p "$JNI_OUT/$abi"
  echo "  -> sing-box + outline for $abi"
  CGO_ENABLED=1 GOOS=android GOARCH="$goarch" GOARM="$goarm" CC="$BIN/${clang_target}24-clang$EXT" \
    go build -tags "with_quic,with_wireguard,with_utls,with_gvisor,with_openvpn" \
    -trimpath -buildvcs=false -ldflags "-s -w -buildid= -checklinkname=0" \
    -o "$JNI_OUT/$abi/libpnisingbox.so" .
}

build_sb arm64-v8a arm64 aarch64-linux-android
build_sb armeabi-v7a arm armv7a-linux-androideabi 7
build_sb x86_64 amd64 x86_64-linux-android

echo "[3/6] Building libpnifoxcore.so (pnifox-core proprietary Go engine)..."
cd "$ROOT_DIR/core-go/pnifox-core"
go test -tags PSIPHON_DISABLE_QUIC ./...

build_pnifox_core() {
  local abi="$1" goarch="$2" clang_target="$3" goarm="${4:-}"
  mkdir -p "$JNI_OUT/$abi"
  echo "  -> libpnifoxcore.so for $abi"
  CGO_ENABLED=1 GOOS=android GOARCH="$goarch" GOARM="$goarm" CC="$BIN/${clang_target}24-clang$EXT"     go build -tags PSIPHON_DISABLE_QUIC -trimpath -buildvcs=false -ldflags "-s -w -buildid= -checklinkname=0" -o "$JNI_OUT/$abi/libpnifoxcore.so" ./cmd/pnifox-core
}

build_pnifox_core arm64-v8a arm64 aarch64-linux-android
build_pnifox_core armeabi-v7a arm armv7a-linux-androideabi 7
build_pnifox_core x86_64 amd64 x86_64-linux-android

echo "[4/6] Building libopenrung.so (OpenRung Bridge for Xray)..."
cd "$ROOT_DIR/core-go/openrung-bridge"
go mod verify
go test ./...

build_openrung() {
  local abi="$1" goarch="$2" clang_target="$3" goarm="${4:-}"
  mkdir -p "$JNI_OUT/$abi"
  echo "  -> libopenrung.so for $abi"
  CGO_ENABLED=1 GOOS=android GOARCH="$goarch" GOARM="$goarm" CC="$BIN/${clang_target}24-clang$EXT" \
    go build -trimpath -buildvcs=false -ldflags "-s -w -buildid= -checklinkname=0" \
    -o "$JNI_OUT/$abi/libopenrung.so" ./cmd/openrung-bridge
}

build_openrung arm64-v8a arm64 aarch64-linux-android
build_openrung armeabi-v7a arm armv7a-linux-androideabi 7
build_openrung x86_64 amd64 x86_64-linux-android

echo "[5/6] Building libprotonbridge.so (Proton VPN SRP + WARP-UDP WG Bridge)..."
cd "$ROOT_DIR/core-go/proton-bridge"
go test ./...

build_proton() {
  local abi="$1" goarch="$2" clang_target="$3" goarm="${4:-}"
  mkdir -p "$JNI_OUT/$abi"
  echo "  -> libprotonbridge.so for $abi"
  CGO_ENABLED=1 GOOS=android GOARCH="$goarch" GOARM="$goarm" CC="$BIN/${clang_target}24-clang$EXT" \
    go build -trimpath -buildvcs=false -ldflags "-s -w -buildid= -checklinkname=0" \
    -o "$JNI_OUT/$abi/libprotonbridge.so" ./cmd/proton-bridge
}

build_proton arm64-v8a arm64 aarch64-linux-android
build_proton armeabi-v7a arm armv7a-linux-androideabi 7
build_proton x86_64 amd64 x86_64-linux-android

echo "[6/6] Building libmhrtunnel.so (MHR-Tunnel Zero-CA Encrypted TCP Mux)..."
cd "$ROOT_DIR/core-go/mhr-tunnel"
go test ./...

build_mhr_tunnel() {
  local abi="$1" goarch="$2" clang_target="$3" goarm="${4:-}"
  mkdir -p "$JNI_OUT/$abi"
  echo "  -> libmhrtunnel.so for $abi"
  CGO_ENABLED=1 GOOS=android GOARCH="$goarch" GOARM="$goarm" CC="$BIN/${clang_target}24-clang$EXT" \
    go build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" \
    -o "$JNI_OUT/$abi/libmhrtunnel.so" ./cmd/mhr-tunnel
}

build_mhr_tunnel arm64-v8a arm64 aarch64-linux-android
build_mhr_tunnel armeabi-v7a arm armv7a-linux-androideabi 7
build_mhr_tunnel x86_64 amd64 x86_64-linux-android

echo "Done building Go cores!"
for abi in arm64-v8a armeabi-v7a x86_64; do
  if [ ! -s "$JNI_OUT/$abi/libaether.so" ]; then
    echo "WARN: Prebuilt $JNI_OUT/$abi/libaether.so is missing (Aether Rust core must be bundled separately)." >&2
  fi
done
ls -lh "$JNI_OUT"/*/libxray.so "$JNI_OUT"/*/libpnisingbox.so "$JNI_OUT"/*/libpnifoxcore.so "$JNI_OUT"/*/libopenrung.so "$JNI_OUT"/*/libprotonbridge.so "$JNI_OUT"/*/libmhrtunnel.so
