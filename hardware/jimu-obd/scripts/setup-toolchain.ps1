param(
    [string]$CoreVersion = "3.3.10-cn"
)

$ErrorActionPreference = "Stop"

$root = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$toolsDir = Join-Path $root ".tools"
New-Item -ItemType Directory -Force -Path $toolsDir | Out-Null

# 1. Locate or download portable arduino-cli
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
    $zipPath = Join-Path $toolsDir "arduino-cli.zip"
    $url = "https://downloads.arduino.cc/arduino-cli/arduino-cli_latest_Windows_64bit.zip"
    Write-Host "[Setup] Downloading portable arduino-cli from $url ..."
    curl.exe -L --fail --retry 3 -o $zipPath $url
    if ($LASTEXITCODE -ne 0) { throw "Failed to download arduino-cli" }
    Expand-Archive -Path $zipPath -DestinationPath $toolsDir -Force
    Remove-Item $zipPath -Force -ErrorAction SilentlyContinue
    $cli = Join-Path $toolsDir "arduino-cli.exe"
}
Write-Host "[Setup] Using arduino-cli: $cli"

# 2. Write local config using domestic mirror (jihulab) and shared Arduino15 data dir
$cfgPath = Join-Path $toolsDir "arduino-cli.yaml"
$dataDir = Join-Path $env:LOCALAPPDATA "Arduino15"
$userDir = Join-Path $env:USERPROFILE "Documents\Arduino"
$yaml = @"
board_manager:
  additional_urls:
    - https://jihulab.com/esp-mirror/espressif/arduino-esp32/-/raw/gh-pages/package_esp32_index_cn.json
directories:
  data: $dataDir
  user: $userDir
"@
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText($cfgPath, $yaml, $utf8NoBom)

# 3. Check if esp32 core is already installed
$installed = & $cli --config-file $cfgPath core list 2>&1 | Out-String
if ($installed -match "esp32:esp32\s+3\.") {
    Write-Host "[Setup] esp32:esp32 3.x core already installed."
    Write-Host $installed.Trim()
    exit 0
}

Write-Host "[Setup] Updating core index..."
& $cli --config-file $cfgPath core update-index
if ($LASTEXITCODE -ne 0) { throw "core update-index failed" }

Write-Host "[Setup] Installing esp32:esp32@$CoreVersion (via dl.espressif.cn)..."
& $cli --config-file $cfgPath core install "esp32:esp32@$CoreVersion"
if ($LASTEXITCODE -ne 0) { throw "core install failed" }

Write-Host "[Setup] Toolchain ready!"
