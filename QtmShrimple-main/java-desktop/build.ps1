$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'mvnw.ps1') clean package
if ($LASTEXITCODE -ne 0) { throw 'Java build failed' }
