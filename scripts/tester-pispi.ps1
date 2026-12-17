# Test HTTP du control de connexion PI-SPI (admin) sans afficher de secret.
# Usage: .\scripts\tester-pispi.ps1
#        .\scripts\tester-pispi.ps1 -BaseUrl http://192.168.1.73:8080

param(
  [string]$BaseUrl = 'http://localhost:8080',
  [string]$Email = 'admin@merchantpay.local',
  [string]$Password = 'Admin@Demo2026'
)

$ErrorActionPreference = 'Stop'
$login = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/v1/auth/login" -ContentType 'application/json' `
  -Body (@{ email = $Email; password = $Password } | ConvertTo-Json)
$token = $login.accessToken
if (-not $token) { throw "Connexion admin impossible: reponse sans accessToken" }

$status = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/v1/admin/pispi/status" -Headers @{ Authorization = "Bearer $token" }

Write-Host ""
Write-Host "=== PI-SPI connection status ===" -ForegroundColor Cyan
Write-Host "configured    : $($status.configured)"
Write-Host "tokenObtained : $($status.tokenObtained)"
Write-Host "tokenUrl      : $($status.tokenUrl)"
Write-Host "apiBaseUrl    : $($status.apiBaseUrl)"
Write-Host "expiresIn     : $($status.tokenExpiresInSeconds) s"
Write-Host "scopes        : $($status.scopes.Count)"
Write-Host "checkedAt     : $($status.checkedAt)"
if ($status.error) { Write-Host "error         : $($status.error)" -ForegroundColor Red }
Write-Host ""
$status.probes | ForEach-Object {
  Write-Host ("{0,-38} HTTP {1,-3} total={2,-6} {3} ms" -f $_.path, $_.httpStatus, $_.total, $_.latencyMs)
}
Write-Host ""
$ok = $status.configured -and $status.tokenObtained -and @($status.probes).Count -gt 0 -and @($status.probes | Where-Object { $_.httpStatus -ne 200 }).Count -eq 0
if ($ok) { Write-Host "RESULTAT: PI-SPI OK (token + lectures)" -ForegroundColor Green }
else { Write-Host "RESULTAT: PI-SPI non OK" -ForegroundColor Red; exit 1 }
