param(
    [Alias("Notes")]
    [string]$WhatsNew = "JimuOBD firmware build",
    [string]$CdnBase = "https://ihu-ota.uestcit.com/",
    [string]$BaseUrl = ""
)

$ErrorActionPreference = "Stop"

$root = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$sketchDir = Join-Path $root "firmware\jimu_obd"
$buildDir = Join-Path $root "build"
$distDir = Join-Path $root "dist"
$toolsDir = Join-Path $root ".tools"

# 1. Regenerate embedded gzipped Web UI header
& (Join-Path $PSScriptRoot "gen-webui-header.ps1")

# 2. Locate arduino-cli & config
$cliCandidates = @(
    (Join-Path $toolsDir "arduino-cli.exe"),
    "$env:LOCALAPPDATA\Programs\Arduino IDE\resources\app\lib\backend\resources\arduino-cli.exe",
    "C:\Program Files\Arduino IDE\resources\app\lib\backend\resources\arduino-cli.exe"
)
$cli = $null
foreach ($c in $cliCandidates) {
    if (Test-Path $c) { $cli = $c; break }
}
if (-not $cli) {
    $inPath = Get-Command arduino-cli -ErrorAction SilentlyContinue
    if ($inPath) { $cli = $inPath.Source }
}
if (-not $cli) {
    throw "arduino-cli not found! Run .\scripts\setup-toolchain.ps1 first."
}

$cfgCandidates = @(
    (Join-Path $toolsDir "arduino-cli.yaml"),
    "$env:USERPROFILE\.arduinoIDE\arduino-cli.yaml"
)
$cfgArg = @()
foreach ($cfg in $cfgCandidates) {
    if (Test-Path $cfg) { $cfgArg = @("--config-file", $cfg); break }
}

# 3. Parse version & versionCode from version.h
$verText = Get-Content (Join-Path $sketchDir "version.h") -Raw
$ver = "1.0.0"
$verCode = 10000
if ($verText -match 'JIMU_FW_VERSION\s+"([^"]+)"') { $ver = $Matches[1] }
if ($verText -match 'JIMU_FW_VERSION_CODE\s+(\d+)') { $verCode = [int]$Matches[1] }

# 4. Compile for ESP32-S3 DevKitC-1 N16R8 (16MB Flash, OPI PSRAM, Custom 16MB Dual-OTA partitions)
New-Item -ItemType Directory -Force -Path $buildDir | Out-Null
New-Item -ItemType Directory -Force -Path $distDir | Out-Null

$fqbn = "esp32:esp32:esp32s3:CDCOnBoot=cdc,FlashSize=16M,PSRAM=opi,PartitionScheme=custom,UploadSpeed=921600"
Write-Host "[Build] Compiling JimuOBD v$ver (vc=$verCode) ..."
Write-Host "[Build] FQBN: $fqbn"

& $cli @cfgArg compile --warnings more --fqbn $fqbn --output-dir $buildDir $sketchDir
if ($LASTEXITCODE -ne 0) { throw "Compilation failed (exit $LASTEXITCODE)" }

# 5. Export OTA .bin + manifest.json with SHA-256
$appBinSrc = Join-Path $buildDir "jimu_obd.ino.bin"
if (-not (Test-Path $appBinSrc)) { throw "Missing compiled app binary: $appBinSrc" }

$binName = "jimu-obd-v$ver.bin"
$appBinDst = Join-Path $distDir $binName
Copy-Item -Force $appBinSrc $appBinDst

# Build complete 5-part factory merged image (0x0 bootloader, 0x8000 partitions, 0xE000 boot_app0, 0x10000 app0, 0x610000 golden factory)
$mergedDst = Join-Path $distDir "jimu-obd-v$ver.merged.bin"
$esptool = Get-ChildItem -Path "$env:LOCALAPPDATA\Arduino15\packages\esp32\tools\esptool_py" -Filter "esptool.exe" -Recurse -ErrorAction SilentlyContinue |
    Select-Object -First 1 -ExpandProperty FullName
$bootApp0 = Get-ChildItem -Path "$env:LOCALAPPDATA\Arduino15\packages\esp32\hardware\esp32" -Filter "boot_app0.bin" -Recurse -ErrorAction SilentlyContinue |
    Select-Object -First 1 -ExpandProperty FullName
$bootBin = Join-Path $buildDir "jimu_obd.ino.bootloader.bin"
$partBin = Join-Path $buildDir "jimu_obd.ino.partitions.bin"

