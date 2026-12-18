#requires -Version 5.1
<#
.SYNOPSIS
  Показывает установленные пакеты SDK. С флагами — принимает лицензии и/или ставит нужные пакеты.
  Лицензии принимаются ТОЛЬКО с явным флагом -AcceptLicenses (это юридическое согласие от вашего имени).
  Пишет только в папку Android SDK.
.EXAMPLE
  .\tools\setup-sdk.ps1                              # только список установленного
  .\tools\setup-sdk.ps1 -AcceptLicenses -Install     # принять лицензии и поставить platform-tools, android-36, build-tools 36.0.0
#>
[CmdletBinding()]
param([switch]$AcceptLicenses, [switch]$Install)

. "$PSScriptRoot\common.ps1"

$jdk = Find-Jdk
if (-not $jdk) { Write-Bad "JDK 17+ не найден (см. .\tools\doctor.ps1)"; exit 1 }
$sdk = Find-AndroidSdk
if (-not $sdk) { Write-Bad "Android SDK не найден (см. .\tools\doctor.ps1)"; exit 1 }
$sm = Find-SdkManager $sdk
if (-not $sm) { Write-Bad "sdkmanager не найден: Android Studio → SDK Manager → SDK Tools → Android SDK Command-line Tools (latest)"; exit 1 }

$env:JAVA_HOME = $jdk.Home
Write-Info "SDK: $sdk"

if (-not $AcceptLicenses -and -not $Install) {
    Write-Host "Установлено сейчас (только чтение):" -ForegroundColor Cyan
    & $sm "--sdk_root=$sdk" --list_installed
    exit 0
}

if ($AcceptLicenses) {
    Write-Warn2 "Вы приняли лицензии Android SDK флагом -AcceptLicenses."
    1..80 | ForEach-Object { 'y' } | & $sm "--sdk_root=$sdk" --licenses | Out-Null
    Write-Ok "Лицензии обработаны"
}
if ($Install) {
    & $sm "--sdk_root=$sdk" 'platform-tools' 'platforms;android-36' 'build-tools;36.0.0'
    if ($LASTEXITCODE -ne 0) { Write-Bad "sdkmanager завершился с кодом $LASTEXITCODE"; exit 1 }
    Write-Ok "Пакеты установлены"
}
