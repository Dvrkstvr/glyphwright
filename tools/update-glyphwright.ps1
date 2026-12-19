# Downloads the newest Glyphwright release jar into a Prism instance's mods folder.
# Use as Prism's pre-launch command (Edit instance -> Settings -> Custom commands):
#   powershell -NoProfile -ExecutionPolicy Bypass -File "C:\path\to\update-glyphwright.ps1" "$INST_MC_DIR\mods"
# Needs the GitHub CLI (https://cli.github.com) signed in once with `gh auth login`,
# because the repository is private. Never blocks the game: on any error it just launches.
param([Parameter(Mandatory = $true)][string]$ModsDir)

try {
    $tmp = Join-Path $env:TEMP 'glyphwright-update'
    Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory $tmp | Out-Null

    gh release download --repo Dvrkstvr/glyphwright --pattern 'glyphwright-*.jar' --dir $tmp
    if ($LASTEXITCODE -ne 0) { throw "gh release download failed" }

    $new = Get-ChildItem $tmp -Filter 'glyphwright-*.jar' | Select-Object -First 1
    if ($null -eq $new) { throw "no jar in latest release" }

    if (-not (Test-Path (Join-Path $ModsDir $new.Name))) {
        Get-ChildItem $ModsDir -Filter 'glyphwright-*.jar' | Remove-Item -Force
        Copy-Item $new.FullName $ModsDir
        Write-Host "Glyphwright updated to $($new.Name)"
    } else {
        Write-Host "Glyphwright is up to date ($($new.Name))"
    }
} catch {
    Write-Host "Glyphwright update skipped: $_"
}
exit 0
