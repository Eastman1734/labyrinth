#requires -Version 5.1
<#
.SYNOPSIS
  Замер энергопотребления игры на часах: сравнение вариантов A/B в одинаковых условиях.
.DESCRIPTION
  Собирает за окно измерения (по умолчанию 3 мин): средний ток (current_now и счётчик заряда батареи), загрузку процессора,
  число кадров и «рваных» кадров (gfxinfo), частоту датчиков и долю простоя из телеметрии приложения (строки PERF в логе).
  Результат дописывается в measurements\power.csv и сравнивается с первым замером того же сценария.

  ВАЖНО для честного сравнения: часы НЕ на зарядке; одна и та же яркость экрана и Wi-Fi; одинаковый сценарий;
  не меньше 3 минут; 2–3 повтора на вариант (шум ±5–10 %). Абсолютные числа включают экран и радио — сравнивайте варианты между собой.
.EXAMPLE
  .\tools\measure.ps1 -Scenario idle -Label base        # часы на столе, уровень запущен, ничего не трогать
  # поменять в Настройках → Энергия «Стоп кадров в покое», снова:
  .\tools\measure.ps1 -Scenario idle -Label idle-gate
  .\tools\measure.ps1 -Scenario play -Minutes 5 -Label base   # обычная игра
#>
[CmdletBinding()]
param(
    [ValidateSet('idle', 'play')] [string]$Scenario = 'play',
    [double]$Minutes = 3,
    [string]$Label = 'run',
    [double]$SampleSec = 5,
    [string]$Serial,
    [switch]$NoPrompt,         # не ждать Enter (для автоматических прогонов)
    [switch]$AllowCharging,    # разрешить замер на зарядке (числа будут недействительны)
    [int]$AdbTimeoutSec = 25,  # сколько ждать ответа adb на один запрос, прежде чем пропустить его
    [switch]$Show              # ничего не измерять: показать таблицу всех прежних замеров из measurements\power.csv
)

. "$PSScriptRoot\common.ps1"
. "$PSScriptRoot\measure-lib.ps1"

# Числа в CSV — строками по системной локали (в русской Excel ждёт запятую), округлённо; разделитель — как у системы,
# а у уже существующего файла — тот, что в его шапке (чтобы не ломать прежние замеры).
function Fmt { param($v, [int]$d = 1) if ($null -eq $v -or "$v" -eq '') { return '' }; return ([double]$v).ToString("F$d", (Get-Culture)) }
function Get-CsvDelimiter {
    param([string]$Path)
    if (Test-Path $Path) {
        $first = Get-Content -Path $Path -TotalCount 1 -Encoding UTF8
        if ($first -match ';') { return ';' } elseif ($first -match ',') { return ',' }
    }
    return (Get-Culture).TextInfo.ListSeparator
}

function Format-MeasureLine {
    param($r)
    function nz($v) { if ($null -eq $v -or "$v" -eq '') { 'н/д' } else { "$v" } }
    "{0,-14} {1,-5} {2,4} с | ток {3,6} мА (по счётчику {4,6}) | кадров/с {5,5} | простой {6,4}% | CPU {7,5}% | отрисовано {8,5} | датчик acc/с {9,4} | пачек/с {10,5}" -f `
        (nz $r.Метка), (nz $r.Сценарий), (nz $r.Секунд), (nz $r.Ток_current_now_мА), (nz $r.Ток_по_счётчику_мА), (nz $r.Кадров_с), (nz $r.Простой_кадров_проц), `
        (nz $r.CPU_проц_ядра), (nz $r.Отрисовано_кадров), (nz $r.Датчики_acc_с), (nz $r.Пачек_событий_с)
}

$csvPath = Join-Path (Join-Path $script:ProjectRoot 'measurements') 'power.csv'
if ($Show) {
    if (-not (Test-Path $csvPath)) { Write-Warn2 "Файла $csvPath ещё нет: он появляется после первого замера (.\tools\measure.ps1)."; exit 0 }
    $rows = @(Import-Csv -Path $csvPath -Encoding UTF8 -Delimiter (Get-CsvDelimiter $csvPath))
    Write-Host "Файл: $csvPath   (замеров: $($rows.Count))" -ForegroundColor Cyan
    foreach ($r in $rows) { Write-Host ("{0}  " -f $r.Время) -NoNewline -ForegroundColor DarkGray; Write-Host (Format-MeasureLine $r) }
    Write-Host "`nН/д — часы не отдали значение. Настройки каждого замера: колонка «Настройки» в CSV." -ForegroundColor DarkGray
    exit 0
}

