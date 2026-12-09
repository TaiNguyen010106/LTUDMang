param([Parameter(Mandatory=$true)][string]$Port)
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '../firmware')
& python -m platformio run --target upload --upload-port $Port
if ($LASTEXITCODE -ne 0) { throw 'Firmware upload failed' }
