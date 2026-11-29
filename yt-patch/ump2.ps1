$ErrorActionPreference = 'Stop'
$f = $args[0]
$b = [System.IO.File]::ReadAllBytes($f)
$s = [System.Text.Encoding]::GetEncoding(28591).GetString($b)

# find response status line, then the blank line, then the BODY marker
$r = $s.IndexOf("RESPONSE HTTP/1.1")
$hdrEnd = $s.IndexOf("`r`n`r`n", $r)
if ($hdrEnd -lt 0) { $hdrEnd = $s.IndexOf("`n`n", $r) }
$bodyMark = $s.IndexOf("BODY", $hdrEnd)
$start = $s.IndexOf("`n", $bodyMark) + 1
while ($start -lt $b.Length -and ($b[$start] -eq 13 -or $b[$start] -eq 10)) { $start++ }
Write-Output "status=$r hdrEnd=$hdrEnd bodyMark=$bodyMark start=$start total=$($b.Length)"

function Read-UmpVarint([byte[]]$d, [ref]$p) {
    $b0 = [int]$d[$p.Value]; $p.Value++
    $size = 1
    for ($i = 0; $i -lt 5; $i++) { if (($b0 -band (128 -shr $i)) -eq 0) { $size = $i + 1; break } }
    if ($size -eq 1) { return [long]$b0 }
    if ($size -eq 5) {
        $v = [long]$d[$p.Value] -bor ([long]$d[$p.Value+1] -shl 8) -bor ([long]$d[$p.Value+2] -shl 16) -bor ([long]$d[$p.Value+3] -shl 24)
        $p.Value += 4
        return $v
    }
    $shift = 8 - $size
    $mask = (1 -shl $shift) - 1
    $v = [long]($b0 -band $mask)
    for ($i = 1; $i -lt $size; $i++) {
        $v = $v -bor ([long]$d[$p.Value] -shl $shift)
        $p.Value++; $shift += 8
    }
    return $v
}

$p = [ref]$start
$i = 0
$ok = $true
while ($p.Value -lt $b.Length - 1 -and $i -lt 200) {
    $posBefore = $p.Value
    try {
        $type = Read-UmpVarint $b $p
        $size = Read-UmpVarint $b $p
    } catch { Write-Output "varint fail at $posBefore"; $ok = $false; break }
    if ($size -lt 0 -or $size -gt ($b.Length - $p.Value)) {
        Write-Output "part $i type=$type size=$size OUT OF RANGE at $posBefore remain=$($b.Length - $p.Value)"
        $ok = $false; break
    }
    $plen = [Math]::Min($size, 64)
    $txt = ""
    if ($size -gt 0) { $txt = [System.Text.Encoding]::ASCII.GetString($b, $p.Value, [Math]::Min($size, 4096)) }
    $ids = [regex]::Matches($txt, '[A-Za-z0-9_-]{11}') | ForEach-Object { $_.Value } | Where-Object { $_ -notmatch '^(X-Bandwidth|content-typ|video-file|access-cont|sec-ch-ua-c)$' } | Select-Object -Unique -First 3
    Write-Output ("part {0} type={1} size={2} at={3} ids={4}" -f $i, $type, $size, $posBefore, ($ids -join ','))
    $p.Value += $size
    $i++
}
Write-Output "parsed=$i end=$($p.Value) total=$($b.Length) remain=$($b.Length - $p.Value)"
