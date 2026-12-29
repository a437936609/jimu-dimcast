param(
    [string]$InputHtml = (Join-Path $PSScriptRoot "..\webui\index.html"),
    [string]$OutputHeader = (Join-Path $PSScriptRoot "..\firmware\jimu_obd\web_ui_gz.h")
)

$ErrorActionPreference = "Stop"

$srcPath = (Resolve-Path $InputHtml).Path
$rawBytes = [System.IO.File]::ReadAllBytes($srcPath)

$ms = New-Object System.IO.MemoryStream
$gz = New-Object System.IO.Compression.GZipStream($ms, [System.IO.Compression.CompressionLevel]::Optimal, $true)
$gz.Write($rawBytes, 0, $rawBytes.Length)
$gz.Close()
$gzBytes = $ms.ToArray()
$ms.Close()

$sb = New-Object System.Text.StringBuilder
[void]$sb.AppendLine("#pragma once")
[void]$sb.AppendLine("#include <Arduino.h>")
[void]$sb.AppendLine("")
[void]$sb.AppendLine("// Auto-generated from webui/index.html by scripts/gen-webui-header.ps1")
[void]$sb.AppendLine("// Raw: $($rawBytes.Length) bytes -> Gzip: $($gzBytes.Length) bytes")
[void]$sb.AppendLine("static const size_t WEB_UI_GZ_LEN = $($gzBytes.Length);")
[void]$sb.AppendLine("static const uint8_t WEB_UI_GZ[$($gzBytes.Length)] PROGMEM = {")

for ($i = 0; $i -lt $gzBytes.Length; $i += 16) {
    $end = [Math]::Min($i + 15, $gzBytes.Length - 1)
    $slice = $gzBytes[$i..$end] | ForEach-Object { "0x{0:X2}" -f $_ }
    $comma = if ($end -lt $gzBytes.Length - 1) { "," } else { "" }
    [void]$sb.AppendLine("  " + ($slice -join ",") + $comma)
}
[void]$sb.AppendLine("};")

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText($OutputHeader, $sb.ToString(), $utf8NoBom)

Write-Host ("[WebUI] Compressed {0} bytes -> {1} bytes ({2:N1}% saved) => {3}" -f `
    $rawBytes.Length, $gzBytes.Length, (100.0 * (1.0 - $gzBytes.Length / $rawBytes.Length)), $OutputHeader)
