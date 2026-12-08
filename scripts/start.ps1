param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $projectRoot
try {
    $envFile = Join-Path $projectRoot '.env'
    if (Test-Path -LiteralPath $envFile) {
        foreach ($line in Get-Content -LiteralPath $envFile -Encoding UTF8) {
            $text = $line.Trim()
            if (!$text -or $text.StartsWith('#')) { continue }
            $parts = $text.Split('=', 2)
            if ($parts.Length -ne 2 -or $parts[0] -notmatch '^(AI_[A-Z_]+|APP_[A-Z_]+|DB_[A-Z_]+|COOKIE_SECURE|PORT)$') {
                throw 'Invalid .env key; see .env.example for supported configuration.'
            }
            $value = $parts[1].Trim()
            if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {
                $value = $value.Substring(1, $value.Length - 2)
            }
            [Environment]::SetEnvironmentVariable($parts[0], $value, 'Process')
        }
    }
    if (!$SkipBuild) {
        & mvn.cmd -B -ntp '-DskipTests' package
        if ($LASTEXITCODE -ne 0) { throw 'Maven build failed.' }
    }
    $jar = Join-Path $projectRoot 'target/ai-meeting-0.1.0.jar'
    if (!(Test-Path -LiteralPath $jar)) { throw 'Application JAR not found. Run without -SkipBuild first.' }
    & java -jar $jar
    if ($LASTEXITCODE -ne 0) { throw 'Application exited with an error.' }
} finally { Pop-Location }
