#Requires -RunAsAdministrator
<#
.SYNOPSIS
    Cau hinh tu dong IIS FTP Server cho NPT Browser va bai lab Lap trinh mang (LTM).
.DESCRIPTION
    Script nay thuc hien:
    1. Kich hoat cac tinh nang IIS FTP Server tren Windows.
    2. Khoi tao thu muc goc C:\inetpub\ftproot va file mau.
    3. Phan quyen NTFS cho phep doc/ghi (upload/download).
    4. Cau hinh FTP Site tren cong 21, tat SSL de ket noi de dang.
    5. Bat Anonymous va Basic Authentication, cho phep Read/Write.
    6. Mo Windows Firewall cho cong 21.
    7. Khoi dong dich vu Microsoft FTP Service (ftpsvc).
    8. Kiem tra ket noi thuc te.
#>

$ErrorActionPreference = "Stop"

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "   CAU HINH TU DONG IIS FTP SERVER CHO NPT BROWSER / LTM  " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

# Kiem tra quyen Administrator
$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $isAdmin) {
    Write-Error "Script nay yeu cau quyen Administrator! Vui long chuot phai vao file va chon 'Run as administrator'."
    exit 1
}

# 1. Bat tinh nang IIS FTP Server
Write-Host "`n[Buoc 1/7] Kich hoat tinh nang IIS FTP tren Windows..." -ForegroundColor Yellow
try {
    Enable-WindowsOptionalFeature -Online -FeatureName `
        IIS-WebServerRole, `
        IIS-WebServer, `
        IIS-FTPServer, `
        IIS-FTPSvc, `
        IIS-FTPExtensibility, `
        IIS-ManagementConsole -All -NoRestart | Out-Null
    Write-Host "  -> Da kich hoat cac tinh nang IIS FTP thanh cong." -ForegroundColor Green
} catch {
    Write-Warning "  Khong the chay Enable-WindowsOptionalFeature hoac tinh nang da duoc bat truoc do: $($_.Exception.Message)"
}

# 2. Khoi tao thu muc C:\inetpub\ftproot
$ftpRoot = "C:\inetpub\ftproot"
Write-Host "`n[Buoc 2/7] Khoi tao thu muc FTP tai $ftpRoot..." -ForegroundColor Yellow
if (-not (Test-Path $ftpRoot)) {
    New-Item -ItemType Directory -Path $ftpRoot -Force | Out-Null
}

$welcomeFile = Join-Path $ftpRoot "welcome-npt.txt"
$welcomeContent = @"
==================================================
Chao mung ban den voi FTP Server (NPT Browser Lab)!
Thoi gian tao: $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')
May chu: $env:COMPUTERNAME
Thu muc goc: $ftpRoot
==================================================
Ban co the:
- Tai xuong file nay ve may Client.
- Tai len (upload) file moi vao day.
"@
Set-Content -Path $welcomeFile -Value $welcomeContent -Encoding UTF8
Write-Host "  -> Da tao file mau: $welcomeFile" -ForegroundColor Green

# 3. Phan quyen NTFS thu muc ftproot
Write-Host "`n[Buoc 3/7] Phan quyen NTFS cho phep Doc & Ghi (Upload/Download)..." -ForegroundColor Yellow
try {
    icacls $ftpRoot /grant "IUSR:(OI)(CI)M" /grant "IIS_IUSRS:(OI)(CI)M" /grant "Users:(OI)(CI)M" /grant "Everyone:(OI)(CI)M" /T | Out-Null
    Write-Host "  -> Da phan quyen NTFS thanh cong cho IUSR, IIS_IUSRS va Users." -ForegroundColor Green
} catch {
    Write-Warning "  Loi phan quyen NTFS: $($_.Exception.Message)"
}

# 4. Khoi dong dich vu ftpsvc
Write-Host "`n[Buoc 4/7] Khoi dong dich vu Microsoft FTP Service (ftpsvc)..." -ForegroundColor Yellow
try {
    Set-Service -Name ftpsvc -StartupType Automatic -ErrorAction SilentlyContinue
    Start-Service -Name ftpsvc -ErrorAction SilentlyContinue
    Write-Host "  -> Dich vu ftpsvc dang chay." -ForegroundColor Green
} catch {
    Write-Warning "  Khong the khoi dong ftpsvc truc tiep qua Service Manager: $($_.Exception.Message)"
}

