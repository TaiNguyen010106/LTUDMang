$ErrorActionPreference = 'Stop'
$clientDir = Join-Path (Split-Path $PSScriptRoot -Parent) 'client'
if (-not (Test-Path (Join-Path $clientDir 'node_modules'))) {
    & npm.cmd --prefix $clientDir ci
    if ($LASTEXITCODE -ne 0) { throw 'Client dependency installation failed' }
}
Push-Location $clientDir
try { & npm.cmd run dev -- --host localhost --port 5173 --strictPort }
finally { Pop-Location }
