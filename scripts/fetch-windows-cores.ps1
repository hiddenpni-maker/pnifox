$ErrorActionPreference = 'Stop'

$RootDir = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$OutDir = Join-Path $RootDir "desktop\cores\windows-x64"
$AssetsOut = Join-Path $OutDir "assets"
$TmpDir = Join-Path $env:TEMP "pnifox_win_cores"

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
New-Item -ItemType Directory -Force -Path $AssetsOut | Out-Null
New-Item -ItemType Directory -Force -Path $TmpDir | Out-Null

Add-Type -AssemblyName System.IO.Compression.FileSystem

$ghHeaders = @{ 'User-Agent' = 'pnifox-build'; 'Accept' = 'application/vnd.github+json' }
if ($env:GITHUB_TOKEN) {
    $ghHeaders['Authorization'] = "Bearer $($env:GITHUB_TOKEN)"
}

function Download-IfMissing([string]$Url, [string]$Dest, [string]$ExpectedSha256 = "") {
    if (-not (Test-Path $Dest)) {
        Write-Host "Downloading $Url..."
        $tmp = "$Dest.part"
        if (Test-Path $tmp) { Remove-Item $tmp -Force }
        Invoke-WebRequest -Uri $Url -OutFile $tmp -UseBasicParsing
        if (-not (Test-Path $tmp) -or (Get-Item $tmp).Length -eq 0) {
            throw "Downloaded file is missing or empty: $Url"
        }
        Move-Item -Path $tmp -Destination $Dest -Force
    }
    if ($ExpectedSha256) {
        $want = ($ExpectedSha256 -replace '^sha256:', '').Trim().ToLowerInvariant()
        $got = (Get-FileHash -Path $Dest -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($got -ne $want) {
            Remove-Item $Dest -Force -ErrorAction SilentlyContinue
            throw "SHA-256 mismatch for ${Dest}: expected $want, got $got"
        }
    }
}

Write-Host "[1/6] Fetching CluvexStudio/Aether Windows x86_64 (aether.exe, psiphon-tunnel-core.exe, lyrebird.exe)..."
$aetherTag = "v2.5.0"
$aetherUrl = ""
$aetherSha256 = ""
try {
    $rel = Invoke-RestMethod -Uri 'https://api.github.com/repos/CluvexStudio/Aether/releases/latest' -Headers $ghHeaders
    if ($rel.tag_name) { $aetherTag = $rel.tag_name }
    $aAsset = $rel.assets | Where-Object { $_.name -eq "aether-windows-x86_64.zip" } | Select-Object -First 1
    if ($aAsset) {
        $aetherUrl = $aAsset.browser_download_url
        if ($aAsset.digest) { $aetherSha256 = [string]$aAsset.digest }
    }
} catch {}
if (-not $aetherUrl) { $aetherUrl = "https://github.com/CluvexStudio/Aether/releases/download/$aetherTag/aether-windows-x86_64.zip" }
$aetherZip = Join-Path $TmpDir "aether-windows-$aetherTag.zip"
Download-IfMissing $aetherUrl $aetherZip $aetherSha256
$aetherExt = Join-Path $TmpDir "aether_ext"
if (Test-Path $aetherExt) { Remove-Item $aetherExt -Recurse -Force }
Expand-Archive -Path $aetherZip -DestinationPath $aetherExt -Force
Copy-Item (Join-Path $aetherExt "aether.exe") (Join-Path $OutDir "aether.exe") -Force
if (Test-Path (Join-Path $aetherExt "pt\psiphon-tunnel-core.exe")) {
    Copy-Item (Join-Path $aetherExt "pt\psiphon-tunnel-core.exe") (Join-Path $OutDir "psiphon-tunnel-core.exe") -Force
}
if (Test-Path (Join-Path $aetherExt "pt\lyrebird.exe")) {
    Copy-Item (Join-Path $aetherExt "pt\lyrebird.exe") (Join-Path $OutDir "lyrebird.exe") -Force
}

Write-Host "[2/6] Fetching Tor Project Windows Expert Bundle (tor.exe)..."
$torVer = "16.0.3"
try {
    $idx = (Invoke-WebRequest -Uri "https://dist.torproject.org/torbrowser/" -UseBasicParsing -TimeoutSec 15).Content
    $vers = [regex]::Matches($idx, 'href="([0-9]+\.[0-9]+\.[0-9]+)/"') | ForEach-Object { $_.Groups[1].Value }
    if ($vers.Count -gt 0) { $torVer = ($vers | Sort-Object { [version]$_ } | Select-Object -Last 1) }
} catch {}
$torTar = Join-Path $TmpDir "tor-windows-$torVer.tar.gz"
Download-IfMissing "https://dist.torproject.org/torbrowser/$torVer/tor-expert-bundle-windows-x86_64-$torVer.tar.gz" $torTar
$torExt = Join-Path $TmpDir "tor_ext"
New-Item -ItemType Directory -Force -Path $torExt | Out-Null
& tar -xzf $torTar -C $torExt
if ($LASTEXITCODE -ne 0) { throw "Failed to extract Tor archive (exit $LASTEXITCODE)" }
Copy-Item (Join-Path $torExt "tor\tor.exe") (Join-Path $OutDir "tor.exe") -Force
if (Test-Path (Join-Path $torExt "tor\pluggable_transports\lyrebird.exe")) {
    Copy-Item (Join-Path $torExt "tor\pluggable_transports\lyrebird.exe") (Join-Path $OutDir "lyrebird.exe") -Force
}

Write-Host "[3/6] Fetching XTLS/Xray-core Windows 64-bit (xray.exe)..."
$xrayUrl = "https://github.com/XTLS/Xray-core/releases/download/v26.11.9/Xray-windows-64.zip"
$xraySha256 = ""
try {
    $xRel = Invoke-RestMethod -Uri 'https://api.github.com/repos/XTLS/Xray-core/releases/latest' -Headers $ghHeaders
    $xAsset = $xRel.assets | Where-Object { $_.name -eq "Xray-windows-64.zip" } | Select-Object -First 1
    if ($xAsset) {
        $xrayUrl = $xAsset.browser_download_url
        if ($xAsset.digest) { $xraySha256 = [string]$xAsset.digest }
    }
} catch {}
$xrayZip = Join-Path $TmpDir "xray-windows.zip"
Download-IfMissing $xrayUrl $xrayZip $xraySha256
$xrayExt = Join-Path $TmpDir "xray_ext"
Expand-Archive -Path $xrayZip -DestinationPath $xrayExt -Force
Copy-Item (Join-Path $xrayExt "xray.exe") (Join-Path $OutDir "xray.exe") -Force

Write-Host "[4/6] Fetching SagerNet/sing-box Windows amd64 + Wintun (sing-box.exe, wintun.dll)..."
$sbUrl = "https://github.com/SagerNet/sing-box/releases/download/v1.14.4/sing-box-1.14.4-windows-amd64.zip"
$sbSha256 = ""
try {
    $sbRel = Invoke-RestMethod -Uri 'https://api.github.com/repos/SagerNet/sing-box/releases/latest' -Headers $ghHeaders
    $sbAsset = $sbRel.assets | Where-Object { $_.name -match "windows-amd64\.zip$" } | Select-Object -First 1
    if ($sbAsset) {
        $sbUrl = $sbAsset.browser_download_url
        if ($sbAsset.digest) { $sbSha256 = [string]$sbAsset.digest }
    }
} catch {}
$sbZip = Join-Path $TmpDir "singbox-windows.zip"
Download-IfMissing $sbUrl $sbZip $sbSha256
$sbExt = Join-Path $TmpDir "sb_ext"
if (Test-Path $sbExt) { Remove-Item $sbExt -Recurse -Force }
Expand-Archive -Path $sbZip -DestinationPath $sbExt -Force
$sbExe = Get-ChildItem $sbExt -Recurse -Filter "sing-box.exe" | Select-Object -First 1
if (-not $sbExe) { throw "sing-box.exe not found inside $sbZip" }
Copy-Item $sbExe.FullName (Join-Path $OutDir "sing-box.exe") -Force

$wintunZip = Join-Path $TmpDir "wintun.zip"
Download-IfMissing "https://www.wintun.net/builds/wintun-0.14.1.zip" $wintunZip
$wintunExt = Join-Path $TmpDir "wintun_ext"
if (Test-Path $wintunExt) { Remove-Item $wintunExt -Recurse -Force }
Expand-Archive -Path $wintunZip -DestinationPath $wintunExt -Force
Copy-Item (Join-Path $wintunExt "wintun\bin\amd64\wintun.dll") (Join-Path $OutDir "wintun.dll") -Force

Write-Host "[5/6] Fetching MasterHttpRelayVPN-RUST (mhrv-rs.exe)..."
$mhrTag = "v1.9.38"
try {
    $mRel = Invoke-RestMethod -Uri 'https://api.github.com/repos/therealaleph/MasterHttpRelayVPN-RUST/releases/latest' -Headers $ghHeaders
    if ($mRel.tag_name) { $mhrTag = $mRel.tag_name }
} catch {}
$mhrZip = Join-Path $TmpDir "mhrv-windows-$mhrTag.zip"
Download-IfMissing "https://github.com/therealaleph/MasterHttpRelayVPN-RUST/releases/download/$mhrTag/mhrv-rs-windows-amd64.zip" $mhrZip
$mhrExt = Join-Path $TmpDir "mhrv_ext"
if (Test-Path $mhrExt) { Remove-Item $mhrExt -Recurse -Force }
Expand-Archive -Path $mhrZip -DestinationPath $mhrExt -Force
$mhrExe = Get-ChildItem $mhrExt -Recurse -Filter "mhrv-rs.exe" | Select-Object -First 1
if (-not $mhrExe) { throw "mhrv-rs.exe not found inside $mhrZip" }
Copy-Item $mhrExe.FullName (Join-Path $OutDir "mhrv-rs.exe") -Force

Remove-Item (Join-Path $OutDir "dnstt-client.exe") -Force -ErrorAction SilentlyContinue
Write-Host "[6/6] Locating Go toolchain for Windows Go cores..."
$goBin = (Get-Command go -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source -ErrorAction SilentlyContinue)
if (-not $goBin) {
    $goRoot = Join-Path $TmpDir "go"
    $goExe = Join-Path $goRoot "bin\go.exe"
    if (-not (Test-Path $goExe)) {
        $goRel = Invoke-RestMethod -Uri 'https://go.dev/dl/?mode=json' -Headers @{ 'User-Agent' = 'pnifox-build' }
        $goVer = $goRel[0].version
        $goZip = Join-Path $TmpDir "$goVer.windows-amd64.zip"
        Download-IfMissing "https://go.dev/dl/$goVer.windows-amd64.zip" $goZip
        Expand-Archive -Path $goZip -DestinationPath $TmpDir -Force
    }
    $goBin = $goExe
}


Write-Host "Building firefox-vpn-core.exe (Mozilla Fastly VPN core)..."
$ffDir = Join-Path $TmpDir "firefox-vpn"
if (-not (Test-Path $ffDir)) {
    & git clone --depth=1 https://github.com/armanlife/arman-vpn-client.git $ffDir
    if ($LASTEXITCODE -ne 0) { throw "git clone firefox-vpn failed (exit $LASTEXITCODE)" }
}
Push-Location (Join-Path $ffDir "core")
$env:GOTOOLCHAIN = "auto"
$env:CGO_ENABLED = "0"
$env:GOOS = "windows"
$env:GOARCH = "amd64"
& $goBin build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o (Join-Path $OutDir "firefox-vpn-core.exe") ./cmd/arman-vpn-core
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "firefox-vpn-core.exe build failed (exit $LASTEXITCODE)" }
Pop-Location

