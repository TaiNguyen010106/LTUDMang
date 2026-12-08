$ErrorActionPreference = 'Stop'
$serverDir = Join-Path (Split-Path $PSScriptRoot -Parent) 'server'
if (-not (Test-Path (Join-Path $serverDir '.env'))) { throw 'Run java-desktop/setup.ps1 first' }
if (-not (Test-Path (Join-Path $serverDir 'node_modules'))) {
    & npm.cmd --prefix $serverDir ci
    if ($LASTEXITCODE -ne 0) { throw 'Server dependency installation failed' }
}
Push-Location $serverDir
try { & npm.cmd start }
finally { Pop-Location }
