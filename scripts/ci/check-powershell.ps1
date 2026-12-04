# CI check 3 (powershell): every tracked PowerShell script parses, is ASCII (or UTF-8 with BOM), and follows AGENTS.md section 6.
# Usage: pwsh -File scripts/ci/check-powershell.ps1        (also runs on Windows PowerShell 5.1)
# Read-only: never runs the scripts it checks.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
Set-Location $root

# Known, documented exception (AGENTS.md section 6): mojibake from an old cp1252 round trip.
$asciiExempt = @('scripts/device/cleanup-pass2.ps1')
# The rules on headers and adb paths apply to maintained scripts; yt-patch\ and
# yt-inspect\probe hold scratch probes. The repo-root entry points (apply-tv.ps1,
# mirror.ps1) are maintained too, so they are covered.
$maintained = '^(scripts|apps|wallpapers)/|^[^/]+\.ps1$'

$files = @(git ls-files '*.ps1')
if (-not $files.Count) { 'FAIL git ls-files found no .ps1 files (sparse checkout or wrong repo?)'; exit 1 }
$fail = New-Object System.Collections.Generic.List[string]
foreach ($f in $files) {
    $path = Join-Path $root $f
    $errs = $null
    [void][System.Management.Automation.Language.Parser]::ParseFile($path, [ref]$null, [ref]$errs)
    if ($errs -and $errs.Count) {
        $fail.Add("$f : parse error line $($errs[0].Extent.StartLineNumber): $($errs[0].Message)")
    }
    $bytes = [IO.File]::ReadAllBytes($path)
    $start = if ($bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF) { 3 } else { 0 }
    # Windows PowerShell 5.1 reads a BOM-less file as ANSI, so non-ASCII text there turns into
    # mojibake. Non-ASCII is therefore allowed only behind a UTF-8 BOM (French UI strings).
    if ($start -eq 0 -and $asciiExempt -notcontains $f) {
        for ($i = $start; $i -lt $bytes.Length; $i++) {
            if ($bytes[$i] -gt 0x7F) {
                $line = 1 + @($bytes[$start..$i] | Where-Object { $_ -eq 10 }).Count
                $fail.Add("$f : non-ASCII byte 0x{0:X2} at line $line (keep .ps1 ASCII, or save as UTF-8 with BOM)" -f $bytes[$i])
                break
            }
        }
    }
    if ($f -match $maintained) {
        $text = [Text.Encoding]::UTF8.GetString($bytes, $start, $bytes.Length - $start)
        $first = ($text -split "`n" | Where-Object { $_.Trim() } | Select-Object -First 1)
        if ($first -notmatch '^\s*(#|<#)') {
            $fail.Add("$f : must start with a header comment (what it does, usage)")
        }
        # this checker itself names the rule, so it is the one file allowed to contain the text
        if ($f -ne 'scripts/ci/check-powershell.ps1' -and $text -match 'C:\\Tools\\android-re') {
            $fail.Add("$f : uses the dead C:\Tools\android-re path; resolve adb as ..\tools\platform-tools\adb.exe (or ..\tools\android-sdk\platform-tools\adb.exe)")
        }
    }
}
"checked $($files.Count) PowerShell files"
if ($fail.Count) {
    $fail | ForEach-Object { "FAIL $_" }
    exit 1
}
'all PowerShell checks passed'