$sdk = Find-AndroidSdk
$adb = Find-Adb $sdk
if (-not $adb) { Write-Bad "adb не найден. Запустите .\tools\doctor.ps1"; exit 1 }

$devs = @(Get-AdbDevices $adb | Where-Object { $_.State -eq 'device' })
if ($devs.Count -eq 0) { Write-Bad "Нет готовых устройств (.\tools\install.ps1 -Connect <ip:порт>)"; exit 1 }
if (-not $Serial) {
    if ($devs.Count -gt 1) { Write-Bad "Несколько устройств — укажите -Serial"; $devs | ForEach-Object { Write-Info $_.Serial }; exit 1 }
    $Serial = $devs[0].Serial
}
# Запрос к часам с таймаутом. Если adb не ответил — предупреждение и пустой результат, замер продолжается.
function Adb {
    param([string[]]$A, [int]$Timeout = $AdbTimeoutSec)
    $r = Invoke-NativeTimed $adb (@('-s', $Serial) + $A) $Timeout
    if ($r.TimedOut) { Write-Warn2 ("adb не ответил за $Timeout с на: " + ($A -join ' ') + " — пропускаю этот запрос") }
    $r.Output
}

# ---- предварительные проверки ---------------------------------------------------------------------------------
$b0 = ConvertFrom-BatteryDump (Adb @('shell', 'dumpsys', 'battery'))
if (($b0.AcPowered -or $b0.UsbPowered -or $b0.WirelessPowered) -and -not $AllowCharging) {
    Write-Bad "Часы на зарядке (AC/USB/Wireless) — замер недействителен. Снимите с зарядки или добавьте -AllowCharging."
    exit 1
}
$power = (Adb @('shell', 'dumpsys', 'power')) -join "`n"
if ($power -notmatch 'mWakefulness=Awake|Display Power: state=ON') { Write-Warn2 "Экран, похоже, выключен — для замера он должен быть включён." }
$top = (Adb @('shell', 'dumpsys', 'activity', 'activities')) | Where-Object { $_ -match 'ResumedActivity' }
if (-not ($top -match [regex]::Escape($script:AppId))) { Write-Warn2 "Игра не на переднем плане. Откройте её и запустите уровень." }

Write-Host "== Замер: сценарий '$Scenario', метка '$Label', $Minutes мин, устройство $Serial ==" -ForegroundColor Cyan
if ($Scenario -eq 'idle') { Write-Info "Запустите уровень, положите часы экраном вверх на стол и не трогайте. Должно пройти ~3 с после «ноль принят»." }
else { Write-Info "Играйте как обычно весь интервал." }
if (-not $NoPrompt) { [void](Read-Host "Готовы? Нажмите Enter — замер начнётся сразу") }

# ---- начало окна ------------------------------------------------------------------------------------------------
[void](Adb @('logcat', '-c'))
[void](Adb @('shell', 'dumpsys', 'gfxinfo', $script:AppId, 'reset'))
$b0 = ConvertFrom-BatteryDump (Adb @('shell', 'dumpsys', 'battery'))
$t0 = Get-Date
$samples = New-Object System.Collections.Generic.List[double]
$deadline = $t0.AddMinutes($Minutes)
$lastNote = $t0
while ((Get-Date) -lt $deadline) {
    $cur = (Adb @('shell', 'cat', '/sys/class/power_supply/battery/current_now') 8 | Select-Object -First 1)
    $v = if ($cur) { ConvertTo-DoubleInv ($cur.ToString().Trim()) } else { $null }
    if ($null -ne $v) { $samples.Add($v) }
    if (((Get-Date) - $lastNote).TotalSeconds -ge 30) { $lastNote = Get-Date; Write-Info ("прошло {0:N0} с из {1:N0}" -f ((Get-Date) - $t0).TotalSeconds, ($Minutes * 60)) }
    Start-Sleep -Seconds ([math]::Max(1, [int]$SampleSec))
}
$t1 = Get-Date
$seconds = ($t1 - $t0).TotalSeconds

# ---- конец окна ------------------------------------------------------------------------------------------------
Write-Info "Окно замера закончено. Собираю итоги с часов (каждый запрос — не дольше $AdbTimeoutSec с)…"
$sw = [System.Diagnostics.Stopwatch]::StartNew()
Write-Info "  1/3 батарея…"; $b1 = ConvertFrom-BatteryDump (Adb @('shell', 'dumpsys', 'battery')); Write-Info ("      {0:N1} с" -f $sw.Elapsed.TotalSeconds); $sw.Restart()
Write-Info "  2/3 кадры (gfxinfo)…"; $gfx = ConvertFrom-GfxInfo (Adb @('shell', 'dumpsys', 'gfxinfo', $script:AppId)); Write-Info ("      {0:N1} с" -f $sw.Elapsed.TotalSeconds); $sw.Restart()
Write-Info "  3/3 лог приложения…"; $perf = ConvertFrom-PerfLog (Adb @('logcat', '-d', '-s', 'Labyrinth:I')); Write-Info ("      {0:N1} с" -f $sw.Elapsed.TotalSeconds)

