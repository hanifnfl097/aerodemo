<#
.SYNOPSIS
  Measures the PRD 21.4 targets against a running API with the seed data.

.DESCRIPTION
  Times, from the client side (so network and client overhead are included):
    - the dry-run validation of one assignment (POST /assignments/validate), target p95 < 150 ms
    - GET /me/schedule and GET /me/limits as a crew member, target p95 < 200 ms
    - the validation of the whole period (GET /roster-periods/{id}/violations), target < 1.5 s
  and, when -ApiContainer is given, reads the startup time from the API log, target < 20 s.

  Run it against the compose stack with the API limited as in 21.4, for example:
    docker update --cpus 2 --memory 1g <api container>
  The demo password comes from -Password, else ROSTER_DEMO_PASSWORD, else the repository's .env;
  it is never printed.

.EXAMPLE
  pwsh scripts/measure-targets.ps1 -ApiContainer crew-roster-api-1
#>
[CmdletBinding()]
param(
  [string]$BaseUrl = 'http://localhost:8080',
  [string]$Password,
  [int]$Iterations = 100,
  [int]$Warmup = 10,
  # Pause between calls, outside the timed part: the API allows 300 non-login requests a minute
  # per client address (roster.security.rate-limit.other-per-minute), so 250 ms keeps under it.
  [int]$PauseMs = 250,
  [string]$ApiContainer
)

$ErrorActionPreference = 'Stop'
$api = "$BaseUrl/api/v1"

if (-not $Password) { $Password = $env:ROSTER_DEMO_PASSWORD }
if (-not $Password) {
  $envFile = Join-Path $PSScriptRoot '..' '.env'
  if (Test-Path $envFile) {
    $line = Get-Content $envFile | Where-Object { $_ -match '^ROSTER_DEMO_PASSWORD=' } | Select-Object -First 1
    if ($line) { $Password = $line -replace '^ROSTER_DEMO_PASSWORD=', '' }
  }
}
if (-not $Password) { throw 'No demo password: pass -Password or set ROSTER_DEMO_PASSWORD.' }

function Invoke-Api([string]$Method, [string]$Path, [string]$Token, $Body = $null) {
  $request = @{ Method = $Method; Uri = "$api$Path"; SkipHttpErrorCheck = $true; Headers = @{} }
  if ($Token) { $request.Headers['Authorization'] = "Bearer $Token" }
  if ($null -ne $Body) {
    $request['Body'] = $Body | ConvertTo-Json -Depth 5
    $request['ContentType'] = 'application/json'
  }
  $response = Invoke-WebRequest @request
  if ([int]$response.StatusCode -ge 400) { throw "$Method $Path answered $($response.StatusCode)" }
  return $response
}

function Get-Token([string]$User) {
  (Invoke-Api POST '/auth/login' $null @{ username = $User; password = $Password }).Content |
    ConvertFrom-Json | Select-Object -ExpandProperty accessToken
}

function Measure-Call([string]$Name, [int]$Count, [scriptblock]$Call) {
  for ($i = 0; $i -lt $Warmup; $i++) { & $Call | Out-Null; Start-Sleep -Milliseconds $PauseMs }
  $times = [System.Collections.Generic.List[double]]::new()
  for ($i = 0; $i -lt $Count; $i++) {
    $watch = [System.Diagnostics.Stopwatch]::StartNew()
    & $Call | Out-Null
    $watch.Stop()
    $times.Add($watch.Elapsed.TotalMilliseconds)
    Start-Sleep -Milliseconds $PauseMs
  }
  $sorted = $times | Sort-Object
  $p = { param($q) $sorted[[math]::Min($sorted.Count - 1, [math]::Ceiling($q * $sorted.Count) - 1)] }
  [pscustomobject]@{
    Measurement = $Name
    Runs = $Count
    'p50 ms' = [math]::Round((& $p 0.50), 1)
    'p95 ms' = [math]::Round((& $p 0.95), 1)
    'max ms' = [math]::Round($sorted[-1], 1)
  }
}

# Access tokens live 15 minutes; one login per user is enough for a run of this length.
$scheduler = Get-Token 'scheduler1'
$crew = Get-Token 'ad-1003'
$period = ((Invoke-Api GET '/roster-periods' $scheduler).Content | ConvertFrom-Json).content |
  Where-Object { $_.name -eq '2027-01' } | Select-Object -First 1
$pairing = ((Invoke-Api GET "/pairings?periodId=$($period.id)&size=200" $scheduler).Content |
  ConvertFrom-Json).content | Where-Object { $_.code -eq 'P2701-T1-1' } | Select-Object -First 1
$crewMember = ((Invoke-Api GET '/crew-members?q=AD-1004' $scheduler).Content | ConvertFrom-Json).content |
  Select-Object -First 1
if (-not $period -or -not $pairing -or -not $crewMember) { throw 'Seed data not found; reset the demo data first.' }
$dryRun = @{ pairingId = $pairing.id; crewMemberId = $crewMember.id; position = 'CAPTAIN'; slotNo = 1 }

$results = @(
  Measure-Call 'POST /assignments/validate (dry-run)' $Iterations {
    Invoke-Api POST '/assignments/validate' $scheduler $dryRun
  }
  Measure-Call 'GET /me/schedule' $Iterations { Invoke-Api GET '/me/schedule' $crew }
  Measure-Call 'GET /me/limits' $Iterations { Invoke-Api GET '/me/limits' $crew }
  Measure-Call 'GET /roster-periods/{id}/violations' ([math]::Max(5, [int]($Iterations / 10))) {
    Invoke-Api GET "/roster-periods/$($period.id)/violations?size=200" $scheduler
  }
)
$results | Format-Table -AutoSize

if ($ApiContainer) {
  # Spring Boot logs "Started RosterApiApplication in 12.345 seconds (process running for 13.1)".
  $started = docker logs $ApiContainer 2>&1 | Select-String 'Started \S+ in ([\d.]+) seconds \(process running for ([\d.]+)\)' |
    Select-Object -Last 1
  if ($started) {
    "Startup (incl. migrations and seed check): $($started.Matches[0].Groups[2].Value) s process time"
  } else {
    'Startup line not found in the API log.'
  }
}
