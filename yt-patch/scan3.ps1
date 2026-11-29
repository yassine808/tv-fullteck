$ErrorActionPreference = "Stop"

function Scan-Certs([string]$path) {
    $b = [System.IO.File]::ReadAllBytes($path)
    $hits = New-Object System.Collections.ArrayList
    $n = $b.Length
    for ($i = 0; $i -lt $n - 8; $i++) {
        if ($b[$i] -ne 0x30 -or $b[$i+1] -ne 0x82) { continue }
        $len = ($b[$i+2] -shl 8) -bor $b[$i+3]
        if ($len -lt 200 -or $len -gt 3000) { continue }
        $end = $i + 4 + $len
        if ($end -gt $n) { continue }
        if ($b[$i+4] -ne 0x30 -or $b[$i+5] -ne 0x82) { continue }
        $ilen = ($b[$i+6] -shl 8) -bor $b[$i+7]
        if ($ilen -lt 190 -or $ilen -gt $len) { continue }
        # look for the commonName OID 2.5.4.3 (06 03 55 04 03) inside the first 260 bytes
        $limit = [Math]::Min($end, $i + 260)
        $found = $false
        for ($j = $i + 8; $j -lt $limit - 4; $j++) {
            if ($b[$j] -eq 0x06 -and $b[$j+1] -eq 0x03 -and $b[$j+2] -eq 0x55 -and $b[$j+3] -eq 0x04 -and $b[$j+4] -eq 0x03) { $found = $true; break }
        }
        if (-not $found) { continue }
        [void]$hits.Add([pscustomobject]@{ Offset = $i; DerLen = $len + 4 })
        $i = $end - 1
    }
    return $hits
}

$self = Scan-Certs "D:\projects\tv-backup\yt-patch\ca.der"
"scanner self-test on ca.der: $($self.Count) hit(s) (expected 1)"

foreach ($p in @("D:\projects\tv-backup\yt-inspect\libcheck\libcronet.so","D:\projects\tv-backup\yt-inspect\libcheck\libcobalt.so")) {
    $h = Scan-Certs $p
    "=== $([System.IO.Path]::GetFileName($p)): $($h.Count) DER cert(s)"
    if ($h.Count -gt 0) {
        "  first: $($h[0].Offset)  last: $($h[-1].Offset)  span: $($h[-1].Offset - $h[0].Offset)"
        "  lens min/max: $(($h | Measure-Object DerLen -Minimum).Minimum)/$(($h | Measure-Object DerLen -Maximum).Maximum)"
        $h | Export-Csv "D:\projects\tv-backup\yt-patch\derhits2-$(($p -split '\\')[-1]).csv" -NoTypeInformation
    }
}
