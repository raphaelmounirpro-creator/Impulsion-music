param([string]$JavaHome = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $projectRoot
if (-not $JavaHome) { throw 'Définir JAVA_HOME vers un JDK 17.' }
$env:JAVA_HOME = $JavaHome
$env:GRADLE_USER_HOME = Join-Path $projectRoot '.tools\gradle-home'
$env:ANDROID_USER_HOME = Join-Path $projectRoot '.tools\android-user'
$secret = Join-Path $projectRoot '.tools\signing\password.dpapi'
$key = Join-Path $projectRoot '.tools\signing\pulse-release.jks'
if (-not (Test-Path -LiteralPath $key) -or -not (Test-Path -LiteralPath $secret)) { throw 'Créer la signature avec prepare-release-signing.ps1.' }
$secure = ConvertTo-SecureString ([IO.File]::ReadAllText($secret))
$pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
    $env:PULSE_RELEASE_KEYSTORE = $key
    $env:PULSE_RELEASE_STORE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    $env:PULSE_RELEASE_KEY_PASSWORD = $env:PULSE_RELEASE_STORE_PASSWORD
    $env:PULSE_RELEASE_KEY_ALIAS = 'pulse-release'
    $certificate = Join-Path $projectRoot '.tools\signing\certificate-check.der'
    & (Join-Path $JavaHome 'bin\keytool.exe') -exportcert -keystore $key -storepass:env PULSE_RELEASE_STORE_PASSWORD -alias pulse-release -file $certificate
    if ($LASTEXITCODE -ne 0) { throw 'Vérification du certificat impossible.' }
    $actual = (Get-FileHash -LiteralPath $certificate -Algorithm SHA256).Hash
    $expected = [IO.File]::ReadAllText((Join-Path $projectRoot 'docs\release-certificate-sha256.txt')).Trim()
    if ($actual -ne $expected) { throw 'La clé ne correspond pas au certificat de production attendu.' }
    & .\gradlew.bat --no-daemon --console=plain testReleaseUnitTest lintRelease assembleRelease
    if ($LASTEXITCODE -ne 0) { throw 'Validation ou compilation de production en échec.' }
    Write-Output 'APK : app/build/outputs/apk/release/app-release.apk'
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
    Remove-Item Env:PULSE_RELEASE_KEYSTORE,Env:PULSE_RELEASE_STORE_PASSWORD,Env:PULSE_RELEASE_KEY_PASSWORD,Env:PULSE_RELEASE_KEY_ALIAS -ErrorAction SilentlyContinue
}