$avgNow = Get-AverageCurrentMa $samples.ToArray()
$avgQ = Get-CurrentFromChargeMa $b0.ChargeCounterUah $b1.ChargeCounterUah $seconds
$dQ = if ($null -ne $b0.ChargeCounterUah -and $null -ne $b1.ChargeCounterUah) { $b0.ChargeCounterUah - $b1.ChargeCounterUah } else { $null }

$frames = $gfx.TotalFrames
$row = [pscustomobject][ordered]@{
    Время = $t0.ToString('yyyy-MM-dd HH:mm:ss'); Метка = $Label; Сценарий = $Scenario; Секунд = [math]::Round($seconds)
    Ток_current_now_мА = (Fmt $avgNow); Отсчётов_тока = $samples.Count; Ток_по_счётчику_мА = (Fmt $avgQ); Расход_мкАч = $dQ
    Заряд_нач = $b0.Level; Заряд_кон = $b1.Level; Темп_нач_C = (Fmt $(if ($null -ne $b0.TempDeciC) { $b0.TempDeciC / 10.0 })); Темп_кон_C = (Fmt $(if ($null -ne $b1.TempDeciC) { $b1.TempDeciC / 10.0 }))
    Кадров_с = (Fmt $perf.Fps); Шагов_физики_с = (Fmt $perf.Steps); Датчики_acc_с = (Fmt $perf.Acc 0); Датчики_grv_с = (Fmt $perf.Grv 0); Датчики_gyr_с = (Fmt $perf.Gyr 0)
    Пачек_событий_с = (Fmt $perf.Bursts 0); Простой_кадров_проц = (Fmt $perf.IdlePct 0); CPU_проц_ядра = (Fmt $perf.CpuPct)
    Отрисовано_кадров = $frames; Рваных_проц = (Fmt $gfx.JankyPct); Кадр_p50_мс = $gfx.P50; Кадр_p95_мс = $gfx.P95
    PERF_окон = $perf.Samples; Настройки = $perf.Settings
}

$dir = Join-Path $script:ProjectRoot 'measurements'
if (-not (Test-Path $dir)) { [void](New-Item -ItemType Directory -Path $dir) }
$csv = Join-Path $dir 'power.csv'
# UTF-8 с BOM (иначе Excel покажет кириллицу кракозябрами; в PowerShell 7 Export-Csv -Encoding UTF8 пишет без BOM)
$sep = Get-CsvDelimiter $csv
$csvLines = @($row | ConvertTo-Csv -NoTypeInformation -Delimiter $sep)
$utf8Bom = New-Object System.Text.UTF8Encoding($true)
if (-not (Test-Path $csv)) { [System.IO.File]::WriteAllText($csv, ($csvLines -join "`r`n") + "`r`n", $utf8Bom) }
else { [System.IO.File]::AppendAllText($csv, $csvLines[1] + "`r`n", $utf8Bom) }

Write-Host ""
Write-Host "== Результат ==" -ForegroundColor Cyan
(($row | Format-List | Out-String -Width 200).TrimEnd()) | Write-Host
if ($perf.Samples -eq 0) { Write-Warn2 "Строки PERF в логе не найдены: игра не была на экране уровня, либо стоит старая версия приложения (нужна 0.7)." }
if ($null -eq $avgNow -and $null -eq $avgQ) { Write-Warn2 "Ни ток, ни счётчик заряда с часов не прочитались (прошивка скрывает). Тогда сравнивайте по кадрам/CPU/простою и по падению % заряда за долгий прогон." }
Write-Info "Записано в $csv"
Write-Info "Показать все замеры позже: .\tools\measure.ps1 -Show"

# ---- сравнение с первым замером того же сценария -------------------------------------------------------------------
$all = @(Import-Csv -Path $csv -Encoding UTF8 -Delimiter $sep | Where-Object { $_.Сценарий -eq $Scenario })
if ($all.Count -ge 2) {
    Write-Host ""
    Write-Host "== Сценарий '$Scenario': все замеры (первый — база) ==" -ForegroundColor Cyan
    foreach ($r in $all) { Write-Host (Format-MeasureLine $r) }
}
