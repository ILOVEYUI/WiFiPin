param([string]$SigningDir = "")
$ErrorActionPreference = 'Stop'
$base=$PSScriptRoot
$bt=Join-Path $base 'sdk\android-16'
$android=Join-Path $base 'sdk\android-36\android.jar'
$libs=@('api','provider','shared','aidl') | ForEach-Object { "$base\deps\$_\classes.jar" }
$build=Join-Path $base ('build/' + [guid]::NewGuid().ToString('N'))
Write-Output "Build directory $build"
$cp=(@($android,"$base\deps\annotation.jar")+$libs) -join ';'
function Run-Step { $cmd,$rest=$args; & $cmd @rest; if($LASTEXITCODE -ne 0){throw "Build failed: $cmd"} }
$null=New-Item -ItemType Directory -Path "$build\classes","$build\dex" -Force
Run-Step "$bt\aapt2.exe" compile --dir "$base\app\res" -o "$build\resources.zip"
Run-Step "$bt\aapt2.exe" link -o "$build\raw.apk" --manifest "$base\app\AndroidManifest.xml" -I $android --min-sdk-version 30 --target-sdk-version 36 --java "$build\generated" "$build\resources.zip"
$sources=@(Get-ChildItem -Path "$base\app\src\*.java" -File | Select-Object -ExpandProperty FullName)
$sources+=@(Get-ChildItem -LiteralPath "$build\generated" -Recurse -Filter R.java -File | Select-Object -ExpandProperty FullName)
Run-Step javac.exe -J-Xmx192m '-J-Duser.language=en' -encoding UTF-8 --release 11 '-proc:none' '-g:lines,source' -classpath $cp -d "$build\classes" @sources
Run-Step jar.exe --create --file "$build\classes.jar" -C "$build\classes" .
Run-Step java.exe -Xmx224m -cp "$bt\lib\d8.jar"  'com.android.tools.r8.D8' --min-api 30 --release --lib $android --classpath "$base\deps\annotation.jar" --output "$build\dex" "$build\classes.jar" @libs
$archive=[IO.Compression.ZipFile]::Open("$build\raw.apk",[IO.Compression.ZipArchiveMode]::Update)
try { $null=[IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,"$build\dex\classes.dex",'classes.dex',[IO.Compression.CompressionLevel]::Optimal)
$null=[IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,"$base\deps\Shizuku-LICENSE.txt",'assets/Shizuku-LICENSE.txt',[IO.Compression.CompressionLevel]::Optimal) }finally{ $archive.Dispose() }
Run-Step "$bt\zipalign.exe" -f -p 4 "$build\raw.apk" "$build\aligned.apk"
$k = if ($SigningDir) { [IO.Path]::GetFullPath($SigningDir) } else { Join-Path $base "signing" }
$null=New-Item -ItemType Directory -Path $k -Force
if ((Test-Path -LiteralPath "$k\app.p12") -ne (Test-Path -LiteralPath "$k\build.pass")) {
  throw "Signing files must be kept as a pair. Restore the missing file or explicitly use a new directory."
}
if (!(Test-Path -LiteralPath "$k\app.p12")) {
  $bytes=New-Object byte[] 32
  [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
  $env:LOCAL_PIN_SIGN=[Convert]::ToBase64String($bytes)
  [IO.File]::WriteAllText("$k\build.pass",$env:LOCAL_PIN_SIGN)
  Run-Step keytool.exe -genkeypair -alias access -storetype PKCS12 -keystore "$k\app.p12" '-storepass:env' LOCAL_PIN_SIGN -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 12000 -dname 'CN=WiFiPin Android'
} else { $env:LOCAL_PIN_SIGN=[IO.File]::ReadAllText("$k\build.pass") }
try {
  Run-Step java.exe -Xmx192m -jar "$bt\lib\apksigner.jar" sign --ks "$k\app.p12" --ks-key-alias access --ks-pass env:LOCAL_PIN_SIGN --v4-signing-enabled false --out "$build\WiFiPin.apk" "$build\aligned.apk"
} finally {$env:LOCAL_PIN_SIGN=$null}
Run-Step java.exe -Xmx192m -jar "$bt\lib\apksigner.jar" verify --verbose --print-certs "$build\WiFiPin.apk"
Run-Step "$bt\zipalign.exe" -c 4 "$build\WiFiPin.apk"


Copy-Item -LiteralPath "$build\WiFiPin.apk" -Destination "$base\build\WiFiPin.apk" -Force
