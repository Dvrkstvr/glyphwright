# Keeps Glyphwright up to date in a Prism Launcher instance.
# Set it as the instance's pre-launch command (Edit instance -> Settings -> Custom commands):
#
#   powershell -NoProfile -ExecutionPolicy Bypass -Command "irm https://raw.githubusercontent.com/Dvrkstvr/glyphwright/main/tools/update-glyphwright.ps1 | iex"
#
# Each launch it checks the latest GitHub Release and swaps in the new jar if there is one.
# Prism provides INST_MC_DIR, so the mods folder is found automatically.
# It never blocks the game: on any error (offline, GitHub down) it just lets Minecraft start.

$ErrorActionPreference = 'Stop'
try {
    $modsDir = if ($args.Count -gt 0) { $args[0] } else { Join-Path $env:INST_MC_DIR 'mods' }
    if (-not (Test-Path $modsDir)) { New-Item -ItemType Directory $modsDir | Out-Null }

    $release = Invoke-RestMethod -Uri 'https://api.github.com/repos/Dvrkstvr/glyphwright/releases/latest' `
        -Headers @{ 'User-Agent' = 'glyphwright-updater' } -TimeoutSec 15
    $asset = $release.assets | Where-Object { $_.name -like 'glyphwright-*.jar' } | Select-Object -First 1
    if ($null -eq $asset) { throw 'no jar in the latest release' }

    $target = Join-Path $modsDir $asset.name
    if (Test-Path $target) {
        Write-Host "Glyphwright is up to date ($($asset.name))"
    } else {
        $tmp = "$target.download"
        Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $tmp -TimeoutSec 60 -UseBasicParsing
        Get-ChildItem $modsDir -Filter 'glyphwright-*.jar' | Remove-Item -Force
        Move-Item $tmp $target
        Write-Host "Glyphwright updated to $($asset.name)"
    }
} catch {
    Write-Host "Glyphwright update skipped: $_"
}