if ($esptool -and $bootApp0 -and (Test-Path $bootBin) -and (Test-Path $partBin)) {
    Write-Host "[Build] Merging golden 5-part factory image (app0@0x10000 + factory@0x610000)..."
    & $esptool --chip esp32s3 merge-bin -o $mergedDst --flash-mode dio --flash-freq 80m --flash-size 16MB `
        0x0 $bootBin 0x8000 $partBin 0xE000 $bootApp0 0x10000 $appBinSrc 0x610000 $appBinSrc
    if ($LASTEXITCODE -ne 0) { throw "esptool merge-bin failed (exit $LASTEXITCODE)" }
} else {
    $mergedSrc = Join-Path $buildDir "jimu_obd.ino.merged.bin"
    if (Test-Path $mergedSrc) { Copy-Item -Force $mergedSrc $mergedDst }
}

$hash = (Get-FileHash -Path $appBinDst -Algorithm SHA256).Hash.ToLower()
$md5 = (Get-FileHash -Path $appBinDst -Algorithm MD5).Hash.ToLower()
$size = (Get-Item $appBinDst).Length

# Shanghai timestamp matching jimu-desktop-website/server/src/oss.js buildOtaObjectName()
$tz = [System.TimeZoneInfo]::FindSystemTimeZoneById("China Standard Time")
$shNow = [System.TimeZoneInfo]::ConvertTimeFromUtc([DateTime]::UtcNow, $tz)
$ossDate = $shNow.ToString("yyyyMMdd")
$ossTime = $shNow.ToString("HHmmss")
$ossPrefix = "ihu-ota/$ossDate/$ossTime"
$ossObjBin = "$ossPrefix/$binName"
$cdnRoot = $CdnBase.TrimEnd('/')
$binUrl = if ($BaseUrl) { ($BaseUrl.TrimEnd('/') + "/" + $binName) } else { "$cdnRoot/$ossObjBin" }

# 6. Build self-describing compressed .jota package for fast BLE OTA v2 (~35% smaller)
Add-Type -TypeDefinition @"
using System;
using System.IO;
using System.IO.Compression;
using System.Security.Cryptography;

public static class JimuOtaPacker {
    public static int PackJota(string rawBinPath, string jotaOutPath) {
        byte[] raw = File.ReadAllBytes(rawBinPath);
        byte[] sha;
        using (var s = SHA256.Create()) { sha = s.ComputeHash(raw); }

        // RFC 1950 zlib stream: 0x78 0x9C + raw deflate + big-endian Adler-32
        byte[] deflated;
        using (var ms = new MemoryStream()) {
            using (var ds = new DeflateStream(ms, CompressionLevel.Optimal, true)) {
                ds.Write(raw, 0, raw.Length);
            }
            deflated = ms.ToArray();
        }
        uint s1 = 1, s2 = 0;
        for (int i = 0; i < raw.Length; i++) {
            s1 = (s1 + raw[i]) % 65521u;
            s2 = (s2 + s1) % 65521u;
        }
        uint adler = (s2 << 16) | s1;

        uint zlibLen = (uint)(2 + deflated.Length + 4);
        using (var fs = new FileStream(jotaOutPath, FileMode.Create, FileAccess.Write))
        using (var bw = new BinaryWriter(fs)) {
            // 48-byte JOT1 header
            bw.Write((byte)'J'); bw.Write((byte)'O'); bw.Write((byte)'T'); bw.Write((byte)'1');
            bw.Write((uint)1);                 // flags: bit0 = zlib compressed
            bw.Write((uint)raw.Length);        // rawSize (uncompressed .bin)
            bw.Write((uint)zlibLen);           // payloadSize (RFC 1950 zlib stream)
            bw.Write(sha);                     // 32-byte raw SHA-256

            // RFC 1950 zlib payload
            bw.Write((byte)0x78);
            bw.Write((byte)0x9C);
            bw.Write(deflated);
            bw.Write((byte)((adler >> 24) & 0xFF));
            bw.Write((byte)((adler >> 16) & 0xFF));
            bw.Write((byte)((adler >> 8) & 0xFF));
            bw.Write((byte)(adler & 0xFF));
        }
        return (int)(48 + zlibLen);
    }
}
"@ -Language CSharp

$jotaName = "jimu-obd-v$ver.jota"
$jotaDst = Join-Path $distDir $jotaName
$jotaSize = [JimuOtaPacker]::PackJota($appBinDst, $jotaDst)
$jotaHash = (Get-FileHash -Path $jotaDst -Algorithm SHA256).Hash.ToLower()
$jotaMd5 = (Get-FileHash -Path $jotaDst -Algorithm MD5).Hash.ToLower()
$ossObjJota = "$ossPrefix/$jotaName"
$jotaUrl = if ($BaseUrl) { ($BaseUrl.TrimEnd('/') + "/" + $jotaName) } else { "$cdnRoot/$ossObjJota" }
$savedPct = [Math]::Round(100.0 * (1.0 - ($jotaSize / $size)), 1)

$manifest = [ordered]@{
    packageName   = "com.uestcit.jimu.obd"
    version       = $ver
    versionName   = $ver
    versionCode   = $verCode
    minProtocol   = 2
    checkUrl      = "https://jimu.uestcit.com/api/ota/obd/latest.json"
    cdnBase       = "$cdnRoot/"
    ossObjectJota = $ossObjJota
    ossObjectBin  = $ossObjBin
    jotaUrl       = $jotaUrl
    jotaSha256    = $jotaHash
    jotaMd5       = $jotaMd5
    jotaSize      = $jotaSize
    url           = $binUrl
    sha256        = $hash
    md5           = $md5
    size          = $size
    buildDate     = $shNow.ToString("yyyy-MM-dd HH:mm:ss")
    whatsNew      = $WhatsNew
    notes         = $WhatsNew
}
$manifestPath = Join-Path $distDir "manifest.json"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText($manifestPath, ($manifest | ConvertTo-Json -Depth 4), $utf8NoBom)

Write-Host ""
Write-Host "=================================================="
Write-Host "[OK] Build succeeded: JimuOBD v$ver (vc=$verCode)"
Write-Host "     Wi-Fi Binary (.bin)  : $appBinDst ($size bytes / $([Math]::Round($size/1024,1)) KB)"
Write-Host "     BLE/OTA Pack (.jota) : $jotaDst ($jotaSize bytes / $([Math]::Round($jotaSize/1024,1)) KB, -$savedPct%)"
Write-Host "     Raw SHA-256 / MD5    : $hash / $md5"
Write-Host "     OSS Object (.jota)   : $ossObjJota"
Write-Host "     OSS Object (.bin)    : $ossObjBin"
Write-Host "     Server Check URL     : https://jimu.uestcit.com/api/ota/obd/latest.json"
Write-Host "     Manifest             : $manifestPath"
Write-Host "=================================================="
