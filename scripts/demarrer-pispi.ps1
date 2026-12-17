# Demarre MerchantPay avec la configuration PI-SPI chargee depuis infrastructure/.env.
# Les secrets ne sont jamais affiches ni ecrits dans un fichier versionne.
# Usage: .\scripts\demarrer-pispi.ps1
#        .\scripts\demarrer-pispi.ps1 -Ip 192.168.1.73 -StopExisting

param(
  [string]$Ip,
  [int]$Port = 8080,
  [switch]$StopExisting
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root 'merchantpay-backend'
$envFile = Join-Path $root 'infrastructure\.env'
$maven = Join-Path $env:USERPROFILE '.tools\apache-maven-3.9.9\bin\mvn.cmd'

if (-not (Test-Path $maven)) { throw "Maven introuvable : $maven" }
if (-not (Test-Path $envFile)) { throw "Fichier introuvable : $envFile" }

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

function Read-DotEnv([string]$path) {
  $values = @{}
  foreach ($line in (Get-Content -LiteralPath $path)) {
    $s = $line.Trim()
    if (-not $s -or $s.StartsWith('#')) { continue }
    $i = $s.IndexOf('=')
    if ($i -lt 1) { continue }
    $key = $s.Substring(0, $i).Trim()
    $val = $s.Substring($i + 1).Trim()
    if ($val.Length -ge 2 -and (($val.StartsWith('"') -and $val.EndsWith('"')) -or ($val.StartsWith("'") -and $val.EndsWith("'")))) {
      $val = $val.Substring(1, $val.Length - 2)
    }
    $values[$key] = $val
  }
  return $values
}

function Set-EnvValue([hashtable]$values, [string]$name, [string]$alias, [string]$default) {
  $val = $null
  if ($values.ContainsKey($name) -and -not [string]::IsNullOrWhiteSpace([string]$values[$name])) { $val = [string]$values[$name] }
  elseif ($alias -and $values.ContainsKey($alias) -and -not [string]::IsNullOrWhiteSpace([string]$values[$alias])) { $val = [string]$values[$alias] }
  elseif ($default) { $val = $default }
  if ($val) { Set-Item -Path "Env:$name" -Value $val }
}

if (-not $Ip) { $Ip = Get-DefaultLocalIp }
if (-not $Ip -or -not ($Ip -match '^\d{1,3}(\.\d{1,3}){3}$')) { throw "IP locale introuvable. Passez-la avec -Ip 192.168.x.x" }

$listeners = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
if ($listeners) {
  if ($StopExisting) {
    foreach ($pidToStop in ($listeners.OwningProcess | Sort-Object -Unique)) {
      $proc = Get-Process -Id $pidToStop -ErrorAction SilentlyContinue
      Write-Host "Arret du processus $pidToStop ($($proc.ProcessName)) sur le port $Port" -ForegroundColor Yellow
      Stop-Process -Id $pidToStop -Force -ErrorAction SilentlyContinue
    }
    Start-Sleep -Seconds 2
  } else {
    $p = ($listeners | Select-Object -First 1).OwningProcess
    throw "Le port $Port est deja utilise par PID $p. Relancez avec -StopExisting."
  }
}

$values = Read-DotEnv $envFile

# URL verifiees le 17/12/2026 (docs/06). Ecrasees si presentes dans .env.
Set-EnvValue $values 'PISPI_TOKEN_URL' $null 'https://piz-simulateur-business-sandbox.auth.eu-west-1.amazoncognito.com/oauth2/token'
Set-EnvValue $values 'PISPI_API_BASE_URL' $null 'https://no-mtls.piz.simulateurs.pi-bceao.com/v1'
Set-EnvValue $values 'PISPI_CLIENT_ID' $null $null
Set-EnvValue $values 'PISPI_CLIENT_SECRET' $null $null
Set-EnvValue $values 'PISPI_API_KEY' 'CLE' $null

$env:SERVER_ADDRESS = '0.0.0.0'
$env:SERVER_PORT = "$Port"
$env:MERCHANTPAY_PUBLIC_BASE_URL = "http://${Ip}:${Port}"
$env:MERCHANTPAY_CORS_ORIGINS = "http://${Ip}:${Port},http://localhost:${Port},http://127.0.0.1:${Port}"

Write-Host ""
Write-Host "=== MerchantPay - demarrage avec PI-SPI ===" -ForegroundColor Cyan
Write-Host "Configuration chargee depuis infrastructure/.env (valeurs masquees)."
Write-Host "Verifiez que PISPI_CLIENT_ID, PISPI_CLIENT_SECRET et PISPI_API_KEY sont presents."
Write-Host "PC     : http://localhost:$Port"
Write-Host "iPhone : http://${Ip}:${Port}"
Write-Host "Test PI-SPI : Console admin > Connexion PI-SPI > Tester la connexion"
Write-Host ""

Push-Location $backend
try {
  & $maven spring-boot:run
} finally {
  Pop-Location
}
