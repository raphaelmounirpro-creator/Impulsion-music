param([string]$JavaHome = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (-not $JavaHome) { throw 'Définir JAVA_HOME vers un JDK 17.' }
$key = Join-Path $projectRoot '.tools\signing\pulse-release.jks'
$secret = Join-Path $projectRoot '.tools\signing\password.dpapi'
$directory = Join-Path $projectRoot '.tools\signing-recovery'
$destination = Join-Path $directory 'pulse-release-recovery.p12'
if (Test-Path -LiteralPath $destination) { throw 'Une sauvegarde existe déjà ; elle ne sera pas remplacée.' }
New-Item -ItemType Directory -Force $directory | Out-Null
$recovery = Read-Host 'Choisir un mot de passe de récupération (12 caractères minimum)' -AsSecureString
$sourceSecret = ConvertTo-SecureString ([IO.File]::ReadAllText($secret))
$sourcePointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sourceSecret)
$recoveryPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($recovery)
try {
    $env:PULSE_SOURCE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($sourcePointer)
    $env:PULSE_RECOVERY_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($recoveryPointer)
    if ($env:PULSE_RECOVERY_PASSWORD.Length -lt 12) { throw 'Mot de passe trop court.' }
    & (Join-Path $JavaHome 'bin\keytool.exe') -importkeystore -noprompt -srckeystore $key -srcalias pulse-release -srcstorepass:env PULSE_SOURCE_PASSWORD -srckeypass:env PULSE_SOURCE_PASSWORD -destkeystore $destination -deststoretype PKCS12 -destalias pulse-release -deststorepass:env PULSE_RECOVERY_PASSWORD -destkeypass:env PULSE_RECOVERY_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw 'Export de récupération impossible.' }
    Write-Output "Copier hors de ce PC le fichier : $destination"
    Write-Output 'Conserver le mot de passe séparément. Ne jamais publier ce fichier dans GitHub.'
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($sourcePointer)
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($recoveryPointer)
    Remove-Item Env:PULSE_SOURCE_PASSWORD,Env:PULSE_RECOVERY_PASSWORD -ErrorAction SilentlyContinue
}
