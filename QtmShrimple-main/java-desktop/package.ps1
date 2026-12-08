param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
if (-not $SkipBuild) {
    & (Join-Path $PSScriptRoot 'build.ps1')
    if ($LASTEXITCODE -ne 0) { throw 'Build failed' }
}
$release = Join-Path $PSScriptRoot 'release/ShrimpleSwing'
New-Item -ItemType Directory -Force -Path $release | Out-Null
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'target/shrimple-desktop-1.0.0.jar') -Destination $release -Force
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'target/lib') -Destination $release -Recurse -Force
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'DIFFERENCES.md') -Destination $release -Force
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'ACCOUNTS.md') -Destination $release -Force
if (-not (Test-Path (Join-Path $release 'desktop.properties'))) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'desktop.properties.example') -Destination (Join-Path $release 'desktop.properties')
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'scripts/run-portable.ps1') -Destination (Join-Path $release 'run.ps1') -Force
Write-Host "Portable folder ready: $release"
Write-Host 'Configure api.url and web.url in desktop.properties. Start the Shrimple backend separately.'
