#requires -Version 5.1
<#
.SYNOPSIS
  Тесты ядра (:core:test) и сборка debug-APK (:app:assembleDebug). Окружение (JAVA_HOME, ANDROID_HOME) задаётся
  только для этого процесса, системные настройки не меняются.
.EXAMPLE
  .\tools\build.ps1              # тесты + APK
  .\tools\build.ps1 -SkipTests   # только APK
#>
[CmdletBinding()]
param([switch]$SkipTests, [switch]$Clean)

. "$PSScriptRoot\common.ps1"

$jdk = Find-Jdk
if (-not $jdk) { Write-Bad "JDK 17+ не найден. Запустите .\tools\doctor.ps1"; exit 1 }
$sdk = Find-AndroidSdk
if (-not $sdk) { Write-Bad "Android SDK не найден. Запустите .\tools\doctor.ps1"; exit 1 }
$env:JAVA_HOME = $jdk.Home
$env:ANDROID_HOME = $sdk
$env:ANDROID_SDK_ROOT = $sdk
Write-Info "JDK $($jdk.Major): $($jdk.Home)"
Write-Info "SDK: $sdk"

$gradlew = Join-Path $script:ProjectRoot 'gradlew.bat'
if (-not (Test-Path $gradlew)) { Write-Bad "Нет gradlew.bat в $script:ProjectRoot"; exit 1 }

function Invoke-Gradle {
    param([string[]]$GradleArgs)
    Write-Host ">> gradlew $($GradleArgs -join ' ')" -ForegroundColor Cyan
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'      # Gradle пишет часть обычных сообщений в stderr
    try { & $gradlew --console=plain @GradleArgs; $code = $LASTEXITCODE }
    finally { $ErrorActionPreference = $old }
    if ($code -ne 0) { Write-Bad "Gradle завершился с кодом $code"; exit $code }
}

Push-Location $script:ProjectRoot
try {
    if ($Clean) { Invoke-Gradle @('clean') }
    if (-not $SkipTests) { Invoke-Gradle @(':core:test') ; Write-Ok "Тесты ядра прошли" }
    Invoke-Gradle @(':app:assembleDebug')
} finally { Pop-Location }

if (Test-Path $script:ApkPath) {
    $kb = [math]::Round((Get-Item $script:ApkPath).Length / 1KB)
    Write-Ok "APK готов: $script:ApkPath ($kb КБ)"
    Write-Info "Дальше: .\tools\install.ps1"
} else { Write-Bad "Сборка завершилась, но APK не найден: $script:ApkPath"; exit 1 }
