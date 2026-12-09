[CmdletBinding()]
param(
    # One or more directories that contain your Servoy git checkouts as direct children (e.g. D:\git).
    [Parameter(Mandatory = $true)]
    [ValidateNotNullOrEmpty()]
    [string[]]$GitRoots,
    [string]$IndexRoot = (Join-Path $env:USERPROFILE '.local\share\open-codebase-index'),
    [switch]$AbsolutePaths,
    [switch]$Apply
)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSEdition -eq 'Core' -and -not $IsWindows) {
    throw 'This script is for Windows. On Linux/macOS use move-opencode-index.sh.'
}

# -File passes "a,b" as one string, so also accept comma/semicolon separated roots
$GitRoots = @($GitRoots | ForEach-Object {
        $r = "$_".Trim().Trim('"')
        if (Test-Path -LiteralPath $r -PathType Container) { $r } else { $r -split '[,;]' | ForEach-Object { $_.Trim().Trim('"') } | Where-Object { $_ } }
    })
foreach ($r in $GitRoots) {
    if (-not (Test-Path -LiteralPath $r -PathType Container)) { throw "Git root not found: $r" }
}
$GitRoots = @($GitRoots | ForEach-Object { [IO.Path]::GetFullPath($_).TrimEnd('\') })

$Targets = @(
    'aggridcomponents', 'servoy-client', 'Servoy-Copilot', 'servoy-extra-components', 'servoy-mobile',
    'bootstrapcomponents', 'bootstrapextracomponents', 'rhino', 'server', 'servoy-extensions', 'servoy_test',
    'servoy-eclipse',
    'servoy-eclipse\com.servoy.eclipse.designer.rfb\node',
    'servoy-eclipse\com.servoy.eclipse.designer.wpm\node',
    'servoy-eclipse\com.servoy.eclipse.ngclient.ui\node'
)
$ConfigRootTilde = '~/.local/share/open-codebase-index'
# the ~ form is only valid when IndexRoot is the default location; otherwise write absolute paths
$UseTilde = ([IO.Path]::GetFullPath($IndexRoot).TrimEnd('\') -eq [IO.Path]::GetFullPath((Join-Path $env:USERPROFILE '.local\share\open-codebase-index')).TrimEnd('\'))
$ExcludeLine = '**/.opencode/codebase-index.json'
$utf8 = New-Object System.Text.UTF8Encoding($false)
$excludeDone = @{}
$busySkipped = 0

function Get-Key([string]$root, [string]$rel) {
    $label = (($root -replace '^[A-Za-z]:', '') -replace '[\\/]+', '-').Trim('-')
    return ($label + '-' + ($rel -replace '[\\/]+', '-'))
}

function Test-InUse([string]$indexDir) {
    $leases = Get-ChildItem -Path $indexDir -Directory -Filter 'background-worker.*.lease' -ErrorAction SilentlyContinue
    foreach ($l in $leases) {
        $recent = Get-ChildItem -Path $l.FullName -File -ErrorAction SilentlyContinue | Where-Object { $_.LastWriteTime -gt (Get-Date).AddSeconds(-60) }
        if ($recent) { return "lease heartbeat written in the last 60s ($($l.Name))" }
    }
    foreach ($n in 'codebase.db', 'codebase.db-wal') {
        $f = Join-Path $indexDir $n
        if (Test-Path -LiteralPath $f) {
            try { $s = [IO.File]::Open($f, 'Open', 'ReadWrite', 'None'); $s.Close() } catch { return "$n is locked by another process" }
        }
    }
    return $null
}

if (-not $Apply) { Write-Host 'DRY RUN (nothing is changed). Add -Apply to execute.' -ForegroundColor Yellow }

foreach ($root in $GitRoots) {
    foreach ($rel in $Targets) {
        $proj = Join-Path $root $rel
        $oc = Join-Path $proj '.opencode'
        if (-not (Test-Path -LiteralPath $proj -PathType Container)) { continue }
        $key = Get-Key $root $rel
        $new = Join-Path $IndexRoot $key
        $old = Join-Path $oc 'index'
        $cfg = Join-Path $oc 'codebase-index.json'
        Write-Host "== $proj"

        if (Test-Path -LiteralPath $old -PathType Container) {
            $busy = Test-InUse $old
            if ($busy) { Write-Warning "  skipped: $busy. Close OpenChamber/opencode and rerun."; $busySkipped++; continue }
            if ((Test-Path -LiteralPath $new) -and (Get-ChildItem -LiteralPath $new -Force | Select-Object -First 1)) {
                Write-Warning "  skipped: target already has content: $new"; continue
            }
            if ($Apply) {
                New-Item -ItemType Directory -Force -Path $new | Out-Null
                & robocopy $old $new /E /MOVE /XD 'background-worker.*.lease' 'mcp-runtime' /XF 'indexing.lock' /NFL /NDL /NJH /NJS /NP | Out-Null
                if ($LASTEXITCODE -ge 8) { Write-Warning "  robocopy failed (exit $LASTEXITCODE), config not written"; continue }
                # robocopy /MOVE already removes the source dir when nothing was excluded from it
                if (Test-Path -LiteralPath $old) {
                    $left = Get-ChildItem -LiteralPath $old -Recurse -Force -File -ErrorAction SilentlyContinue |
                        Where-Object { $_.FullName -notmatch 'background-worker\.[^\\]*\.lease|mcp-runtime|indexing\.lock' }
                    if ($left) { Write-Warning "  old index dir still has files, left in place: $old" }
                    else { Remove-Item -LiteralPath $old -Recurse -Force -ErrorAction SilentlyContinue }
                }
                Write-Host "  moved index -> $new"
            } else {
                Write-Host "  [dry] move $old -> $new"
            }
        } else {
            Write-Host '  no existing index to move'
        }

        $value = if ($AbsolutePaths -or -not $UseTilde) { $new } else { "$ConfigRootTilde/$key" }
        if ($Apply) {
            if (-not (Test-Path -LiteralPath $oc)) { New-Item -ItemType Directory -Force -Path $oc | Out-Null }
            $obj = if (Test-Path -LiteralPath $cfg) { Get-Content -Raw -LiteralPath $cfg | ConvertFrom-Json } else { New-Object psobject }
            $obj | Add-Member -NotePropertyName indexPath -NotePropertyValue $value -Force
            [IO.File]::WriteAllText($cfg, ($obj | ConvertTo-Json -Depth 10), $utf8)
            Write-Host "  wrote $cfg (indexPath = $value)"
        } else {
            Write-Host "  [dry] write $cfg (indexPath = $value)"
        }

        $ex = (& git -C $proj rev-parse --path-format=absolute --git-path info/exclude 2>$null)
        if ($LASTEXITCODE -ne 0 -or -not $ex) { Write-Warning '  not a git checkout, exclude entry not added'; continue }
        $ex = "$ex".Trim()
        if (-not $excludeDone.ContainsKey($ex)) {
            $excludeDone[$ex] = $true
            $present = (Test-Path -LiteralPath $ex) -and (Select-String -LiteralPath $ex -SimpleMatch '.opencode/codebase-index.json' -Quiet)
            if (-not $present) {
                if ($Apply) { [IO.File]::AppendAllText($ex, "`n$ExcludeLine`n"); Write-Host "  added to $ex" }
                else { Write-Host "  [dry] add '$ExcludeLine' to $ex" }
            }
        }
    }
}

if ($busySkipped -gt 0) {
    Write-Warning "$busySkipped index dir(s) were skipped because they are in use. Close OpenChamber/opencode completely and rerun."
}