# 5. Cau hinh IIS FTP Site
Write-Host "`n[Buoc 5/7] Cau hinh FTP Site (cong 21, No SSL, Read/Write)..." -ForegroundColor Yellow
$appcmd = "$env:SystemRoot\System32\inetsrv\appcmd.exe"
$ftpSiteName = "NPT FTP Site"

if (Test-Path $appcmd) {
    # Xoa site cu neu da ton tai de tranh xung dot
    & $appcmd delete site "$ftpSiteName" 2>$null | Out-Null
    & $appcmd delete site "Default FTP Site" 2>$null | Out-Null

    # Tao site moi
    & $appcmd add site /name:"$ftpSiteName" /bindings:ftp://*:21 /physicalPath:"$ftpRoot" | Out-Null

    # Tat SSL de ket noi khong can chung chi
    & $appcmd set site "$ftpSiteName" /ftpServer.security.ssl.controlChannelPolicy:0 /ftpServer.security.ssl.dataChannelPolicy:0 | Out-Null

    # Bat xac thuc Anonymous va Basic
    & $appcmd set site "$ftpSiteName" /ftpServer.security.authentication.anonymousAuthentication.enabled:true | Out-Null
    & $appcmd set site "$ftpSiteName" /ftpServer.security.authentication.basicAuthentication.enabled:true | Out-Null

    # Cap quyen Doc va Ghi cho Anonymous va tat ca nguoi dung
    & $appcmd set config "$ftpSiteName" -section:system.ftpServer/security/authorization /+"[accessType='Allow',users='*',permissions='Read,Write']" /commit:apphost 2>$null | Out-Null

    # Khoi dong lai FTP site
    & $appcmd stop site "$ftpSiteName" 2>$null | Out-Null
    & $appcmd start site "$ftpSiteName" 2>$null | Out-Null
    Write-Host "  -> Da cau hinh FTP Site qua appcmd thanh cong." -ForegroundColor Green
} else {
    Write-Warning "  Khong tim thay appcmd.exe tai $appcmd"
}

# Khoi dong lai dich vu FTP
Restart-Service ftpsvc -Force -ErrorAction SilentlyContinue

# 6. Mo Windows Firewall
Write-Host "`n[Buoc 6/7] Cau hinh Windows Firewall cho cong FTP (21)..." -ForegroundColor Yellow
try {
    Enable-NetFirewallRule -DisplayGroup "FTP Server" -ErrorAction SilentlyContinue
    New-NetFirewallRule -DisplayName "NPT FTP Port 21" -Direction Inbound -Protocol TCP -LocalPort 21 -Action Allow -Profile Any -ErrorAction SilentlyContinue | Out-Null
    Write-Host "  -> Da mo cong 21 tren Windows Firewall." -ForegroundColor Green
} catch {
    Write-Warning "  Khong the thiet lap Firewall: $($_.Exception.Message)"
}

# 7. Kiem tra trang thai cong 21
Write-Host "`n[Buoc 7/7] Kiem tra trang thai FTP Server..." -ForegroundColor Yellow
Start-Sleep -Seconds 2

$port21 = Get-NetTCPConnection -LocalPort 21 -State Listen -ErrorAction SilentlyContinue
if ($port21) {
    Write-Host "  [OK] FTP Server dang hoat dong va lang nghe tren cong 21!" -ForegroundColor Green
} else {
    Write-Warning "  Cong 21 chua o trang thai Listen. Ban hay kiem tra dich vu 'Microsoft FTP Service' trong services.msc."
}

# Lay dia chi IP mang LAN de nguoi dung tien ket noi
$lanIps = Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } | Select-Object -ExpandProperty IPAddress

Write-Host "`n==========================================================" -ForegroundColor Green
Write-Host "           CAU HINH FTP SERVER HOAN TAT!                  " -ForegroundColor Green
Write-Host "==========================================================" -ForegroundColor Green
Write-Host "Thu muc luu tru: $ftpRoot" -ForegroundColor White
Write-Host "Cac dia chi co the ket noi:" -ForegroundColor White
Write-Host "  - Tu chinh may nay : ftp://localhost/" -ForegroundColor Cyan
foreach ($ip in $lanIps) {
    Write-Host "  - Tu may khac (LAN): ftp://$ip/" -ForegroundColor Cyan
}
Write-Host "`nCach dang nhap:" -ForegroundColor White
Write-Host "  - Che do Anonymous: Khong can nhap mat khau (hoac user: anonymous)" -ForegroundColor Yellow
Write-Host "  - Che do Windows  : Nhap ten tai khoan Windows va mat khau may tinh" -ForegroundColor Yellow
Write-Host "==========================================================`n" -ForegroundColor Green

