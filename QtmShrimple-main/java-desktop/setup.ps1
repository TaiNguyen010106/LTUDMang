# Run locally. This script never reads previous env files or prints supplied credentials.
param([switch]$LocalDefaults)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$destinations = @('server/.env', 'client/.env.development', 'ai-service/.env', 'java-desktop/desktop.properties')
foreach ($relative in $destinations) {
    if (Test-Path -LiteralPath (Join-Path $repo $relative)) {
        throw "File already exists: $relative. Move it to your own private backup before running setup. No file was overwritten."
    }
}
function New-Secret {
    $bytes = New-Object byte[] 48
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes); return ([BitConverter]::ToString($bytes)).Replace('-', '').ToLowerInvariant() }
    finally { $rng.Dispose() }
}
function Read-Private([string]$Prompt) {
    $secure = Read-Host $Prompt -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}
function Env-Value([string]$Value) {
    if ($Value.Contains("`n") -or $Value.Contains("`r") -or $Value.Contains("'")) { throw 'Values must be a single line without apostrophes (URL-encode URI passwords)' }
    return "'" + $Value + "'"
}
$mongo = 'mongodb://127.0.0.1:27017/shrimple'
$google = ''; $cloud = ''; $cloudKey = ''; $cloudSecret = ''; $email = ''; $emailPass = ''
if (-not $LocalDefaults) {
    Write-Host 'Only enter credentials from accounts you own. Blank Mongo uses local MongoDB.'
    $inputMongo = Read-Private 'Your MongoDB URI (blank = local)'
    if ($inputMongo) { $mongo = $inputMongo }
    $cloud = Read-Host 'Your Cloudinary cloud name (blank = configure later)'
    if ($cloud) { $cloudKey = Read-Private 'Cloudinary API key'; $cloudSecret = Read-Private 'Cloudinary API secret' }
    $google = Read-Host 'Your Google WEB OAuth client ID (blank = configure later)'
    $email = Read-Host 'Your Gmail sender address (blank = configure later)'
    if ($email) { $emailPass = Read-Private 'Gmail App Password (not your normal password)' }
}
$jwt = New-Secret
$aiKey = New-Secret
$server = @(
    'NODE_ENV=development', 'PORT=5001', 'CLIENT_ORIGINS=http://localhost:5173,http://localhost:5180',
    "MONGODB_CONNECTIONSTRING=$(Env-Value $mongo)", "ACCESS_TOKEN_SECRET=$jwt",
    'TRANSLATION_AI_URL=http://127.0.0.1:8001', "TRANSLATION_AI_KEY=$aiKey",
    "CLOUDINARY_CLOUD_NAME=$(Env-Value $cloud)", "CLOUDINARY_API_KEY=$(Env-Value $cloudKey)",
    "CLOUDINARY_API_SECRET=$(Env-Value $cloudSecret)", "GOOGLE_CLIENT_ID=$(Env-Value $google)",
    'EMAIL_SERVICE=gmail', "EMAIL_USER=$(Env-Value $email)", "EMAIL_PASS=$(Env-Value $emailPass)"
)
$client = @('VITE_API_URL=http://localhost:5001', 'VITE_SOCKET_URL=http://localhost:5001',
    'VITE_ASSET_BASE_URL=http://localhost:5001', "VITE_GOOGLE_CLIENT_ID=$(Env-Value $google)")
$ai = @("TRANSLATION_AI_KEY=$aiKey", 'WHISPER_CPP_URL=http://whisper:8080', 'QWEN_URL=http://qwen:8080')
$desktop = @('api.url=http://localhost:5001')
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($item in @(@('server/.env', $server), @('client/.env.development', $client),
                    @('ai-service/.env', $ai), @('java-desktop/desktop.properties', $desktop))) {
    [IO.File]::WriteAllLines((Join-Path $repo $item[0]), [string[]]$item[1], $utf8)
}
Write-Host 'Created four private config files. No credential values were printed.'
Write-Host 'If services were left blank, email signup/media/Google remain unconfigured. See ACCOUNTS.md.'
