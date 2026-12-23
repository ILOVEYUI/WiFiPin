$ErrorActionPreference = 'Stop'
$classes = Join-Path $PSScriptRoot 'testBuild'
$null = New-Item -ItemType Directory -Path $classes -Force
$sources = @("$PSScriptRoot/app/src/Net.java", "$PSScriptRoot/tests/NetCheck.java", "$PSScriptRoot/tests/EmulatorArgs.java")
& javac.exe --release 11 -encoding UTF-8 -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed' }
& java.exe -cp $classes io.github.iloveyui.wifipin.NetCheck
if ($LASTEXITCODE -ne 0) { throw 'Tests failed' }
