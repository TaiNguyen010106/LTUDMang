$ErrorActionPreference = "Stop"
$projectDir = Split-Path -Parent $PSScriptRoot
Set-Location $projectDir

# Tu dong khoi chay NPT API Server (cong 5001) neu chua chay va co Node.js
$apiScript = Join-Path $projectDir "server-addon\npt-api-server.js"
if (Test-Path -LiteralPath $apiScript) {
    $port5001 = Get-NetTCPConnection -LocalPort 5001 -State Listen -ErrorAction SilentlyContinue
    if (-not $port5001) {
        $nodeCmd = Get-Command node -ErrorAction SilentlyContinue
        if ($nodeCmd) {
            Start-Process -FilePath $nodeCmd.Source -ArgumentList "`"$apiScript`"" -WorkingDirectory $projectDir -WindowStyle Hidden
            Start-Sleep -Milliseconds 400
        }
    }
}

$builtJar = Join-Path $projectDir "target\npt-browser-1.3.0-all.jar"
$releaseJar = Join-Path $projectDir "release\npt-browser-1.3.0-all.jar"

if (Test-Path -LiteralPath $builtJar) {
    $jar = $builtJar
} elseif (Test-Path -LiteralPath $releaseJar) {
    $jar = $releaseJar
} else {
    & (Join-Path $projectDir "mvnw.cmd") clean package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    $jar = $builtJar
}

$configArgument = "-Dnpt.config=config/application.properties"
& java "-Dfile.encoding=UTF-8" $configArgument -jar $jar
