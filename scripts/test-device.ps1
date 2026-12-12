param([string]$Serial = '')
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $projectRoot
$adb = if ($env:ANDROID_HOME -and (Test-Path "$env:ANDROID_HOME\platform-tools\adb.exe")) { "$env:ANDROID_HOME\platform-tools\adb.exe" }
elseif (Test-Path 'C:\Users\Darkmoon\Desktop\Sport\.tools\sdk\platform-tools\adb.exe') { 'C:\Users\Darkmoon\Desktop\Sport\.tools\sdk\platform-tools\adb.exe' }
else { (Get-Command adb -ErrorAction Stop).Source }
$deviceArguments = @()
if ($Serial) { $deviceArguments = @('-s', $Serial) }
$abi = (& $adb @deviceArguments shell getprop ro.product.cpu.abi).Trim()
if ($abi -notin @('arm64-v8a', 'armeabi-v7a', 'x86_64')) { throw "Architecture non prise en charge : $abi" }
$info = Get-Content 'app/build/outputs/apk/debug/output-metadata.json' -Raw | ConvertFrom-Json
if ($info.applicationId -ne 'be.raph.impulsion.qa') { throw 'Recompiler la variante de test isolee avant installation.' }
& $adb @deviceArguments install -r "app/build/outputs/apk/debug/app-$abi-debug.apk"
if ($LASTEXITCODE -ne 0) { throw "Installation de l'application impossible." }
& $adb @deviceArguments install -r 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
if ($LASTEXITCODE -ne 0) { throw 'Installation des tests impossible.' }
$result = & $adb @deviceArguments shell am instrument -w -r be.raph.impulsion.qa.test/androidx.test.runner.AndroidJUnitRunner 2>&1
New-Item -ItemType Directory -Force 'output/qa' | Out-Null
$result | Out-File -FilePath 'output/qa/instrumentation.txt' -Encoding UTF8
$result | Write-Output
if (($result -join "`n") -notmatch 'OK \(\d+ tests?\)') { throw 'Les tests Android ont échoué ; consulter output/qa/instrumentation.txt.' }
