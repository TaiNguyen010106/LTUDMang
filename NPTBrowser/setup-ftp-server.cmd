@echo off
setlocal
cd /d "%~dp0"

echo Dang yeu cau quyen Administrator de cau hinh IIS FTP Server...
powershell -NoProfile -ExecutionPolicy Bypass -Command "Start-Process powershell -ArgumentList '-NoProfile -ExecutionPolicy Bypass -File \"\"%~dp0scripts\Setup-NPT-FTP.ps1\"\"' -Verb RunAs"

echo.
echo Neu cua so UAC hien len, hay chon Yes de tiep tuc.
pause

