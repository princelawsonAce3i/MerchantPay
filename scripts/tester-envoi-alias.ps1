# Test PI-SPI : envoi d'argent par alias (sandbox).
# Par defaut : "dry-run" avec des alias invalides => aucun paiement cree.
# Usage :
#   .\scripts\tester-envoi-alias.ps1
#   .\scripts\tester-envoi-alias.ps1 -PayeurAlias <alias> -PayeAlias <alias> -Montant 100 -Send
#
# Les secrets sont lus dans infrastructure/.env et ne sont jamais affiches.

param(
  [string]$PayeurAlias = 'ALIAS-INVALIDE-PAYEUR',
  [string]$PayeAlias = 'ALIAS-INVALIDE-PAYE',
  [int]$Montant = 100,
  [switch]$Send,
  [int]$Port = 8080
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root 'infrastructure\.env'
if (-not (Test-Path $envFile)) { throw "Fichier introuvable : $envFile" }

$values = @{}
foreach ($line in (Get-Content -LiteralPath $envFile)) {
  $s = $line.Trim()
  if (-not $s -or $s.StartsWith('#')) { continue }
  $i = $s.IndexOf('=')
  if ($i -lt 1) { continue }
  $values[$s.Substring(0, $i).Trim()] = $s.Substring($i + 1).Trim()
}
function GetVal([string]$name, [string]$alias) {
  if ($values.ContainsKey($name) -and -not [string]::IsNullOrWhiteSpace([string]$values[$name])) { return [string]$values[$name] }
  if ($alias -and $values.ContainsKey($alias) -and -not [string]::IsNullOrWhiteSpace([string]$values[$alias])) { return [string]$values[$alias] }
  return $null
}

$tokenUrl = GetVal 'PISPI_TOKEN_URL' $null
if (-not $tokenUrl) { $tokenUrl = 'https://piz-simulateur-business-sandbox.auth.eu-west-1.amazoncognito.com/oauth2/token' }
$base = GetVal 'PISPI_API_BASE_URL' $null
if (-not $base) { $base = 'https://no-mtls.piz.simulateurs.pi-bceao.com/v1' }
$cid = GetVal 'PISPI_CLIENT_ID' 'PIZ_CLIENT_ID'
$sec = GetVal 'PISPI_CLIENT_SECRET' 'PIZ_CLIENT_SECRET'
$key = GetVal 'PISPI_API_KEY' 'CLE'
if (-not $cid -or -not $sec -or -not $key) { throw 'Identifiants PI-SPI incomplets dans infrastructure/.env' }

$basic = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("$cid`:$sec"))
$token = (Invoke-RestMethod -Method Post -Uri $tokenUrl -Headers @{
  Authorization = "Basic $basic"
  'Content-Type' = 'application/x-www-form-urlencoded'
} -Body 'grant_type=client_credentials' -TimeoutSec 20).access_token
if (-not $token) { throw 'Jeton PI-SPI non obtenu' }
$headers = @{ Authorization = "Bearer $token"; 'x-api-key' = $key; Accept = 'application/json' }

$txId = 'MP-' + [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
$bodyObj = [ordered]@{
  txId         = $txId
  montant      = $Montant
  payeurAlias  = $PayeurAlias
  payeAlias    = $PayeAlias
  confirmation = $false
  motif        = 'Test MerchantPay PI-SPI'
}
$body = $bodyObj | ConvertTo-Json -Compress

Write-Host ''
Write-Host '=== PI-SPI - envoi par alias ===' -ForegroundColor Cyan
if ($Send) {
  Write-Host 'MODE ENVOI : une transaction sandbox sera soumise.' -ForegroundColor Yellow
} else {
  Write-Host 'MODE DRY-RUN : alias invalides, aucun paiement ne doit etre cree.' -ForegroundColor Green
}
Write-Host "POST $base/paiements-envoyes"
Write-Host "txId=$txId  montant=$Montant centimes  confirmation=false"
Write-Host ''

$status = $null
$responseBody = ''
try {
  $r = Invoke-WebRequest -UseBasicParsing -Method Post -Uri ($base.TrimEnd('/') + '/paiements-envoyes') `
    -Headers $headers -ContentType 'application/json' -Body $body -TimeoutSec 30
  $status = [int]$r.StatusCode
  $responseBody = $r.Content
} catch {
  if ($_.Exception.Response) {
    $status = [int]$_.Exception.Response.StatusCode
    try { $sr = [IO.StreamReader]::new($_.Exception.Response.GetResponseStream()); $responseBody = $sr.ReadToEnd() } catch { $responseBody = $_.Exception.Message }
  } else {
    throw
  }
}

Write-Host "HTTP $status"
if ($responseBody) { Write-Host ($responseBody -replace '\s+', ' ') }

try {
  $list = Invoke-RestMethod -Method Get -Uri ($base.TrimEnd('/') + '/paiements-envoyes?size=5') -Headers $headers -TimeoutSec 20
  Write-Host ("Liste /paiements-envoyes : total={0}" -f $list.meta.total)
} catch {
  Write-Host 'Liste /paiements-envoyes : lecture impossible' -ForegroundColor Yellow
}

Write-Host ''
if (-not $Send) {
  if ($status -ge 400) {
    Write-Host 'RESULTAT: OK - la requete a ete rejetee comme prevu (alias invalides).' -ForegroundColor Green
  } else {
    Write-Host 'RESULTAT: ATTENTION - la requete a ete acceptee avec des alias invalides.' -ForegroundColor Red
    exit 1
  }
} else {
  if ($status -ge 200 -and $status -lt 300) {
    Write-Host 'RESULTAT: paiement sandbox soumis. Verifiez le statut dans la reponse.' -ForegroundColor Green
  } else {
    Write-Host 'RESULTAT: paiement refuse. Verifiez les aliases, le montant et les scopes.' -ForegroundColor Red
    exit 1
  }
}
Write-Host ''
