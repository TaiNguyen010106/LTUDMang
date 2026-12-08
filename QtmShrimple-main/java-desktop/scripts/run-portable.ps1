$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    & java -jar shrimple-desktop-1.0.0.jar
}
finally { Pop-Location }
