# Mở cổng Windows Firewall cho Tiến Lên Online - Java RMI (chạy bằng PowerShell Administrator trên máy chạy Server)
Write-Host "Dang mo cong TCP 1099 (RMI Registry) va 1100 (RMI Service) cho mang LAN / Hotspot..." -ForegroundColor Cyan

New-NetFirewallRule -DisplayName "TienLen RMI Registry (TCP 1099)" -Direction Inbound -Protocol TCP -LocalPort 1099 -Action Allow -Profile Any -ErrorAction SilentlyContinue | Out-Null
New-NetFirewallRule -DisplayName "TienLen RMI Service (TCP 1100)"  -Direction Inbound -Protocol TCP -LocalPort 1100 -Action Allow -Profile Any -ErrorAction SilentlyContinue | Out-Null

Write-Host "Hoan tat! Cac laptop khac trong cung Wi-Fi Hotspot dien thoai da co the ket noi RMI Server." -ForegroundColor Green
