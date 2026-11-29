$ErrorActionPreference = 'Stop'
$f = $args[0]
$bodyStart = [int]$args[1]
$b = [System.IO.File]::ReadAllBytes($f)

function Get-ViSize([int]$b0) {
    for ($s = 1; $s -le 5; $s++) { if (($b0 -band (128 -shr ($s - 1))) -eq 0) { return $s } }
    return -1
}

function Read-Vi([byte[]]$d, [ref]$p) {
    $prefix = [int]$d[$p.Value]; $p.Value++
    $sz = Get-ViSize $prefix
    if ($sz -lt 1) { throw "bad varint prefix $prefix" }
    switch ($sz) {
        1 { return [long]$prefix }
        2 { $v = ([long]$d[$p.Value] -shl 6) -bor ($prefix -band 0x3F); $p.Value += 1; return $v }
        3 { $v = ([long]$d[$p.Value] -bor ([long]$d[$p.Value+1] -shl 8)) -bor ($prefix -band 0x1F); $p.Value += 2; return $v }
        4 { $v = ([long]$d[$p.Value] -bor ([long]$d[$p.Value+1] -shl 8) -bor ([long]$d[$p.Value+2] -shl 16)) -bor ($prefix -band 0x0F); $p.Value += 3; return $v }
        5 { $v = [long]$d[$p.Value] -bor ([long]$d[$p.Value+1] -shl 8) -bor ([long]$d[$p.Value+2] -shl 16) -bor ([long]$d[$p.Value+3] -shl 24); $p.Value += 4; return $v }
    }
}

function Try-Parse([byte[]]$d, [int]$start, [int]$maxParts) {
    $p = [ref]$start
    $parts = New-Object System.Collections.ArrayList
    while ($p.Value -lt $d.Length) {
        if ($parts.Count -ge $maxParts) { return $null }
        $at = $p.Value
        try {
            $t = Read-Vi $d $p
            $s = Read-Vi $d $p
        } catch { return $null }
        if ($s -lt 0 -or $s -gt ($d.Length - $p.Value)) { return $null }
        [void]$parts.Add([pscustomobject]@{ Type = $t; Size = $s; At = $at; PayloadAt = $p.Value })
        $p.Value += [int]$s
        if ($p.Value -eq $d.Length) { return $parts }
        if ($p.Value -gt $d.Length) { return $null }
    }
    return $parts
}

Write-Output "bodyStart=$bodyStart len=$($b.Length) bodyLen=$($b.Length - $bodyStart)"
for ($off = $bodyStart; $off -lt [Math]::Min($bodyStart + 400, $b.Length); $off++) {
    $r = Try-Parse $b $off 4000
    if ($r -ne $null -and $r.Count -ge 3) {
        Write-Output "CLEAN PARSE at offset $off parts=$($r.Count)"
        $i = 0
        foreach ($pt in $r) {
            if ($i -ge 25) { Write-Output "  ..."; break }
            $txt = [System.Text.Encoding]::ASCII.GetString($b, $pt.PayloadAt, [Math]::Min($pt.Size, 3000))
            $ids = [regex]::Matches($txt, '[A-Za-z0-9_-]{11}') | ForEach-Object { $_.Value } | Where-Object { $_ -match '^(DP-i9JIEJ60|dQw4w9WgXcQ)$' } | Select-Object -Unique
            Write-Output ("  part {0} type={1} size={2} at={3} ids={4}" -f $i, $pt.Type, $pt.Size, $pt.At, ($ids -join ','))
            $i++
        }
        break
    }
}
