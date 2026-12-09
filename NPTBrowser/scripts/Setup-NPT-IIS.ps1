#Requires -RunAsAdministrator
$ErrorActionPreference = "Stop"

$projectDir = Split-Path -Parent $PSScriptRoot
$iisSource = Join-Path $projectDir "iis-site"
$webRoot = "C:\inetpub\wwwroot\nptbrowser"

Write-Host "=== 1. Bat IIS Web Server tren Windows 11 ===" -ForegroundColor Cyan
Enable-WindowsOptionalFeature -Online -FeatureName `
    IIS-WebServerRole, `
    IIS-WebServer, `
    IIS-CommonHttpFeatures, `
    IIS-DefaultDocument, `
    IIS-StaticContent, `
    IIS-HttpErrors, `
    IIS-HttpProtocol, `
    IIS-ManagementConsole -All -NoRestart | Out-Null

Start-Service W3SVC

Write-Host "=== 2. Copy trang web NPT Browser IIS Portal vao $webRoot ===" -ForegroundColor Cyan
New-Item -ItemType Directory -Path $webRoot -Force | Out-Null
Copy-Item -Path "$iisSource\*" -Destination $webRoot -Recurse -Force
icacls $webRoot /grant "IIS_IUSRS:(OI)(CI)RX" /grant "IUSR:(OI)(CI)RX" /T | Out-Null

Write-Host "=== 3. Cau hinh Default Web Site (Cong 80) tro vao $webRoot ===" -ForegroundColor Cyan
Import-Module WebAdministration
Set-ItemProperty "IIS:\Sites\Default Web Site" -Name physicalPath -Value $webRoot
Restart-WebItem "IIS:\Sites\Default Web Site"

Write-Host "=== 4. Khoi dong NPT Standalone API Server (Cong 5001) ===" -ForegroundColor Cyan
$apiScript = Join-Path $projectDir "server-addon\npt-api-server.js"
$port5001 = Get-NetTCPConnection -LocalPort 5001 -State Listen -ErrorAction SilentlyContinue
if (-not $port5001) {
    $nodeCmd = Get-Command node -ErrorAction SilentlyContinue
    if ($nodeCmd) {
        Start-Process -FilePath $nodeCmd.Source -ArgumentList "`"$apiScript`"" -WorkingDirectory $projectDir -WindowStyle Hidden
        Start-Sleep -Milliseconds 500
    } else {
        Write-Warning "Chua tim thay lenh 'node' trong PATH. Hay cai Node.js de chay API cong 5001."
    }
}

Write-Host "=== 5. Kiem tra ket noi http://localhost/ va http://localhost:5001/api/time ===" -ForegroundColor Cyan
$iisCheck = Invoke-WebRequest -Uri "http://localhost/" -UseBasicParsing
Write-Host "IIS Web http://localhost/ -> HTTP $($iisCheck.StatusCode)" -ForegroundColor Green

try {
    $apiCheck = Invoke-WebRequest -Uri "http://localhost:5001/api/time" -UseBasicParsing
    Write-Host "NPT API http://localhost:5001/api/time -> HTTP $($apiCheck.StatusCode) $($apiCheck.Content)" -ForegroundColor Green
} catch {
    Write-Warning "NPT API (cong 5001) chua phan hoi: $($_.Exception.Message)"
}

Write-Host "`nHoan tat! Bay gio ban chi can mo start-npt-browser.cmd de su dung." -ForegroundColor Green
