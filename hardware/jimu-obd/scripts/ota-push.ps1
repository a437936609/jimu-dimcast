param(
    [string]$Target = "192.168.4.1",
    [string]$Pin = "753050",
    [string]$Bin = ""
)

$ErrorActionPreference = "Stop"

$root = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$distDir = Join-Path $root "dist"

if (-not $Bin) {
    $latest = Get-ChildItem -Path $distDir -Filter "jimu-obd-v*.jota" -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (-not $latest) {
        $latest = Get-ChildItem -Path $distDir -Filter "jimu-obd-v*.bin" -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -notmatch '\.merged\.bin$' } |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1
    }
    if (-not $latest) { throw "No compiled .jota/.bin in $distDir. Run .\scripts\build.ps1 first." }
    $Bin = $latest.FullName
}

$binPath = (Resolve-Path $Bin).Path
$bytes = [System.IO.File]::ReadAllBytes($binPath)

$mode = "raw"
$rawSize = $bytes.Length
$payloadSize = $bytes.Length
$uploadPath = $binPath
$tmpFile = $null

if ($bytes.Length -gt 48 -and $bytes[0] -eq 0x4A -and $bytes[1] -eq 0x4F -and $bytes[2] -eq 0x54 -and $bytes[3] -eq 0x31) {
    $flags = [System.BitConverter]::ToUInt32($bytes, 4)
    $rawSize = [System.BitConverter]::ToUInt32($bytes, 8)
    $payloadSize = [System.BitConverter]::ToUInt32($bytes, 12)
    if (48 + $payloadSize -ne $bytes.Length) { throw "Corrupted .jota header" }
    $sha = ([System.BitConverter]::ToString($bytes, 16, 32) -replace '-', '').ToLower()
    $mode = if (($flags -band 1) -ne 0) { "zlib" } else { "raw" }
    $tmpFile = [System.IO.Path]::GetTempFileName()
    $payload = New-Object byte[] $payloadSize
    [System.Array]::Copy($bytes, 48, $payload, 0, $payloadSize)
    [System.IO.File]::WriteAllBytes($tmpFile, $payload)
    $uploadPath = $tmpFile
} else {
    $sha = (Get-FileHash -Path $binPath -Algorithm SHA256).Hash.ToLower()
}

try {
    Write-Host "[OTA Push] Target  : http://$Target"
    Write-Host "[OTA Push] Package : $binPath ($mode, xfer=$payloadSize B / raw=$rawSize B)"
    Write-Host "[OTA Push] RawSHA  : $sha"

    $url = "http://$Target/api/ota/upload?mode=$mode&size=$payloadSize&rawSize=$rawSize&sha256=$sha"
    $resp = curl.exe -sS --max-time 90 -H "X-Pin: $Pin" -H "X-Sha256: $sha" -F "firmware=@$uploadPath" $url
    if ($LASTEXITCODE -ne 0) { throw "curl upload failed (exit $LASTEXITCODE)" }
    Write-Host "[OTA Push] Device response: $resp"
} finally {
    if ($tmpFile -and (Test-Path $tmpFile)) { Remove-Item $tmpFile -Force -ErrorAction SilentlyContinue }
}
