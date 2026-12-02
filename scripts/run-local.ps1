param(
  [ValidateSet('up','init','api','web')][string]$Step = 'up',
  [ValidateRange(1,65535)][int]$DatabasePort = 3306,
  [ValidateRange(1,65535)][int]$RedisPort = 6379,
  [ValidatePattern('^[a-z][a-z0-9]{1,7}$')][string]$DatabasePrefix = 'devmall',
  [string]$EnvFile = '.env'
)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)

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
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to your JDK 21 directory.' }
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
if (-not (Test-Path -LiteralPath $java)) { throw 'JAVA_HOME does not contain java.exe for Windows.' }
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

function Invoke-Flyway {
  $restore = @{}
  try {
    foreach ($key in $settings.Keys) {
      if ($key -match '^DEVMALL_[A-Z]+_MIGRATOR_PASSWORD$' -and -not [Environment]::GetEnvironmentVariable($key,'Process')) {
        $restore[$key] = $null
        [Environment]::SetEnvironmentVariable($key,$settings[$key],'Process')
      }
    }
    $restore['MYSQL_ROOT_PASSWORD'] = $env:MYSQL_ROOT_PASSWORD
    $restore['DEVMALL_DB_ACTION'] = $env:DEVMALL_DB_ACTION
    if (-not $env:MYSQL_ROOT_PASSWORD) { $env:MYSQL_ROOT_PASSWORD = Read-Host 'MySQL administrator password' -MaskInput }
    $env:DEVMALL_DB_ACTION = 'all'
    & mvn -B -q -f deploy/db/runner/pom.xml compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "Flyway initialization failed (exit $LASTEXITCODE); API was not started." }
  } finally {
    foreach ($key in $restore.Keys) { [Environment]::SetEnvironmentVariable($key,$restore[$key],'Process') }
  }
}

if ($Step -in @('up','init')) { Invoke-Flyway }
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
  & mvn -B -q -f server/pom.xml -DskipTests package
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
  & $java -jar server/mall-service/target/mall-service-0.5.0-SNAPSHOT.jar
  exit $LASTEXITCODE
} finally {
  foreach ($key in $saved.Keys) { [Environment]::SetEnvironmentVariable($key,$saved[$key],'Process') }
}
