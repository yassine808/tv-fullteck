$ErrorActionPreference = 'Stop'
$f = $args[0]
$b = [System.IO.File]::ReadAllBytes($f)
$s = [System.Text.Encoding]::GetEncoding(28591).GetString($b)
$idx = $s.LastIndexOf("BODY")
$start = $s.IndexOf("`n", $idx) + 1
if ($start -le 0) { $start = $idx + 4 }
while ($start -lt $b.Length -and ($b[$start] -eq 13 -or $b[$start] -eq 10)) { $start++ }

function Read-Varint([byte[]]$d, [ref]$p) {
    $shift = 0; $val = [long]0; $n = 0
    while ($p.Value -lt $d.Length) {
        $x = $d[$p.Value]; $p.Value++; $n++
        $val = $val -bor ([long]($x -band 0x7F) -shl $shift)
        if (($x -band 0x80) -eq 0) { return @($val, $n) }
        $shift += 7
        if ($shift -gt 63) { throw "varint too long" }
    }
    throw "eof varint"
}

foreach ($variant in @('size_minus_type','size_minus_both','size_plain')) {
    $p = [ref]$start
    $i = 0; $ok = $true; $parts = @()
    while ($p.Value -lt $b.Length - 2 -and $i -lt 5000) {
        $posBefore = $p.Value
        try {
            $r1 = Read-Varint $b $p; $size = $r1[0]; $nSize = $r1[1]
            $r2 = Read-Varint $b $p; $type = $r2[0]; $nType = $r2[1]
        } catch { $ok = $false; break }
        $payLen = switch ($variant) {
            'size_minus_type' { $size - $nType }
            'size_minus_both' { $size - $nType - $nSize }
            default { $size }
        }
        if ($payLen -lt 0 -or $payLen -gt ($b.Length - $p.Value)) { $ok = $false; break }
        if ($i -lt 8) { $parts += ("  part {0} type={1} size={2} payLen={3} at={4}" -f $i, $type, $size, $payLen, $posBefore) }
        $p.Value += $payLen
        $i++
    }
    $remain = $b.Length - $p.Value
    Write-Output ("VARIANT {0}: parts={1} endRemain={2} exact={3}" -f $variant, $i, $remain, ($remain -eq 0))
    $parts | ForEach-Object { Write-Output $_ }
    Write-Output ""
}
