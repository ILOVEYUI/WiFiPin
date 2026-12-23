$ErrorActionPreference = 'Stop'
$classes = Join-Path $PSScriptRoot 'testBuild'
$null = New-Item -ItemType Directory -Path $classes -Force
$sources = @("$PSScriptRoot/app/src/Net.java", "$PSScriptRoot/tests/NetCheck.java", "$PSScriptRoot/tests/EmulatorArgs.java")
& javac.exe --release 11 -encoding UTF-8 -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed' }
& java.exe -cp $classes io.github.iloveyui.wifipin.NetCheck
if ($LASTEXITCODE -ne 0) { throw 'Tests failed' }

# Verify Android translations even on hosts without an Android SDK.
function Read-TranslationCatalog([string]$folder) {
    [xml]$doc = [IO.File]::ReadAllText((Join-Path $PSScriptRoot "app/res/$folder/strings.xml"))
    $result = @{}
    foreach ($entry in $doc.resources.string) {
        if ($entry.translatable -eq 'false') { continue }
        $key = $entry.GetAttribute('name')
        $value = $entry.InnerText
        if ($result.ContainsKey($key) -or [string]::IsNullOrWhiteSpace($value)) {
            throw "Duplicate or empty $folder string: $key"
        }
        if ($folder -eq 'values' -and $value -match '[\u3400-\u9fff]') {
            throw "Unexpected Chinese in English string: $key"
        }
        $result[$key] = ([regex]::Matches($value, '%\d+\$[ds]') | ForEach-Object Value | Sort-Object) -join ','
    }
    return $result
}
$default = Read-TranslationCatalog 'values'
if (!$default.Count) { throw 'Empty resource catalog' }
foreach ($folder in @('values-zh','values-b+zh+Hant')) {
    $translated = Read-TranslationCatalog $folder
    if ($translated.Count -ne $default.Count) { throw "Unexpected string count in $folder" }
    foreach ($key in $default.Keys) {
        if (!$translated.ContainsKey($key) -or $translated[$key] -cne $default[$key]) {
            throw "Missing or incompatible $folder string: $key"
        }
    }
}
foreach ($file in @('MainActivity.java','Design.java','Net.java')) {
    if ([IO.File]::ReadAllText((Join-Path $PSScriptRoot "app/src/$file")) -match '[\u3400-\u9fff]') {
        throw "Hard-coded Chinese in $file. Use Android resources."
    }
}
Write-Output "$($default.Count) localized strings checked in English, Simplified and Traditional Chinese."
