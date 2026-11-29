$ErrorActionPreference = 'Stop'
$f = $args[0]
$from = [int]$args[1]
$to = [int]$args[2]
$b = [System.IO.File]::ReadAllBytes($f)

function Get-ViSize([int]$b0) {
    for ($s = 1; $s -le 5; $s++) { if (($b0 -band (128 -shr ($s - 1))) -eq 0) { return $s } }
    return -1
}
function Read-Vi([byte[]]$d, [ref]$p) {
    $prefix = [int]$d[$p.Value]; $p.Value++
    $sz = Get-ViSize $prefix
    if ($sz -lt 1) { throw "bad" }
    switch ($sz) {
        1 { return [long]$prefix }
        2 { $v = ([long]$d[$p.Value] -shl 6) -bor ($prefix -band 0x3F); $p.Value += 1; return $v }
        3 { $v = ([long]$d[$p.Value] -bor ([long]$d[$p.Value+1] -shl 8)) -bor ($prefix -band 0x1F); $p.Value += 2; return $v }
        4 { $v = ([long]$d[$p.Value] -bor ([long]$d[$p.Value+1] -shl 8) -bor ([long]$d[$p.Value+2] -shl 16)) -bor ($prefix -band 0x0F); $p.Value += 3; return $v }
        5 { $v = [long]$d[$p.Value] -bor ([long]$d[$p.Value+1] -shl 8) -bor ([long]$d[$p.Value+2] -shl 16) -bor ([long]$d[$p.Value+3] -shl 24); $p.Value += 4; return $v }
    }
}

$best = $null
for ($off = $from; $off -lt $to; $off++) {
    $p = [ref]$off
    $n = 0; $ok = $true
    while ($p.Value -lt $b.Length - 1) {
        $at = $p.Value
        try { $t = Read-Vi $b $p; $s = Read-Vi $b $p } catch { $ok = $false; break }
        if ($s -lt 0 -or $s -gt ($b.Length - $p.Value)) { $ok = $false; break }
        $p.Value += [int]$s
        $n++
        if ($n -gt 3000) { break }
    }
    $cover = $p.Value - $off
    if ($best -eq $null -or $cover -gt $best.Cover) { $best = [pscustomobject]@{ Off = $off; Cover = $cover; Parts = $n; End = $p.Value; Ok = $ok } }
}
"BEST offset=$($best.Off) parts=$($best.Parts) cover=$($best.Cover) end=$($best.End) clean=$($best.Ok) total=$($b.Length)"

$p = [ref]$best.Off
$i = 0
while ($p.Value -lt $b.Length - 1 -and $i -lt 30) {
    $at = $p.Value
    try { $t = Read-Vi $b $p; $s = Read-Vi $b $p } catch { "parse stop at $at"; break }
    if ($s -lt 0 -or $s -gt ($b.Length - $p.Value)) { "part $i type=$t size=$s OUT at $at"; break }
    $txt = [System.Text.Encoding]::ASCII.GetString($b, $p.Value, [Math]::Min([int]$s, 4000))
    $ids = [regex]::Matches($txt, '[A-Za-z0-9_-]{11}') | ForEach-Object { $_.Value } | Where-Object { $_ -match '^(DP-i9JIEJ60|dQw4w9WgXcQ)$' } | Select-Object -Unique
    $head = (($b[$p.Value..([Math]::Min($b.Length - 1, $p.Value + 15))] | ForEach-Object { $_.ToString('x2') }) -join ' ')
    "part $i type=$t size=$s at=$at head=$head ids=$($ids -join ',')"
    $p.Value += [int]$s
    $i++
}
