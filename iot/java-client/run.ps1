$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force lib,out | Out-Null
$jar = Join-Path $PSScriptRoot 'lib/paho-1.2.5.jar'
if (!(Test-Path $jar)) {
    Invoke-WebRequest 'https://repo.maven.apache.org/maven2/org/eclipse/paho/org.eclipse.paho.client.mqttv3/1.2.5/org.eclipse.paho.client.mqttv3-1.2.5.jar' -OutFile $jar
}
& javac -encoding UTF-8 -cp $jar -d out src/BitmapCodec.java src/Main.java
if ($LASTEXITCODE -ne 0) { throw 'Java compilation failed' }
if ($args -notcontains '-BuildOnly') {
    if ($args -contains '-Wokwi') { & java -cp "out;$jar" Main --wokwi }
    else { & java -cp "out;$jar" Main }
}
