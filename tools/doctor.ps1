#requires -Version 5.1
<#
.SYNOPSIS
  Проверка окружения для сборки и установки на часы. ТОЛЬКО ЧТЕНИЕ: ничего не ставит и не меняет.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\tools\doctor.ps1
#>
[CmdletBinding()]
param([switch]$SkipNetwork)

. "$PSScriptRoot\common.ps1"
$fails = 0
$warns = 0

Write-Host "== Лабиринт: проверка окружения (только чтение) ==" -ForegroundColor Cyan
Write-Info "PowerShell $($PSVersionTable.PSVersion) ($($PSVersionTable.PSEdition)), проект: $script:ProjectRoot"

# 1. JDK
$jdk = Find-Jdk
if ($jdk) { Write-Ok "JDK $($jdk.Major): $($jdk.Home)" }
else {
    Write-Bad "JDK 17 или новее не найден"
    Write-Info "Самый простой вариант — встроенный JBR из Android Studio (папка ...\Android Studio\jbr)."
    Write-Info "Либо отдельно: winget install EclipseAdoptium.Temurin.21.JDK"
    $fails++
}

# 2. Android SDK
$sdk = Find-AndroidSdk
if ($sdk) {
    Write-Ok "Android SDK: $sdk"
    $p36 = Join-Path $sdk 'platforms'
    if ((Test-Path $p36) -and (Get-ChildItem $p36 -Directory -Filter 'android-36*' -ErrorAction SilentlyContinue)) { Write-Ok "Платформа android-36 (compileSdk) установлена" }
    else { Write-Warn2 "Платформа android-36 не установлена — Gradle попробует докачать сам, если приняты лицензии"; $warns++ }
    $bt = Join-Path $sdk 'build-tools'
    if ((Test-Path $bt) -and (Get-ChildItem $bt -Directory -Filter '36.*' -ErrorAction SilentlyContinue)) { Write-Ok "build-tools 36.x установлены" }
    else { Write-Warn2 "build-tools 36.x не найдены — Gradle докачает сам, если приняты лицензии"; $warns++ }
    if (Test-Path (Join-Path $sdk 'licenses\android-sdk-license')) { Write-Ok "Лицензии Android SDK приняты" }
    else {
        Write-Warn2 "Лицензии Android SDK не приняты"
        Write-Info "Примите осознанно:  .\tools\setup-sdk.ps1 -AcceptLicenses   (или в Android Studio: SDK Manager)"
        $warns++
    }
    if (Find-SdkManager $sdk) { Write-Ok "sdkmanager (cmdline-tools) найден" }
    else { Write-Warn2 "cmdline-tools не установлены (Android Studio → SDK Manager → SDK Tools → Android SDK Command-line Tools)"; $warns++ }
} else {
    Write-Bad "Android SDK не найден (ANDROID_HOME / %LOCALAPPDATA%\Android\Sdk)"
    Write-Info "Он ставится вместе с Android Studio: SDK Manager → SDK Platforms → Android 16 (API 36)."
    $fails++
}

# 3. adb и часы
$adb = Find-Adb $sdk
if ($adb) {
    Write-Ok "adb: $adb"
    $devs = @(Get-AdbDevices $adb)
    if ($devs.Count -eq 0) {
        Write-Warn2 "Ни одно устройство не подключено"
        Write-Info "Часы: Настройки → Для разработчиков → Отладка по Wi-Fi (часы и ПК в одной сети)."
        Write-Info "Первый раз: .\tools\install.ps1 -Pair <ip:порт_сопряжения> -Code <код> -Connect <ip:порт>"
        $warns++
    } else {
        foreach ($d in $devs) {
            if ($d.State -eq 'device') { Write-Ok "Устройство $($d.Serial) — готово  $($d.Info)" }
            else { Write-Warn2 "Устройство $($d.Serial) — состояние '$($d.State)' (на часах подтвердите отладку / переподключите)"; $warns++ }
        }
    }
} else {
    Write-Bad "adb не найден (SDK → platform-tools)"
    $fails++
}

# 4. Файлы проекта
foreach ($f in @('gradlew.bat', 'gradle\wrapper\gradle-wrapper.jar', 'gradle\wrapper\gradle-wrapper.properties', 'settings.gradle.kts')) {
    if (Test-Path (Join-Path $script:ProjectRoot $f)) { Write-Ok "Есть $f" } else { Write-Bad "Нет $f"; $fails++ }
}

# 5. Сеть: точные артефакты, которые будет качать Gradle (ловит устаревшие версии в build.gradle.kts)
if (-not $SkipNetwork) {
    $urls = [ordered]@{
        'Gradle 9.6.0'         = 'https://services.gradle.org/distributions/gradle-9.6.0-bin.zip'
        'AGP 9.5.1 (Google)'   = 'https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/9.5.1/gradle-9.5.1.pom'
        'Kotlin plugin 2.3.21' = 'https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-gradle-plugin/2.3.21/kotlin-gradle-plugin-2.3.21.pom'
    }
    foreach ($k in $urls.Keys) {
        $code = Test-Url $urls[$k]
        if ($code -ge 200 -and $code -lt 400) { Write-Ok "Доступно: $k (HTTP $code)" }
        elseif ($code -eq 404) { Write-Bad "${k}: HTTP 404 — такой версии нет, поправьте версию в build.gradle.kts / gradle-wrapper.properties"; $fails++ }
        else { Write-Warn2 "${k}: недоступно (код $code) — проверьте интернет/прокси"; $warns++ }
    }
}

Write-Host ""
if ($fails -eq 0) { Write-Host "Итог: критичных проблем нет (предупреждений: $warns). Дальше: .\tools\build.ps1" -ForegroundColor Green; exit 0 }
else { Write-Host "Итог: критичных проблем: $fails, предупреждений: $warns. Исправьте [FAIL] и запустите снова." -ForegroundColor Red; exit 1 }
