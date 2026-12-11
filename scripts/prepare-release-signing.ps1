param([string]$JavaHome = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not $JavaHome) { throw 'Définir JAVA_HOME vers un JDK 17.' }
$directory = Join-Path $projectRoot '.tools\signing'
New-Item -ItemType Directory -Force $directory | Out-Null
$key = Join-Path $directory 'pulse-release.jks'
$secret = Join-Path $directory 'password.dpapi'
if ((Test-Path -LiteralPath $key) -or (Test-Path -LiteralPath $secret)) { throw 'Une signature existe déjà. Aucun fichier ne sera remplacé.' }
$random = [byte[]]::new(32)
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($random) } finally { $rng.Dispose() }
$password = [Convert]::ToBase64String($random)
$env:PULSE_KEYTOOL_PASSWORD = $password
try {
    & (Join-Path $JavaHome 'bin\keytool.exe') -genkeypair -keystore $key -storetype JKS -storepass:env PULSE_KEYTOOL_PASSWORD -keypass:env PULSE_KEYTOOL_PASSWORD -alias pulse-release -dname 'CN=Pulse Music' -keyalg RSA -keysize 3072 -validity 10000
    if ($LASTEXITCODE -ne 0) { throw 'Création de la clé impossible.' }
    $protected = ConvertTo-SecureString -String $password -AsPlainText -Force | ConvertFrom-SecureString
    [IO.File]::WriteAllText($secret,$protected)
    $certificate = Join-Path $directory 'certificate.der'
    & (Join-Path $JavaHome 'bin\keytool.exe') -exportcert -keystore $key -storepass:env PULSE_KEYTOOL_PASSWORD -alias pulse-release -file $certificate
    if ($LASTEXITCODE -ne 0) { throw 'Export du certificat public impossible.' }
    $fingerprint = (Get-FileHash -LiteralPath $certificate -Algorithm SHA256).Hash
    [IO.File]::WriteAllText((Join-Path $projectRoot 'docs\release-certificate-sha256.txt'), $fingerprint + "`n", [Text.UTF8Encoding]::new($false))
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent().Name
    & icacls.exe $directory /inheritance:r /grant:r "${identity}:(OI)(CI)F" 'SYSTEM:(OI)(CI)F' | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Vérifier les permissions du dossier de signature.' }
    Write-Output 'Clé de production créée localement. Mot de passe chiffré avec Windows DPAPI pour le compte courant.'
    Write-Output 'Avant toute distribution, suivre docs/PRODUCTION.md pour sauvegarder la clé et prévoir une récupération indépendante de ce PC.'
} finally { Remove-Item Env:PULSE_KEYTOOL_PASSWORD -ErrorAction SilentlyContinue; $password = $null }
