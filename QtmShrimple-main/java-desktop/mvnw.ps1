param([Parameter(ValueFromRemainingArguments = $true)][string[]]$MavenArgs)
$ErrorActionPreference = 'Stop'
$version = '3.9.16'
$toolRoot = Join-Path $PSScriptRoot '.tools'
$maven = Join-Path $toolRoot "apache-maven-$version/bin/mvn.cmd"
if (-not (Test-Path -LiteralPath $maven)) {
    New-Item -ItemType Directory -Force -Path $toolRoot | Out-Null
    $archive = Join-Path $toolRoot 'maven.zip'
    $url = "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/$version/apache-maven-$version-bin.zip"
    Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $archive
    $expected = ((Invoke-WebRequest -UseBasicParsing -Uri "$url.sha512").Content.Trim() -split '\s+')[0]
    if ((Get-FileHash -LiteralPath $archive -Algorithm SHA512).Hash -ne $expected) { throw 'Maven checksum mismatch' }
    Expand-Archive -LiteralPath $archive -DestinationPath $toolRoot -Force
    Remove-Item -LiteralPath $archive
}
& $maven '-f' (Join-Path $PSScriptRoot 'pom.xml') @MavenArgs
exit $LASTEXITCODE
