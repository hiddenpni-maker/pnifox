$ErrorActionPreference = "Stop"

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
Set-Location $repoRoot

$desktopGradle = Get-Content (Join-Path $repoRoot "desktop\build.gradle.kts") -Raw
if ($desktopGradle -match 'packageVersion\s*=\s*"([^"]+)"') {
    $appVersion = $Matches[1].Trim()
} else {
    throw "Could not read packageVersion from desktop/build.gradle.kts"
}
Write-Host "Packaging pnifox Windows release v$appVersion ..."

$appDir = Join-Path $repoRoot "desktop\build\compose\binaries\main-release\app\pnifox"
$appExe = Join-Path $appDir "pnifox.exe"
if (-not (Test-Path $appExe)) {
    throw "Missing packaged executable at $appExe. Run :desktop:createReleaseDistributable first."
}
# jpackage marks the generated launcher ReadOnly; clear ReadOnly so mt.exe can update RT_MANIFEST cleanly
(Get-Item $appExe).IsReadOnly = $false

# 1. Embed requireAdministrator UAC manifest into pnifox.exe so it always runs elevated
$mtCandidates = @()
$mtCmd = Get-Command "mt.exe" -ErrorAction SilentlyContinue
if ($mtCmd) { $mtCandidates += $mtCmd.Source }
$mtCandidates += Get-ChildItem "C:\Program Files (x86)\Windows Kits\*\bin\*\x64\mt.exe" -ErrorAction SilentlyContinue |
    Sort-Object FullName -Descending |
    Select-Object -ExpandProperty FullName
$mtExe = $mtCandidates | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
if (-not $mtExe) {
    throw "Windows SDK mt.exe not found; required to embed Administrator UAC manifest into pnifox.exe."
}

$resolvedManifest = Join-Path $env:TEMP "pnifox-resolved-admin.manifest"
if (Test-Path $resolvedManifest) { Remove-Item $resolvedManifest -Force }

