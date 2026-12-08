param(
  [ValidateSet('up','init','validate','api','web')][string]$Step = 'up',
  [ValidateRange(1,65535)][int]$DatabasePort = 3306,
  [ValidateRange(1,65535)][int]$RedisPort = 6379,
  [ValidatePattern('^[a-z][a-z0-9]{1,7}$')][string]$DatabasePrefix = 'devmall',
  [string]$EnvFile = '.env',
  [string]$MavenPath,
  [string]$MavenRepository
)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)

if ($Step -ne 'web') {
  if ($MavenPath) {
    if (-not (Test-Path -LiteralPath $MavenPath -PathType Leaf)) { throw "Maven executable not found: $MavenPath" }
    $maven = (Resolve-Path -LiteralPath $MavenPath).Path
  } else {
    $maven = Get-Command mvn -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $maven) { throw 'Maven was not found. Add mvn to PATH or pass -MavenPath to an existing Maven executable.' }
  }
  $mavenOptions = @('-B', '-q')
  if ($MavenRepository) {
    $repositoryPath = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($MavenRepository)
    $mavenOptions += "-Dmaven.repo.local=$repositoryPath"
  }
  if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to your JDK 21 directory.' }
  $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
  if (-not (Test-Path -LiteralPath $java)) { throw 'JAVA_HOME does not contain java.exe for Windows.' }
}

if (-not (Test-Path -LiteralPath $EnvFile) -and $Step -in @('up','init')) {
  & python scripts/db_env.py --native --out $EnvFile --port $DatabasePort --redis-port $RedisPort --prefix $DatabasePrefix
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}
$settings = @{}
if (Test-Path -LiteralPath $EnvFile) {
  foreach ($line in Get-Content -LiteralPath $EnvFile) {
    if ($line -match '^([A-Z0-9_]+)=(.*)$') { $settings[$Matches[1]] = $Matches[2] }
  }
}
if ($Step -eq 'web') {
  if (-not $env:MALL_API_PROXY_TARGET) {
    $http = if ($env:DEVMALL_HTTP_PORT) { $env:DEVMALL_HTTP_PORT } elseif ($settings['DEVMALL_HTTP_PORT']) { $settings['DEVMALL_HTTP_PORT'] } else { '8080' }
    if ($http -notmatch '^[0-9]{1,5}$' -or [int]$http -lt 1 -or [int]$http -gt 65535) { throw 'Invalid local API port.' }
    $env:MALL_API_PROXY_TARGET = "http://127.0.0.1:$http"
  }
  & pnpm --dir mall-web install --frozen-lockfile
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
  & pnpm --dir mall-web dev --host 127.0.0.1
  exit $LASTEXITCODE
}
if (-not (Test-Path -LiteralPath $EnvFile)) { throw 'Run scripts/run-local.ps1 -Step up or -Step init first.' }
foreach ($pair in @(@('DatabasePort','DEVMALL_DB_PORT',$DatabasePort),@('RedisPort','DEVMALL_REDIS_PORT',$RedisPort),@('DatabasePrefix','DEVMALL_DB_PREFIX',$DatabasePrefix))) {
  if ($PSBoundParameters.ContainsKey($pair[0]) -and $settings[$pair[1]] -and [string]$pair[2] -ne $settings[$pair[1]]) {
    throw "Parameter $($pair[0]) does not match $EnvFile. Choose the matching environment file before running migrations."
  }
}
foreach ($key in $settings.Keys) {
  $approved = $key -match '^DEVMALL_(DB_(HOST|PORT|PREFIX|SSL_MODE|MODE|ACCOUNT_HOST)$|REDIS_(HOST|PORT|PASSWORD)$|HTTP_(PORT|BIND)$|[A-Z]+_APP_PASSWORD$|JWT_KEY$|DATA_KEY$|COOKIE_SECURE$|DEMO_PAYMENT$|WEB_ORIGINS$|COMMERCE_MODE$)'
  if ($approved -and -not [Environment]::GetEnvironmentVariable($key,'Process')) {
    [Environment]::SetEnvironmentVariable($key,$settings[$key],'Process')
  }
}

function Invoke-Flyway([ValidateSet('all','validate')][string]$Action) {
  $restore = @{}
  try {
    foreach ($key in $settings.Keys) {
      if ($key -match '^DEVMALL_[A-Z]+_MIGRATOR_PASSWORD$' -and -not [Environment]::GetEnvironmentVariable($key,'Process')) {
        $restore[$key] = $null
        [Environment]::SetEnvironmentVariable($key,$settings[$key],'Process')
      }
    }
    $restore['MYSQL_ROOT_PASSWORD'] = $env:MYSQL_ROOT_PASSWORD
    $restore['DEVMALL_DB_ADMIN_USER'] = $env:DEVMALL_DB_ADMIN_USER
    $restore['DEVMALL_DB_ACTION'] = $env:DEVMALL_DB_ACTION
    if ($Action -eq 'validate') {
      Remove-Item Env:MYSQL_ROOT_PASSWORD, Env:DEVMALL_DB_ADMIN_USER -ErrorAction SilentlyContinue
    } elseif (-not $env:MYSQL_ROOT_PASSWORD) {
      $password = Read-Host 'MySQL administrator password' -AsSecureString
      try { $env:MYSQL_ROOT_PASSWORD = [System.Net.NetworkCredential]::new('', $password).Password }
      finally { $password.Dispose() }
    }
    $env:DEVMALL_DB_ACTION = $Action
    & $maven @mavenOptions -f deploy/db/runner/pom.xml compile exec:java | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "Flyway '$Action' failed (exit $LASTEXITCODE); API was not started." }
  } finally {
    foreach ($key in $restore.Keys) { [Environment]::SetEnvironmentVariable($key,$restore[$key],'Process') }
  }
}

if ($Step -eq 'validate') { Invoke-Flyway validate; exit 0 }
if ($Step -in @('up','init')) { Invoke-Flyway all }
if ($Step -eq 'init') { exit 0 }

if (-not $env:DEVMALL_DATA_KEY -or -not $env:DEVMALL_JWT_KEY) {
  throw 'Set two distinct 64-hex-character keys in the environment file (do not rotate an existing data key).'
}
# Neither a build nor the application may inherit migration or administrator credentials.
$saved = @{}
try {
  Get-ChildItem Env: | Where-Object { $_.Name -match '^(MYSQL_ROOT_PASSWORD|DEVMALL_DB_ADMIN_USER|DEVMALL_[A-Z]+_MIGRATOR_PASSWORD)$' } | ForEach-Object {
    $saved[$_.Name] = $_.Value
    [Environment]::SetEnvironmentVariable($_.Name,$null,'Process')
  }
  & $maven @mavenOptions -f server/pom.xml -DskipTests package
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
  & $java -jar server/mall-service/target/mall-service-0.5.0-SNAPSHOT.jar
  exit $LASTEXITCODE
} finally {
  foreach ($key in $saved.Keys) { [Environment]::SetEnvironmentVariable($key,$saved[$key],'Process') }
}