Write-Host "Building opera-proxy.exe (Opera VPN clean-exit Go client)..."
$operaDir = Join-Path $TmpDir "opera-proxy"
if (-not (Test-Path $operaDir)) {
    & git clone --depth=1 https://github.com/snawoot-proxies-forks/opera-proxy.git $operaDir
    if ($LASTEXITCODE -ne 0) { throw "git clone opera-proxy failed (exit $LASTEXITCODE)" }
}
Push-Location $operaDir
$env:GOTOOLCHAIN = "auto"
$env:CGO_ENABLED = "0"
$env:GOOS = "windows"
$env:GOARCH = "amd64"
& $goBin build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o (Join-Path $OutDir "opera-proxy.exe") .
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "opera-proxy.exe build failed (exit $LASTEXITCODE)" }
Pop-Location

Write-Host "Building pnifox-core.exe (pnifox-core proprietary Go engine)..."
$pnifoxCoreDir = Join-Path $RootDir "core-go\pnifox-core"
if (Test-Path $pnifoxCoreDir) {
    Push-Location $pnifoxCoreDir
    $env:CGO_ENABLED = "0"
    $env:GOOS = "windows"
    $env:GOARCH = "amd64"
    & $goBin test -tags PSIPHON_DISABLE_QUIC ./...
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "pnifox-core Go tests failed" }
    & $goBin build -tags PSIPHON_DISABLE_QUIC -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o (Join-Path $OutDir "pnifox-core.exe") ./cmd/pnifox-core
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "pnifox-core.exe build failed (exit $LASTEXITCODE)" }
    Pop-Location
}

