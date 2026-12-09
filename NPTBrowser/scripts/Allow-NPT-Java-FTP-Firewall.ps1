# Run this script in PowerShell as Administrator on the computer hosting NPT FTP Server.
$ErrorActionPreference = "Stop"
$controlPort = 2121
$passivePorts = "50000-50100"

$rules = @(
    @{ Name = "NPT Java FTP Control TCP $controlPort"; Ports = "$controlPort" },
    @{ Name = "NPT Java FTP Passive TCP $passivePorts"; Ports = $passivePorts }
)

foreach ($rule in $rules) {
    $existing = Get-NetFirewallRule -DisplayName $rule.Name -ErrorAction SilentlyContinue
    if (-not $existing) {
        New-NetFirewallRule -DisplayName $rule.Name -Direction Inbound -Action Allow `
            -Protocol TCP -LocalPort $rule.Ports -Profile Any | Out-Null
        Write-Host "Da tao firewall rule: $($rule.Name)" -ForegroundColor Green
    } else {
        Write-Host "Rule da ton tai: $($rule.Name)" -ForegroundColor Yellow
    }
}

Write-Host "NPT Java FTP: TCP $controlPort va TCP $passivePorts da duoc cho phep." -ForegroundColor Cyan
