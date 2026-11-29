$ErrorActionPreference = "Stop"

function Scan-Certs([string]$path) {
    $b = [System.IO.File]::ReadAllBytes($path)
    $hits = New-Object System.Collections.ArrayList
    $n = $b.Length
    for ($i = 0; $i -lt $n - 6; $i++) {
        if ($b[$i] -ne 0x30 -or $b[$i+1] -ne 0x82) { continue }
        $len = ($b[$i+2] -shl 8) -bor $b[$i+3]
        if ($len -lt 300 -or $len -gt 3000) { continue }
        $end = $i + 4 + $len
        if ($end -gt $n) { continue }
        # inner SEQUENCE
        if ($b[$i+4] -ne 0x30 -or $b[$i+5] -ne 0x82) { continue }
        $ilen = ($b[$i+6] -shl 8) -bor $b[$i+7]
        if ($ilen -lt 290 -or $ilen -gt $len) { continue }
        # version [0] EXPLICIT = A0 03 02 01 02
        if ($b[$i+8] -ne 0xA0 -or $b[$i+9] -ne 0x03 -or $b[$i+10] -ne 0x02 -or $b[$i+11] -ne 0x01 -or $b[$i+12] -ne 0x02) { continue }
        [void]$hits.Add([pscustomobject]@{ Offset = $i; DerLen = $len + 4 })
        $i = $end - 1
    }
    return $hits
}

$p = "D:\projects\tv-backup\yt-inspect\libcheck\libcobalt.so"
$h = Scan-Certs $p
"libcobalt.so size: $((Get-Item $p).Length)"
"DER cert candidates: $($h.Count)"
if ($h.Count -gt 0) {
    "first offsets: " + (($h | Select-Object -First 8 | ForEach-Object { $_.Offset }) -join ', ')
    "last offset:   " + ($h | Select-Object -Last 1).Offset
    "span: " + (($h | Select-Object -Last 1).Offset - ($h | Select-Object -First 1).Offset)
    "distinct DER lengths: $(($h | Select-Object -ExpandProperty DerLen -Unique).Count)"
    "min/max DER len: $(($h | Measure-Object DerLen -Minimum).Minimum) / $(($h | Measure-Object DerLen -Maximum).Maximum)"
    $h | Export-Csv "D:\projects\tv-backup\yt-patch\derhits.csv" -NoTypeInformation
}