Write-Host "Building openrung-bridge.exe (OpenRung VLESS Reality + WSS/CDN relay bridge)..."
$openRungDir = Join-Path $RootDir "core-go\openrung-bridge"
if (Test-Path $openRungDir) {
    Push-Location $openRungDir
    $env:CGO_ENABLED = "0"
    $env:GOOS = "windows"
    $env:GOARCH = "amd64"
    & $goBin mod verify
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "openrung-bridge go mod verify failed" }
    & $goBin test ./...
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "openrung-bridge Go tests failed" }
    & $goBin build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o (Join-Path $OutDir "openrung-bridge.exe") ./cmd/openrung-bridge
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "openrung-bridge.exe build failed (exit $LASTEXITCODE)" }
    Pop-Location
}

Write-Host "Building proton-bridge.exe (Proton VPN SRP + WARP-UDP WireGuard bridge)..."
$protonDir = Join-Path $RootDir "core-go\proton-bridge"
if (Test-Path $protonDir) {
    Push-Location $protonDir
    $env:CGO_ENABLED = "0"
    $env:GOOS = "windows"
    $env:GOARCH = "amd64"
    & $goBin test ./...
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "proton-bridge Go tests failed" }
    & $goBin build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o (Join-Path $OutDir "proton-bridge.exe") ./cmd/proton-bridge
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "proton-bridge.exe build failed (exit $LASTEXITCODE)" }
    Pop-Location
}

