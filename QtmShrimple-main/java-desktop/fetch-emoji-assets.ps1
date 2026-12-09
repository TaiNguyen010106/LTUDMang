# Maintainer utility only. The application reads bundled assets and never downloads emoji at runtime.
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$source = 'https://cdn.jsdelivr.net/gh/twitter/twemoji@v14.0.2/'
$destination = Join-Path $PSScriptRoot 'src/main/resources/emoji'
$java = [IO.File]::ReadAllText((Join-Path $PSScriptRoot 'src/main/java/vn/shrimple/desktop/ChatEmoji.java'))
$palette = [regex]::Match($java, 'String\[\] EMOJIS = \{([\s\S]*?)\};').Groups[1].Value
$names = foreach ($match in [regex]::Matches($palette, '"([^"]+)"')) {
    $value = $match.Groups[1].Value
    $points = for ($index = 0; $index -lt $value.Length; $index++) {
        $point = [char]::ConvertToUtf32($value, $index)
        if ([char]::IsHighSurrogate($value[$index])) { $index++ }
        if ($point -ne 0xFE0F) { $point.ToString('x') }
    }
    ($points -join '-') + '.png'
}
$names = @($names | Sort-Object -Unique)
if ($names.Count -ne 48) { throw 'Unexpected palette size; review asset list first.' }
New-Item -ItemType Directory -Force -Path $destination | Out-Null
$hashes = foreach ($name in $names) {
    $path = Join-Path $destination $name
    Invoke-WebRequest -UseBasicParsing -Uri ($source + 'assets/72x72/' + $name) -OutFile $path
    $bytes = [IO.File]::ReadAllBytes($path)
    if ($bytes.Length -lt 8 -or [BitConverter]::ToString($bytes, 0, 8) -ne '89-50-4E-47-0D-0A-1A-0A') { throw ('Invalid PNG: ' + $name) }
    (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant() + '  ' + $name
}
Invoke-WebRequest -UseBasicParsing -Uri ($source + 'LICENSE-GRAPHICS') -OutFile (Join-Path $destination 'LICENSE-GRAPHICS.txt')
[IO.File]::WriteAllText((Join-Path $destination 'SHA256SUMS.txt'), ($hashes -join "`n") + "`n", (New-Object Text.UTF8Encoding($false)))
Write-Output ('Downloaded ' + $names.Count + ' palette PNG assets, license and SHA-256 manifest.')
