<#
.SYNOPSIS
  Creates the DailyMarket DM 2.0 databases (one per service) and applies
  the versioned migrations in this folder. Safe to re-run: only new
  migrations are applied, and a changed migration that was already
  applied stops the run.

.EXAMPLE
  .\database\setup.ps1
  .\database\setup.ps1 -Port 5433 -AdminUser postgres
  .\database\setup.ps1 -Services order,payment -Reset     # drop and rebuild just these two
  .\database\setup.ps1 -LoadSampleData                    # also load 3-5 test rows per table
  .\database\setup.ps1 -LoadDemoData                      # also load the prototype's full catalogue, stock and reviews

.NOTES
  For each service <svc> it creates:
    database  dm_<svc>
    role      dm_<svc>        owns the schema; used for migrations (Flyway)
    role      dm_<svc>_app    runtime role for the Spring Boot service: DML only,
                              no UPDATE/DELETE on append-only tables, with
                              statement/lock/idle timeouts.
  New role passwords are random and written to database\.env.local
  (git-ignored). Existing roles keep their passwords unless -RotatePasswords.
  The admin password is read from PGPASSWORD, or asked for once.
#>
[CmdletBinding()]
param(
  [string]   $DbHost = 'localhost',
  [int]      $Port = 5432,
  [string]   $AdminUser = 'postgres',
  [string[]] $Services = @('identity','customer','catalog','content','pricing','inventory','order','payment','loyalty','delivery','review','care','notification','audit'),
  [switch]   $Reset,
  [switch]   $RotatePasswords,
  [switch]   $LoadSampleData,
  [switch]   $LoadDemoData,
  [string]   $PsqlPath
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

# ---------- locate psql ----------
if (-not $PsqlPath) {
  $cmd = Get-Command psql -ErrorAction SilentlyContinue
  if ($cmd) { $PsqlPath = $cmd.Source }
  else {
    $found = Get-ChildItem 'C:\Program Files\PostgreSQL\*\bin\psql.exe' -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1
    if ($found) { $PsqlPath = $found.FullName }
  }
}
if (-not $PsqlPath -or -not (Test-Path $PsqlPath)) { throw 'psql not found. Install PostgreSQL client tools or pass -PsqlPath.' }

# ---------- admin password (never written anywhere) ----------
if (-not $env:PGPASSWORD) {
  $sec = Read-Host -AsSecureString "Password for PostgreSQL user '$AdminUser' on ${DbHost}:$Port (leave empty for trust/pgpass)"
  $plain = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))
  if ($plain) { $env:PGPASSWORD = $plain }
}
$env:PGCLIENTENCODING = 'UTF8'

