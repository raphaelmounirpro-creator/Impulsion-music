param([string[]]$Tasks = @('testDebugUnitTest', 'lintDebug', 'assembleDebug', 'assembleDebugAndroidTest'))
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $projectRoot
if (-not $env:JAVA_HOME) {
    $existingJdk = 'C:\Users\Darkmoon\Desktop\Sport\.tools\java\jdk-17.0.16+8'
    if (Test-Path -LiteralPath $existingJdk) { $env:JAVA_HOME = $existingJdk }
}
if (-not $env:ANDROID_HOME) {
    $existingSdk = 'C:\Users\Darkmoon\Desktop\Sport\.tools\sdk'
    if (Test-Path -LiteralPath $existingSdk) { $env:ANDROID_HOME = $existingSdk }
}
$env:GRADLE_USER_HOME = Join-Path $projectRoot '.tools\gradle-home'
$env:ANDROID_USER_HOME = Join-Path $projectRoot '.tools\android-user'
New-Item -ItemType Directory -Force $env:GRADLE_USER_HOME,$env:ANDROID_USER_HOME | Out-Null
$existingGradle = 'C:\Users\Darkmoon\Desktop\Sport\.tools\gradle-8.13\bin\gradle.bat'
if (Test-Path -LiteralPath $existingGradle) { & $existingGradle @Tasks --console=plain --no-daemon }
else { & .\gradlew.bat @Tasks --console=plain --no-daemon }
exit $LASTEXITCODE
