param(
    [string]$Port = "",
    [string]$MergedBin = "",
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"

$root = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$sketchDir = Join-Path $root "firmware\jimu_obd"
$buildDir = Join-Path $root "build"
$toolsDir = Join-Path $root ".tools"

# Auto-detect ESP32-S3 native USB port (VID_303A) if not specified
if (-not $Port) {
    $dev = Get-CimInstance Win32_PnPEntity | Where-Object {
        $_.DeviceID -match 'VID_303A' -and $_.Name -match '\((COM\d+)\)'
    } | Select-Object -First 1
    if ($dev -and $dev.Name -match '\((COM\d+)\)') {
        $Port = $Matches[1]
        Write-Host "[Flash] Auto-detected ESP32-S3 on $Port ($($dev.Name))"
    } else {
        throw "Could not auto-detect ESP32-S3 (VID_303A). Pass -Port COM5 explicitly."
    }
}

# Mode A: Flash a pre-built single-file .merged.bin directly at 0x0 (no build needed on home PC!)
if ($MergedBin) {
    $binPath = (Resolve-Path $MergedBin).Path
    $esptool = Get-ChildItem -Path "$env:LOCALAPPDATA\Arduino15\packages\esp32\tools\esptool_py" -Filter "esptool.exe" -Recurse -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
    if (-not $esptool) {
        $cmd = Get-Command esptool -ErrorAction SilentlyContinue
        if ($cmd) { $esptool = $cmd.Source }
    }
    if (-not $esptool) { throw "esptool.exe not found under Arduino15\packages\esp32\tools\esptool_py" }

    Write-Host "[Flash] Flashing merged image $binPath -> $Port @ 0x0 ..."
    & $esptool --chip esp32s3 --port $Port --baud 921600 --before default-reset --after hard-reset write-flash -z --flash-mode dio --flash-freq 80m --flash-size 16MB 0x0 $binPath
    if ($LASTEXITCODE -ne 0) {
        throw "esptool upload failed! Hold BOOT -> tap RST -> release BOOT, then retry."
    }
    Write-Host "[OK] Merged USB flash complete! From now on, update wirelessly via Wi-Fi OTA or BLE OTA v2."
    exit 0
}

# Mode B: Standard build + flash full golden 5-part merged image (populates BOTH app0@0x10000 and factory@0x610000!)
if (-not $SkipBuild) {
    & (Join-Path $PSScriptRoot "build.ps1")
}

$distDir = Join-Path $root "dist"
$latestMerged = Get-ChildItem -Path $distDir -Filter "jimu-obd-v*.merged.bin" -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
$esptool = Get-ChildItem -Path "$env:LOCALAPPDATA\Arduino15\packages\esp32\tools\esptool_py" -Filter "esptool.exe" -Recurse -ErrorAction SilentlyContinue |
    Select-Object -First 1 -ExpandProperty FullName
if (-not $esptool) {
    $cmd = Get-Command esptool -ErrorAction SilentlyContinue
    if ($cmd) { $esptool = $cmd.Source }
}

if ($latestMerged -and $esptool) {
    Write-Host "[Flash] Uploading golden 5-part image ($($latestMerged.Name): app0@0x10000 + factory@0x610000) to $Port ..."
    & $esptool --chip esp32s3 --port $Port --baud 921600 --before default-reset --after hard-reset write-flash -z --flash-mode dio --flash-freq 80m --flash-size 16MB 0x0 $latestMerged.FullName
    if ($LASTEXITCODE -ne 0) {
        throw "esptool upload failed! Hold BOOT -> tap RST -> release BOOT, then retry."
    }
    Write-Host "[OK] Initial USB flash complete (app0 + read-only golden factory slot both populated)!"
    exit 0
}

$cliCandidates = @(
    (Join-Path $toolsDir "arduino-cli.exe"),
    "$env:LOCALAPPDATA\Programs\Arduino IDE\resources\app\lib\backend\resources\arduino-cli.exe",
    "C:\Program Files\Arduino IDE\resources\app\lib\backend\resources\arduino-cli.exe"
)
$cli = $null
foreach ($c in $cliCandidates) { if (Test-Path $c) { $cli = $c; break } }
if (-not $cli) { $cli = (Get-Command arduino-cli).Source }

$cfgCandidates = @(
    (Join-Path $toolsDir "arduino-cli.yaml"),
    "$env:USERPROFILE\.arduinoIDE\arduino-cli.yaml"
)
$cfgArg = @()
foreach ($cfg in $cfgCandidates) { if (Test-Path $cfg) { $cfgArg = @("--config-file", $cfg); break } }

$fqbn = "esp32:esp32:esp32s3:CDCOnBoot=cdc,FlashSize=16M,PSRAM=opi,PartitionScheme=custom,UploadSpeed=921600"
Write-Host "[Flash] Uploading image + custom partition table to $Port (factory slot will auto-clone on first boot)..."
& $cli @cfgArg upload -p $Port --fqbn $fqbn --input-dir $buildDir $sketchDir
if ($LASTEXITCODE -ne 0) {
    throw "USB upload failed! Hold BOOT -> tap RST -> release BOOT, then retry."
}

Write-Host "[OK] Initial USB flash complete! From now on, update wirelessly via Wi-Fi OTA or BLE OTA v2."