Write-Host "Building pnisingbox.exe (PNIFOX sing-box with OpenVPN for TunnelBear)..."
$pniSingboxDir = Join-Path $RootDir "core-go\singbox-lantern"
if (Test-Path $pniSingboxDir) {
    Push-Location $pniSingboxDir
    $env:CGO_ENABLED = "0"
    $env:GOOS = "windows"
    $env:GOARCH = "amd64"
    & $goBin build -tags "with_quic,with_wireguard,with_utls,with_gvisor,with_openvpn" -trimpath -buildvcs=false -ldflags "-s -w -buildid= -checklinkname=0" -o (Join-Path $OutDir "pnisingbox.exe") .
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "pnisingbox.exe build failed (exit $LASTEXITCODE)" }
    Pop-Location
}

Write-Host "Building mhr-tunnel.exe (MHR-Tunnel Zero-CA Encrypted TCP Mux)..."
$mhrTunnelDir = Join-Path $RootDir "core-go\mhr-tunnel"
if (Test-Path $mhrTunnelDir) {
    Push-Location $mhrTunnelDir
    $env:CGO_ENABLED = "0"
    $env:GOOS = "windows"
    $env:GOARCH = "amd64"
    & $goBin test ./...
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "mhr-tunnel Go tests failed" }
    & $goBin build -trimpath -buildvcs=false -ldflags "-s -w -buildid=" -o (Join-Path $OutDir "mhr-tunnel.exe") ./cmd/mhr-tunnel
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "mhr-tunnel.exe build failed (exit $LASTEXITCODE)" }
    Pop-Location
}

Write-Host "Copying shared geo, scanner, and MHR assets..."
$AppAssets = Join-Path $RootDir "app\src\main\assets"
Copy-Item (Join-Path $AppAssets "geo\*") $AssetsOut -Force -ErrorAction SilentlyContinue
Copy-Item (Join-Path $AppAssets "scanner\*") $AssetsOut -Force -ErrorAction SilentlyContinue
Copy-Item (Join-Path $AppAssets "mhr\*") $AssetsOut -Force -ErrorAction SilentlyContinue
Copy-Item (Join-Path $AppAssets "dns\*") $AssetsOut -Force -ErrorAction SilentlyContinue

# Ensure Iran GeoIP/GeoSite exist on clean CI checkouts where app/src/main/assets/geo/*.dat is gitignored
Download-IfMissing "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geoip.dat" (Join-Path $AssetsOut "geoip.dat")
Download-IfMissing "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geosite.dat" (Join-Path $AssetsOut "geosite.dat")

Write-Host "`nAll Windows x64 cores ready in $OutDir :"
foreach ($reqBin in @("aether.exe", "xray.exe", "sing-box.exe", "pnisingbox.exe", "wintun.dll", "pnifox-core.exe", "openrung-bridge.exe", "proton-bridge.exe", "firefox-vpn-core.exe", "opera-proxy.exe", "mhrv-rs.exe", "mhr-tunnel.exe")) {
    $p = Join-Path $OutDir $reqBin
    if (-not (Test-Path $p) -or (Get-Item $p).Length -eq 0) {
        throw "Required Windows core missing or empty: $p"
    }
}
Get-ChildItem $OutDir -File | Select-Object Name, Length | Format-Table -AutoSize
