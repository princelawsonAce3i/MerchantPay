# Demarre MerchantPay pour un iPhone sur le meme réseau local.
# Usage simple : .\scripts\demarrer-iphone.ps1
# Usage explicite : .\scripts\demarrer-iphone.ps1 -Ip 192.168.1.73

param(
  [string]$Ip,
  [int]$Port = 8080
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root 'merchantpay-backend'
$maven = Join-Path $env:USERPROFILE '.tools\apache-maven-3.9.9\bin\mvn.cmd'

if (-not (Test-Path $maven)) { throw "Maven introuvable : $maven" }

function Get-DefaultLocalIp {
  $routes = Get-NetRoute -DestinationPrefix '0.0.0.0/0' -ErrorAction SilentlyContinue | Sort-Object RouteMetric
  foreach ($route in $routes) {
    $candidate = Get-NetIPAddress -InterfaceIndex $route.InterfaceIndex -AddressFamily IPv4 -ErrorAction SilentlyContinue |
      Where-Object { $_.IPAddress -match '^(192\.168\.|10\.|172\.(1[6-9]|2[0-9]|3[01])\.)' } |
      Select-Object -First 1
    if ($candidate) { return $candidate.IPAddress }
  }
  Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress -match '^(192\.168\.|10\.|172\.(1[6-9]|2[0-9]|3[01])\.)' } |
    Select-Object -First 1 -ExpandProperty IPAddress
}

if (-not $Ip) { $Ip = Get-DefaultLocalIp }
if (-not $Ip -or -not ($Ip -match '^\d{1,3}(\.\d{1,3}){3}$')) { throw "IP locale introuvable. Passez-la avec -Ip 192.168.x.x" }

$env:SERVER_ADDRESS = '0.0.0.0'
$env:SERVER_PORT = "$Port"
$env:MERCHANTPAY_PUBLIC_BASE_URL = "http://${Ip}:${Port}"
$env:MERCHANTPAY_CORS_ORIGINS = "http://${Ip}:${Port},http://localhost:${Port},http://127.0.0.1:${Port}"

Write-Host ""
Write-Host "=== MerchantPay - mode iPhone PWA ===" -ForegroundColor Cyan
Write-Host "PC     : http://localhost:$Port"
Write-Host "iPhone : http://${Ip}:${Port}"
Write-Host "Ouvrir cette URL dans Safari puis Partager > Sur l'ecran d'accueil."
Write-Host ""

$listeners = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
if ($listeners) {
  $p = ($listeners | Select-Object -First 1).OwningProcess
  $proc = Get-Process -Id $p -ErrorAction SilentlyContinue
  throw "Le port $Port est deja utilise par PID $p ($($proc.ProcessName)). Arretez-le puis relancez ce script."
}

$ruleName = "MerchantPay PWA iPhone TCP $Port"
$existing = Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue
if (-not $existing) {
  try {
    New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Action Allow -Protocol TCP -LocalPort $Port -Profile Any -ErrorAction Stop | Out-Null
    Write-Host "Regle firewall creee : $ruleName" -ForegroundColor Green
  } catch {
    Write-Host "Firewall : regle non creee automatiquement ($($_.Exception.Message))." -ForegroundColor Yellow
    Write-Host "Si l'iPhone ne se connecte pas, executez en PowerShell Administrateur :" -ForegroundColor Yellow
    Write-Host "New-NetFirewallRule -DisplayName '$ruleName' -Direction Inbound -Action Allow -Protocol TCP -LocalPort $Port -Profile Any" -ForegroundColor Yellow
  }
} else {
  Write-Host "Regle firewall deja presente : $ruleName" -ForegroundColor Green
}

Push-Location $backend
try {
  & $maven spring-boot:run
} finally {
  Pop-Location
}
