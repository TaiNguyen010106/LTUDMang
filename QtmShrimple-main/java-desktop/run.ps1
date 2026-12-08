param([switch]$Build)
$ErrorActionPreference = 'Stop'
if ($Build -or -not (Test-Path (Join-Path $PSScriptRoot 'target/shrimple-desktop-1.0.0.jar'))) {
    & (Join-Path $PSScriptRoot 'build.ps1')
    if ($LASTEXITCODE -ne 0) { throw 'Build failed' }
}
Push-Location $PSScriptRoot
try {
    & java '-jar' 'target/shrimple-desktop-1.0.0.jar'
}
finally { Pop-Location }
