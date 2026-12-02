param(
    [Parameter(Mandatory = $true)]
    [string]$ApkPath
)

$ErrorActionPreference = 'Stop'

$lineagePath = 'D:\ChesStars\app\chesstars.lineage'
$newKeystore = 'D:\ChesStars-signing\new\chesstars-release.jks'
$newAlias = 'chesstars-release'
$minSdk = 28

function Resolve-SdkRoot {
    $localProperties = Join-Path $PSScriptRoot '..\local.properties'
    if (Test-Path -LiteralPath $localProperties) {
        foreach ($line in Get-Content -LiteralPath $localProperties) {
            if ($line -match '^\s*sdk\.dir=(.*)$') {
                $value = $Matches[1].Trim().Trim([char]'"')
                $value = $value -replace '\\\\', '\'
                $value = $value -replace '\\:', ':'
                if (Test-Path -LiteralPath $value) {
                    return $value
                }
            }
        }
    }

    foreach ($name in @('ANDROID_HOME', 'ANDROID_SDK_ROOT')) {
        $value = [Environment]::GetEnvironmentVariable($name)
        if (-not [string]::IsNullOrWhiteSpace($value) -and (Test-Path -LiteralPath $value)) {
            return $value
        }
    }

    throw 'Android SDK not found. Set sdk.dir in local.properties or ANDROID_HOME / ANDROID_SDK_ROOT.'
}

function Get-LatestBuildTools([string]$sdkRoot) {
    $buildToolsRoot = Join-Path $sdkRoot 'build-tools'
    if (-not (Test-Path -LiteralPath $buildToolsRoot)) {
        throw "build-tools directory not found: $buildToolsRoot"
    }

    $latest = Get-ChildItem -LiteralPath $buildToolsRoot -Directory |
        Where-Object { $_.Name -match '^\d+(\.\d+){1,3}$' } |
        Sort-Object -Property { [version]$_.Name } -Descending |
        Select-Object -First 1

    if ($null -eq $latest) {
        throw "No versioned build-tools directory found under: $buildToolsRoot"
    }

    return $latest.FullName
}

function Assert-LastExitCode([string]$step) {
    if ($LASTEXITCODE -ne 0) {
        throw "$step failed with exit code $LASTEXITCODE"
    }
}

$sdkRoot = Resolve-SdkRoot
$buildTools = Get-LatestBuildTools $sdkRoot
$zipalign = Join-Path $buildTools 'zipalign.exe'
$apksigner = Join-Path $buildTools 'apksigner.bat'

if (-not (Test-Path -LiteralPath $zipalign)) {
    throw "zipalign not found: $zipalign"
}
if (-not (Test-Path -LiteralPath $apksigner)) {
    throw "apksigner not found: $apksigner"
}
if (-not (Test-Path -LiteralPath $lineagePath)) {
    throw "Lineage file not found: $lineagePath"
}

$resolvedApk = Resolve-Path -LiteralPath $ApkPath -ErrorAction Stop
$unsigned = $resolvedApk.Path
$apkDir = Split-Path -Parent $unsigned
$baseName = [IO.Path]::GetFileNameWithoutExtension($unsigned)
$aligned = Join-Path $apkDir ($baseName + '.aligned.apk')
$signed = Join-Path $apkDir ($baseName + '-signed.apk')

$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$reportDir = Join-Path $projectRoot 'build'
$reportPath = Join-Path $reportDir 'signing-report.txt'
New-Item -ItemType Directory -Path $reportDir -Force | Out-Null

$env:NEW_KEYSTORE = $newKeystore
$env:NEW_ALIAS = $newAlias
$passwordSet = $false

try {
    $securePassword = Read-Host 'New release keystore password' -AsSecureString
    $passwordSet = $true
    $buffer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
    try {
        $env:NEW_STORE_PASS = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($buffer)
    }
    finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($buffer)
        $securePassword.Dispose()
    }

    & $zipalign -p -f 4 $unsigned $aligned
    Assert-LastExitCode 'zipalign'

    # 默认 rotation-min-sdk-version 为 33，会让 API < 33 仍要求旧 key 出 v3 块；
    # 固定为 minSdk 后由新 key 覆盖 28+，旧 key 无需参与签名。
    & $apksigner sign `
        --ks $env:NEW_KEYSTORE `
        --ks-key-alias $env:NEW_ALIAS `
        --ks-pass env:NEW_STORE_PASS `
        --key-pass env:NEW_STORE_PASS `
        --lineage $lineagePath `
        --min-sdk-version $minSdk `
        --rotation-min-sdk-version $minSdk `
        --v1-signing-enabled false `
        --v2-signing-enabled false `
        --v3-signing-enabled true `
        --out $signed `
        $aligned
    Assert-LastExitCode 'apksigner sign'

    $verifyLines = & $apksigner verify --print-certs -v --min-sdk-version $minSdk $signed
    $verifyExitCode = $LASTEXITCODE
    foreach ($line in $verifyLines) {
        Write-Output $line
    }
    [IO.File]::WriteAllLines($reportPath, [string[]]$verifyLines, [Text.UTF8Encoding]::new($false))
    Assert-LastExitCode 'apksigner verify'

    if ($verifyExitCode -ne 0) {
        throw "apksigner verify failed with exit code $verifyExitCode"
    }

    Remove-Item -LiteralPath $aligned -Force
    Write-Output "Signed APK: $signed"
    Write-Output "Signature report: $reportPath"
}
finally {
    if ($passwordSet) {
        Remove-Item Env:NEW_STORE_PASS -ErrorAction SilentlyContinue
    }
    Remove-Item Env:NEW_KEYSTORE -ErrorAction SilentlyContinue
    Remove-Item Env:NEW_ALIAS -ErrorAction SilentlyContinue
}
