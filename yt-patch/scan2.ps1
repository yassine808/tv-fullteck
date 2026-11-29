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
        if ($b[$i+8] -ne 0xA0 -or $b[$i+9] -ne 0x03 -or $b[$i+10] -ne 0x02 -or $b[$i+11] -ne 0x01 -or $b[$i+12] -ne 0x02) { continue }
        [void]$hits.Add([pscustomobject]@{ Offset = $i; DerLen = $len + 4 })
        $i = $end - 1
    }
    return $hits
}

$ossl = "C:\Program Files\Git\usr\bin\openssl.exe"
& $ossl x509 -in "D:\projects\tv-backup\yt-inspect\proxy\certs\ca.pem" -outform DER -out "D:\projects\tv-backup\yt-patch\ca.der" 2>&1 | Out-Null
$selfTest = Scan-Certs "D:\projects\tv-backup\yt-patch\ca.der"
"scanner self-test on ca.der: $($selfTest.Count) hit(s)  (expected 1), size $((Get-Item 'D:\projects\tv-backup\yt-patch\ca.der').Length)"

foreach ($p in @("D:\projects\tv-backup\yt-inspect\libcheck\libcronet.so","D:\projects\tv-backup\yt-inspect\libcheck\libcobalt.so")) {
    $h = Scan-Certs $p
    "=== $([System.IO.Path]::GetFileName($p)): $($h.Count) DER cert(s)"
    if ($h.Count -gt 0) {
        "  first: $($h[0].Offset)  last: $($h[-1].Offset)  span: $($h[-1].Offset - $h[0].Offset)"
        "  lens min/max: $(($h | Measure-Object DerLen -Minimum).Minimum)/$(($h | Measure-Object DerLen -Maximum).Maximum)"
        $h | Export-Csv "D:\projects\tv-backup\yt-patch\derhits-$(($p -split '\\')[-1]).csv" -NoTypeInformation
    }
}
