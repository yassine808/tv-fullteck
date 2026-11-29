$ErrorActionPreference = 'Stop'
$f = $args[0]
$b = [System.IO.File]::ReadAllBytes($f)
$s = [System.Text.Encoding]::GetEncoding(28591).GetString($b)
# find the response BODY marker: last occurrence of "BODY"
$idx = $s.LastIndexOf("BODY")
$start = $s.IndexOf("`n", $idx) + 1
if ($start -le 0) { $start = $idx + 4 }
# skip an empty line
while ($start -lt $b.Length -and ($b[$start] -eq 13 -or $b[$start] -eq 10)) { $start++ }
Write-Output "body start=$start len=$($b.Length - $start)"

function Read-Varint([byte[]]$d, [ref]$p) {
    $shift = 0; $val = [long]0
    while ($p.Value -lt $d.Length) {
        $x = $d[$p.Value]; $p.Value++
        $val = $val -bor ([long]($x -band 0x7F) -shl $shift)
        if (($x -band 0x80) -eq 0) { return $val }
        $shift += 7
        if ($shift -gt 63) { throw "varint too long" }
    }
    throw "eof varint"
}

$p = [ref]$start
$i = 0
$total = $b.Length
while ($p.Value -lt $total - 2 -and $i -lt 40) {
    $posBefore = $p.Value
    try {
        $type = Read-Varint $b $p
        $size = Read-Varint $b $p
    } catch {
        Write-Output "parse stop at $posBefore : $_"
        break
    }
    if ($size -lt 0 -or $size -gt ($total - $p.Value)) {
        Write-Output "part $i type=$type size=$size OUT-OF-RANGE at $posBefore (remaining=$($total - $p.Value))"
        break
    }
    $payload = $b[$p.Value..([Math]::Min($total - 1, $p.Value + $size - 1))]
    $txt = [System.Text.Encoding]::ASCII.GetString($payload)
    $ids = [regex]::Matches($txt, '[A-Za-z0-9_-]{11}') | ForEach-Object { $_.Value } | Where-Object { $_ -match '^[A-Za-z0-9_-]{11}$' } | Select-Object -First 4
    $preview = (($payload[0..([Math]::Min(15, $payload.Length - 1))] | ForEach-Object { $_.ToString('x2') }) -join ' ')
    Write-Output ("part {0} type={1} size={2} at={3} head={4} ids={5}" -f $i, $type, $size, $posBefore, $preview, ($ids -join ','))
    $p.Value += $size
    $i++
}
Write-Output "end pos=$($p.Value) of $total"
