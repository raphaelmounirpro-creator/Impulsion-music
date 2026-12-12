$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$inventory = Join-Path $projectRoot 'docs\runtime-dependencies.txt'
if (-not (Test-Path -LiteralPath $inventory)) { throw 'Exécuter :app:dependencyInventory avant cet audit.' }
$rows = @('# Licences des dépendances runtime résolues', '', 'Source : métadonnées POM téléchargées depuis les dépôts Maven de la compilation. Cet inventaire couvre le runtime debug, pas tous les outils de compilation.', '', '| Artefact | Licence déclarée | Source |', '| --- | --- | --- |')
$missing = @()
foreach ($coordinate in Get-Content -LiteralPath $inventory) {
    $parts = $coordinate.Split(':')
    $names = ''
    $urls = ''
    for ($depth = 0; $depth -lt 6; $depth++) {
        $relative = 'caches\modules-2\files-2.1\' + ($parts -join '\')
        # Project Gradle home first, then the user's default one (builds without GRADLE_USER_HOME).
        $pom = @((Join-Path $projectRoot ".tools\gradle-home\$relative"), (Join-Path $env:USERPROFILE ".gradle\$relative")) |
            ForEach-Object { Get-ChildItem -LiteralPath $_ -Recurse -Filter '*.pom' -ErrorAction SilentlyContinue } | Select-Object -First 1
        if (-not $pom) { break }
        [xml]$xml = [IO.File]::ReadAllText(('\\?\' + $pom.FullName), [Text.Encoding]::UTF8)
        $licenses = $xml.SelectNodes("//*[local-name()='licenses']/*[local-name()='license']")
        $names = ($licenses | ForEach-Object { $_.SelectSingleNode("*[local-name()='name']").InnerText }) -join ', '
        $urls = ($licenses | ForEach-Object { $node = $_.SelectSingleNode("*[local-name()='url']"); if ($node) { '[licence](' + $node.InnerText + ')' } }) -join ', '
        if ($names) { break }
        $parent = $xml.SelectSingleNode("/*[local-name()='project']/*[local-name()='parent']")
        if (-not $parent) { break }
        $parts = @($parent.groupId, $parent.artifactId, $parent.version)
    }
    if (-not $names) { $names = 'À vérifier : POM sans licence disponible'; $missing += $coordinate }
    $rows += '| ' + $coordinate + ' | ' + $names + ' | ' + $urls + ' |'
}
[IO.File]::WriteAllText((Join-Path $projectRoot 'docs\RUNTIME_LICENSES.md'), ($rows -join "`n") + "`n", [Text.UTF8Encoding]::new($false))
Write-Output "Inventaire généré. Métadonnées manquantes : $($missing.Count)"
$missing | Write-Output
if ($missing.Count -gt 0) { exit 1 }