$writeFallbackManifest = {
    $manifestTemplate = Get-Content (Join-Path $PSScriptRoot "pnifox-admin.manifest") -Raw
    $baseVer = ($appVersion -split '-', 2)[0]
    $parts = @(($baseVer -replace '[^0-9.]', '').Split('.', [System.StringSplitOptions]::RemoveEmptyEntries))
    while ($parts.Count -lt 4) { $parts += "0" }
    $asmVer = ($parts[0..3] -join '.')
    $manifestContent = [Regex]::Replace($manifestTemplate, 'version="\d+\.\d+\.\d+\.\d+"', "version=`"$asmVer`"", 1)
    [System.IO.File]::WriteAllText($resolvedManifest, $manifestContent, [System.Text.UTF8Encoding]::new($false))
}

Write-Host "Extracting existing manifest from $appExe using $mtExe ..."
& $mtExe -nologo -inputresource:"$appExe;#1" -out:"$resolvedManifest" 2>$null
if ($LASTEXITCODE -eq 0 -and (Test-Path $resolvedManifest)) {
    $xmlText = [System.IO.File]::ReadAllText($resolvedManifest, [System.Text.Encoding]::UTF8)
    if ($xmlText -match 'level\s*=\s*"[^"]+"') {
        $xmlText = [Regex]::Replace($xmlText, 'level\s*=\s*"[^"]+"', 'level="requireAdministrator"')
        [System.IO.File]::WriteAllText($resolvedManifest, $xmlText, [System.Text.UTF8Encoding]::new($false))
    } else {
        & $writeFallbackManifest
    }
} else {
    & $writeFallbackManifest
}

& $mtExe -nologo -manifest "$resolvedManifest" -outputresource:"$appExe;#1"
if ($LASTEXITCODE -ne 0) {
    throw "mt.exe failed embedding manifest with exit code $LASTEXITCODE"
}

$verifyManifest = Join-Path $env:TEMP "pnifox-verify-admin.manifest"
if (Test-Path $verifyManifest) { Remove-Item $verifyManifest -Force }
& $mtExe -nologo -inputresource:"$appExe;#1" -out:"$verifyManifest"
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $verifyManifest)) {
    throw "mt.exe failed extracting verification manifest (exit code $LASTEXITCODE)"
}
$verifiedXml = [System.IO.File]::ReadAllText($verifyManifest, [System.Text.Encoding]::UTF8)
if ($verifiedXml -notmatch 'level\s*=\s*"requireAdministrator"') {
    throw "Verification failed: requireAdministrator not present in pnifox.exe manifest!"
}
Write-Host "Verified embedded requireAdministrator UAC manifest on pnifox.exe."

# 2. Prepare release-windows output folder & portable zip (with Admin-enabled pnifox.exe)
$outReleaseDir = Join-Path $repoRoot "release-windows"
New-Item -ItemType Directory -Force -Path $outReleaseDir | Out-Null
$portableZip = Join-Path $outReleaseDir "pnifox-v$appVersion-windows-10-11-x64-portable.zip"
if (Test-Path $portableZip) { Remove-Item $portableZip -Force }
$sevenZip = Get-Command "7z.exe" -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source -ErrorAction SilentlyContinue
if (-not $sevenZip -and (Test-Path "C:\Program Files\7-Zip\7z.exe")) { $sevenZip = "C:\Program Files\7-Zip\7z.exe" }
if ($sevenZip) {
    Write-Host "Compressing portable zip with 7-Zip (-mx=9)..."
    & $sevenZip a -tzip -mx=9 -mmt=on "$portableZip" "$appDir" | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "7-Zip failed creating portable zip (exit code $LASTEXITCODE)"
    }
} else {
    Compress-Archive -Path $appDir -DestinationPath $portableZip -CompressionLevel Optimal -Force
}

# 3. Compile custom Cyber-Fox Inno Setup installer with Launch button alongside Finish
$isccCandidates = @(
    (Get-Command "ISCC.exe" -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source -ErrorAction SilentlyContinue),
    "C:\Program Files (x86)\Inno Setup 6\ISCC.exe",
    "C:\Program Files\Inno Setup 6\ISCC.exe"
)
$isccExe = $isccCandidates | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
if (-not $isccExe) {
    throw "Inno Setup 6 ISCC.exe not found."
}

$isccVerStr = (Get-Item $isccExe).VersionInfo.ProductVersion
$arch64Flag = if ($isccVerStr -match '^(\d+)\.(\d+)' -and ([int]$Matches[1] -gt 6 -or ([int]$Matches[1] -eq 6 -and [int]$Matches[2] -ge 3))) {
    "x64compatible"
} else {
    "x64"
}
Write-Host "Compiling installer with ISCC v$isccVerStr (Arch64=$arch64Flag)..."

$issOutDir = Join-Path $repoRoot "desktop\build\compose\binaries\main-release\exe"
New-Item -ItemType Directory -Force -Path $issOutDir | Out-Null
& $isccExe "/DMyAppVersion=$appVersion" "/DMySourceDir=$appDir" "/DMyOutputDir=$issOutDir" "/DArch64=$arch64Flag" (Join-Path $PSScriptRoot "pnifox-setup.iss")
if ($LASTEXITCODE -ne 0) {
    throw "ISCC compilation failed with exit code $LASTEXITCODE"
}

$builtSetup = Join-Path $issOutDir "pnifox-v$appVersion-windows-10-11-x64-setup.exe"
if (-not (Test-Path $builtSetup)) {
    throw "Expected Inno Setup output not found: $builtSetup"
}
$finalSetup = Join-Path $outReleaseDir "pnifox-v$appVersion-windows-10-11-x64-setup.exe"
Copy-Item $builtSetup $finalSetup -Force

# 4. Generate SHA256SUMS-pnifox-v<ver>-windows.txt
Get-FileHash $finalSetup, $portableZip -Algorithm SHA256 | ForEach-Object {
    "$($_.Hash.ToLowerInvariant())  $([System.IO.Path]::GetFileName($_.Path))"
} | Set-Content -Path (Join-Path $outReleaseDir "SHA256SUMS-pnifox-v$appVersion-windows.txt") -Encoding ASCII

Get-ChildItem $outReleaseDir | Format-Table Name, Length -AutoSize
