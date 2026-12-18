#requires -Version 5.1
<#
.SYNOPSIS
  Установка debug-APK на часы по Wi-Fi (adb) и запуск. Ничего не удаляет: при конфликте подписи только подскажет команду.
.EXAMPLE
  # первый раз (сопряжение + подключение), потом APK ставится сам:
  .\tools\install.ps1 -Pair 192.168.1.50:41234 -Code 123456 -Connect 192.168.1.50:37099
  # дальше достаточно:
  .\tools\install.ps1 -Connect 192.168.1.50:37099
  .\tools\install.ps1 -Build -Logcat     # собрать, поставить, запустить и показывать лог приложения
#>
[CmdletBinding()]
param(
    [string]$Pair,        # ip:порт со страницы «Подключить новое устройство» (сопряжение)
    [string]$Code,        # шестизначный код сопряжения
    [string]$Connect,     # ip:порт с главной страницы «Отладка по Wi-Fi»
    [string]$Serial,      # если подключено несколько устройств
    [string]$Apk,
    [switch]$Build,       # сначала запустить tools\build.ps1
    [switch]$NoLaunch,
    [switch]$Logcat       # после запуска показывать лог (тег Labyrinth), Ctrl+C — выход
)

. "$PSScriptRoot\common.ps1"
if (-not $Apk) { $Apk = $script:ApkPath }

if ($Build) {
    & "$PSScriptRoot\build.ps1"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

$sdk = Find-AndroidSdk
$adb = Find-Adb $sdk
if (-not $adb) { Write-Bad "adb не найден. Запустите .\tools\doctor.ps1"; exit 1 }
if (-not (Test-Path $Apk)) { Write-Bad "Нет APK: $Apk — сначала .\tools\build.ps1"; exit 1 }

if ($Pair) {
    if (-not $Code) { Write-Bad "Для -Pair нужен -Code (шестизначный код с часов)"; exit 1 }
    Write-Host ">> adb pair $Pair" -ForegroundColor Cyan
    (Invoke-Native $adb @('pair', $Pair, $Code)).Output | ForEach-Object { Write-Host $_ }
}
if ($Connect) {
    Write-Host ">> adb connect $Connect" -ForegroundColor Cyan
    (Invoke-Native $adb @('connect', $Connect)).Output | ForEach-Object { Write-Host $_ }
}

$devs = @(Get-AdbDevices $adb)
$ready = @($devs | Where-Object { $_.State -eq 'device' })
if ($ready.Count -eq 0) {
    Write-Bad "Нет готовых устройств."
    foreach ($d in $devs) { Write-Info "$($d.Serial): $($d.State)" }
    if ($devs | Where-Object { $_.State -eq 'unauthorized' }) { Write-Info "Состояние unauthorized: на часах появится запрос «Разрешить отладку?» — подтвердите его и запустите скрипт снова." }
    Write-Info "Часы: Настройки → Для разработчиков → Отладка по Wi-Fi → «Подключить новое устройство»."
    Write-Info "Затем: .\tools\install.ps1 -Pair <ip:порт> -Code <код> -Connect <ip:порт_с_главной_страницы>"
    exit 1
}
if (-not $Serial) {
    if ($ready.Count -gt 1) {
        Write-Bad "Подключено несколько устройств — укажите -Serial:"
        $ready | ForEach-Object { Write-Info "$($_.Serial)  $($_.Info)" }
        exit 1
    }
    $Serial = $ready[0].Serial
}

# Убеждаемся, что это часы, а не телефон
$model = ((Invoke-Native $adb @('-s', $Serial, 'shell', 'getprop', 'ro.product.model')).Output -join '').Trim()
$api   = ((Invoke-Native $adb @('-s', $Serial, 'shell', 'getprop', 'ro.build.version.sdk')).Output -join '').Trim()
$chars = ((Invoke-Native $adb @('-s', $Serial, 'shell', 'getprop', 'ro.build.characteristics')).Output -join '').Trim()
Write-Ok "Устройство: $Serial  модель=$model  API=$api  characteristics=$chars"
if ($chars -notmatch 'watch') { Write-Warn2 "Это не похоже на часы (нет 'watch' в characteristics). Продолжаю, но проверьте -Serial." }

Write-Host ">> adb install -r" -ForegroundColor Cyan
$r = Invoke-Native $adb @('-s', $Serial, 'install', '-r', $Apk)
$r.Output | ForEach-Object { Write-Host $_ }
$text = $r.Output -join "`n"
if ($text -notmatch 'Success') {
    Write-Bad "Установка не удалась."
    if ($text -match 'UPDATE_INCOMPATIBLE') {
        Write-Info "На часах стоит приложение с другой подписью. Если данные не нужны, удалите его явно:"
        Write-Info "adb -s $Serial uninstall $script:AppId"
    }
    elseif ($text -match 'VERSION_DOWNGRADE') { Write-Info "На часах более новая версия. Удалите явно: adb -s $Serial uninstall $script:AppId" }
    elseif ($text -match 'OLDER_SDK') { Write-Info "Версия Wear OS на часах ниже minSdk (30)." }
    elseif ($text -match 'USER_RESTRICTED|Permission denied') { Write-Info "Часы запрещают установку по adb: проверьте в «Для разработчиков» отладку ADB и подтвердите запрос на часах." }
    exit 1
}
Write-Ok "Установлено"

if (-not $NoLaunch) {
    $s = Invoke-Native $adb @('-s', $Serial, 'shell', 'am', 'start', '-n', "$script:AppId/.MainActivity")
    $s.Output | ForEach-Object { Write-Host $_ }
    if (($s.Output -join "`n") -match 'Error') { Write-Bad "Запуск не удался (см. вывод выше)"; exit 1 }
    Write-Ok "Приложение запущено на часах"
}

if ($Logcat) {
    Write-Info "Лог приложения (Ctrl+C — выход):"
    & $adb -s $Serial logcat -c
    & $adb -s $Serial logcat -s 'Labyrinth:I'
}