function Invoke-Psql {
  param([string]$Database, [string]$Sql, [string[]]$Files, [switch]$Single, [switch]$Scalar)
  $pargs = @('-h', $DbHost, '-p', "$Port", '-U', $AdminUser, '-d', $Database, '-X', '-q', '-v', 'ON_ERROR_STOP=1')
  if ($Single) { $pargs += '-1' }
  if ($Scalar) { $pargs += @('-t', '-A') }
  # Windows PowerShell turns any native stderr line (even a NOTICE) into an
  # error record; judge success by psql's exit code instead.
  $prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try {
    if ($Files) {
      foreach ($f in $Files) { $pargs += @('-f', $f) }
      $out = & $PsqlPath @pargs 2>&1
    } else {
      $out = $Sql | & $PsqlPath @pargs 2>&1        # SQL via stdin: secrets never appear on a command line
    }
    $code = $LASTEXITCODE
  } finally { $ErrorActionPreference = $prev }
  $lines = @($out | ForEach-Object { "$_" })
  if ($code -ne 0) { throw "psql failed on $Database`n$($lines -join "`n")" }
  return @($lines | Where-Object { $_ -notmatch '^(NOTICE|WARNING|psql:.*NOTICE):?' })
}

function New-Secret {
  $bytes = New-Object byte[] 24
  [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
  return ([Convert]::ToBase64String($bytes) -replace '[^A-Za-z0-9]', '').Substring(0, 28)
}

function Get-Version([string]$name) { if ($name -match '^V(\d+)__') { return [int]$Matches[1] } else { throw "Bad migration name: $name" } }

$envFile = Join-Path $root '.env.local'
$envLines = @{}
if (Test-Path $envFile) {
  Get-Content $envFile | Where-Object { $_ -match '^\s*([A-Z0-9_]+)=(.*)$' } | ForEach-Object { $envLines[$Matches[1]] = $Matches[2] }
}

$commonDir = Join-Path $root 'common'
$tmpDir = Join-Path ([IO.Path]::GetTempPath()) ('dm-db-setup-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

try {
  # Connectivity check
  $ver = Invoke-Psql -Database 'postgres' -Sql 'SHOW server_version;' -Scalar
  Write-Host "Connected to PostgreSQL $($ver | Select-Object -First 1) at ${DbHost}:$Port as $AdminUser"
  $verNum = [int]((Invoke-Psql -Database 'postgres' -Sql 'SHOW server_version_num;' -Scalar) -join '')
  if ($verNum -lt 170000) { throw 'PostgreSQL 17 or newer is required (identity columns on partitioned tables, UNIQUE NULLS NOT DISTINCT).' }

  foreach ($svc in $Services) {
    $svcDir = Join-Path $root $svc
    if (-not (Test-Path $svcDir)) { throw "Unknown service '$svc' (no folder $svcDir)" }
    $db = "dm_$svc"; $owner = "dm_$svc"; $app = "dm_${svc}_app"
    $KEY = $svc.ToUpper()
    Write-Host ''
    Write-Host "== $db" -ForegroundColor Cyan

    # ---- roles ----
    $roleExists = { param($r) ((Invoke-Psql -Database 'postgres' -Sql "SELECT 1 FROM pg_roles WHERE rolname = '$r';" -Scalar) -join '') -eq '1' }
    foreach ($pair in @(@($owner, "DM_${KEY}_OWNER"), @($app, "DM_${KEY}_APP"))) {
      $role = $pair[0]; $envKey = $pair[1]
      $exists = & $roleExists $role
      if (-not $exists -or $RotatePasswords) {
        $pw = New-Secret
        $verb = if ($exists) { 'ALTER' } else { 'CREATE' }
        Invoke-Psql -Database 'postgres' -Sql "$verb ROLE $role LOGIN PASSWORD '$pw';" | Out-Null
        $envLines["${envKey}_PASSWORD"] = $pw
        Write-Host ("  role $role " + $(if ($exists) { 'password rotated' } else { 'created' }))
      }
      $envLines["${envKey}_USER"] = $role
    }
    # admin must be able to SET ROLE to the owner (no-op for superusers)
    Invoke-Psql -Database 'postgres' -Sql "DO `$`$ BEGIN IF NOT pg_has_role(current_user, '$owner', 'MEMBER') THEN EXECUTE 'GRANT $owner TO ' || quote_ident(current_user); END IF; END `$`$;" | Out-Null
    Invoke-Psql -Database 'postgres' -Sql @"
ALTER ROLE $app SET statement_timeout = '5s';
ALTER ROLE $app SET lock_timeout = '2s';
ALTER ROLE $app SET idle_in_transaction_session_timeout = '30s';
ALTER ROLE $app SET timezone = 'UTC';
ALTER ROLE $owner SET timezone = 'UTC';
"@ | Out-Null

    # ---- database ----
    if ($Reset) {
      Invoke-Psql -Database 'postgres' -Sql "DROP DATABASE IF EXISTS $db WITH (FORCE);" | Out-Null
      Write-Host '  dropped (reset)'
    }
    $initSql = @"
ALTER SCHEMA public OWNER TO $owner;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
SET ROLE $owner;
CREATE TABLE schema_migrations (
  version     integer      PRIMARY KEY,
  script      text         NOT NULL,
  checksum    text         NOT NULL,
  applied_by  text         NOT NULL DEFAULT current_user,
  applied_at  timestamptz  NOT NULL DEFAULT now()
);
"@
    $dbExists = ((Invoke-Psql -Database 'postgres' -Sql "SELECT 1 FROM pg_database WHERE datname = '$db';" -Scalar) -join '') -eq '1'
    if (-not $dbExists) {
      Invoke-Psql -Database 'postgres' -Sql "CREATE DATABASE $db OWNER $owner ENCODING 'UTF8' TEMPLATE template0;" | Out-Null
      Invoke-Psql -Database 'postgres' -Sql "REVOKE ALL ON DATABASE $db FROM PUBLIC; GRANT CONNECT, TEMPORARY ON DATABASE $db TO $app;" | Out-Null
      Invoke-Psql -Database $db -Sql $initSql | Out-Null
      Write-Host '  database created'
    } else {
      # a database made by something else (or by the earlier draft of this schema) has no migration history
      $hasHistory = ((Invoke-Psql -Database $db -Sql "SELECT to_regclass('public.schema_migrations') IS NOT NULL;" -Scalar) -join '') -eq 't'
      if (-not $hasHistory) {
        $existing = [int]((Invoke-Psql -Database $db -Sql "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'public' AND c.relkind IN ('r','p','v');" -Scalar) -join '')
        if ($existing -gt 0) {
          throw "$db already exists with $existing tables/views but no schema_migrations history, probably from the earlier draft of this schema. Re-run with -Reset to drop and rebuild it (this deletes the data in it)."
        }
        Invoke-Psql -Database 'postgres' -Sql "ALTER DATABASE $db OWNER TO $owner; REVOKE ALL ON DATABASE $db FROM PUBLIC; GRANT CONNECT, TEMPORARY ON DATABASE $db TO $app;" | Out-Null
        Invoke-Psql -Database $db -Sql $initSql | Out-Null
        Write-Host '  existing empty database adopted'
      }
    }

    # ---- migrations: common V1 + service V2.. in version order ----
    $files = @(Get-ChildItem $commonDir -Filter 'V*__*.sql') + @(Get-ChildItem $svcDir -Filter 'V*__*.sql') |
             Sort-Object { Get-Version $_.Name }
    $dupes = $files | Group-Object { Get-Version $_.Name } | Where-Object Count -gt 1
    if ($dupes) { throw "Duplicate migration versions in $svc : $($dupes.Name -join ', ')" }

    $applied = @{}
    Invoke-Psql -Database $db -Sql 'SELECT version || ''|'' || checksum FROM schema_migrations;' -Scalar |
      Where-Object { $_ -match '^(\d+)\|(.+)$' } | ForEach-Object { $applied[[int]$Matches[1]] = $Matches[2] }

    foreach ($f in $files) {
      $v = Get-Version $f.Name
      $sum = (Get-FileHash $f.FullName -Algorithm SHA256).Hash.ToLower()
      if ($applied.ContainsKey($v)) {
        if ($applied[$v] -ne $sum) { throw "$db V$v ($($f.Name)) changed after it was applied. Add a new migration instead of editing it." }
        continue
      }
      $pre = Join-Path $tmpDir "pre_${svc}_$v.sql"; $post = Join-Path $tmpDir "post_${svc}_$v.sql"
      Set-Content -Path $pre  -Value "SET ROLE $owner;" -Encoding ASCII
      Set-Content -Path $post -Value "INSERT INTO schema_migrations (version, script, checksum) VALUES ($v, '$($f.Name)', '$sum');" -Encoding ASCII
      Invoke-Psql -Database $db -Files @($pre, $f.FullName, $post) -Single | Out-Null   # one transaction per migration
      Write-Host "  applied $($f.Name)"
    }

    # ---- runtime grants (re-applied every run so new tables are covered) ----
    Invoke-Psql -Database $db -Sql "SET ROLE $owner; SELECT ensure_partitions(); SELECT apply_app_grants('$app'); GRANT SELECT ON schema_migrations TO $app;" | Out-Null
    $tables = (Invoke-Psql -Database $db -Sql "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'public' AND c.relkind IN ('r','p') AND NOT c.relispartition AND c.relname <> 'schema_migrations';" -Scalar) -join ''
    $views = (Invoke-Psql -Database $db -Sql "SELECT count(*) FROM pg_views WHERE schemaname = 'public';" -Scalar) -join ''
    Write-Host "  ready: $tables tables, $views views"

    # ---- optional data sets (load-once: re-running never overwrites existing rows) ----
    $sets = @()
    if ($LoadSampleData) { $sets += @{ Name = 'sample'; File = (Join-Path $root "seed\sample\$svc.sql") } }
    if ($LoadDemoData)   { $sets += @{ Name = 'demo';   File = (Join-Path $root "seed\demo\$svc.sql") } }
    foreach ($set in $sets) {
      if (-not (Test-Path $set.File)) { continue }
      $pre = Join-Path $tmpDir "$($set.Name)_pre_$svc.sql"
      $preSql = @("SET ROLE $owner;")
      if ($set.Name -eq 'demo' -and $svc -ne 'catalog') {
        # demo stock and reviews point at catalogue rows: hand them the catalogue's ids by slug.
        # Every product is mapped, not only source = 'demo': with -LoadSampleData too, a few sample
        # products already hold a demo slug (the demo row is then skipped), and the demo stock and
        # reviews for that slug belong to the sample product.
        $map = Invoke-Psql -Database 'dm_catalog' -Scalar -Sql "SELECT format('(%L,%L,%s,%s)', p.slug, v.code, p.id, coalesce(v.id::text,'NULL')) FROM products p LEFT JOIN product_variants v ON v.product_id = p.id;"
        if (-not $map) { throw "Load the demo catalogue first (dm_catalog has no demo products)." }
        $preSql += 'CREATE TEMP TABLE catalog_ids (product_slug text, variant_code text, product_id bigint, variant_id bigint) ON COMMIT DROP;'
        $preSql += 'INSERT INTO catalog_ids VALUES ' + (($map | Where-Object { $_ }) -join ',') + ';'
      }
      [IO.File]::WriteAllLines($pre, $preSql, (New-Object Text.UTF8Encoding $false))
      Invoke-Psql -Database $db -Files @($pre, $set.File) -Single | Out-Null
      Write-Host "  $($set.Name) data loaded"
    }

    $envLines["DM_${KEY}_DB_URL"] = "jdbc:postgresql://${DbHost}:$Port/$db"
  }

  # ---- local credentials file for the Spring Boot services ----
  $keys = $envLines.Keys | Sort-Object
  $content = @('# Generated by database/setup.ps1. Local development credentials. Do not commit.') + ($keys | ForEach-Object { "$_=$($envLines[$_])" })
  Set-Content -Path $envFile -Value $content -Encoding ASCII
  Write-Host ''
  Write-Host "Done. Connection settings and role passwords: $envFile" -ForegroundColor Green
}
finally {
  Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
}
