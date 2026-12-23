# Run in PowerShell 7 with a JDK and curl available.
$ErrorActionPreference='Stop'
function Get-VerifiedFile([string]$Url,[string]$Relative,[string]$Hash,[string]$Unpack) {
    $path=Join-Path $PSScriptRoot $Relative
    $null=New-Item -ItemType Directory -Force -Path (Split-Path -Parent $path)
    if(!(Test-Path -LiteralPath $path)) {
        & curl.exe -q -fsSL --retry 2 --max-time 300 $Url -o $path
        if($LASTEXITCODE -ne 0){throw "Download failed $Relative"}
    }
    if((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -ne $Hash) {throw "Checksum failed $Relative"}
    if($Unpack){
        [IO.Compression.ZipFile]::ExtractToDirectory($path,(Join-Path $PSScriptRoot $Unpack),$true)
    }
}
Get-VerifiedFile 'https://dl.google.com/android/repository/build-tools_r36_windows.zip' sdk/build-tools_r36_windows.zip AA1095CB14D83E483818A748A2C06FAAEB8E601561B06A356A119A1B2CA280D3 sdk
Get-VerifiedFile 'https://dl.google.com/android/repository/platform-36_r02.zip' sdk/platform-36_r02.zip 37607369A28C5B640B3A7998868D45898EBCB777565A0E85F9ACF36F29631D2E sdk
Get-VerifiedFile 'https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.3.0/annotation-1.3.0.jar' deps/annotation.jar 97DC45AFEFE3A1E421DA42B8B6E9F90491477C45FC6178203E3A5E8A05EE8553 ''
$items=@{
    aidl='33FE7191CDD69FCB66D649264F3B0C47ACB2F3D6343AFC05B98DBBFF6F221963'
    api='4DEF9BDE498EF8626614C2FC5DB9AF4749C86F16F6C33E3F5658D35E70BAB59B'
    provider='B0F18CD9812464EC171C53CAC93A819FE411718A3965C311F01EB4DE265381B3'
    shared='4659642C9339BE0A26E9C65BB8648F7AD6D8F4A465F557993CCBC78802381635'
}
foreach ($id in $items.Keys) {
    Get-VerifiedFile "https://repo.maven.apache.org/maven2/dev/rikka/shizuku/$id/13.1.5/$id-13.1.5.aar" "deps/$id.aar" $items[$id] "deps/$id"
}
