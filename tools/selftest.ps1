#requires -Version 5.1
# Самопроверка разборщиков из measure-lib.ps1 на встроенных образцах вывода. Запуск: .\tools\selftest.ps1
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\measure-lib.ps1"
$fail = 0
function Check { param([string]$Name, $Actual, $Expected, [double]$Tol = 0)
    $ok = if ($Expected -is [double] -or $Expected -is [int] -or $Expected -is [long]) { [math]::Abs([double]$Actual - [double]$Expected) -le $Tol } else { $Actual -eq $Expected }
    if ($ok) { Write-Host "[ OK ] $Name" -ForegroundColor Green } else { Write-Host "[FAIL] $Name : ожидалось '$Expected', получено '$Actual'" -ForegroundColor Red; $script:fail++ }
}

$battery = @(
 'Current Battery Service state:', '  AC powered: false', '  USB powered: true', '  Wireless powered: false', '  Max charging current: 500000',
 '  status: 3', '  health: 2', '  present: true', '  level: 85', '  scale: 100', '  voltage: 4012', '  temperature: 301', '  technology: Li-ion', '  Charge counter: 412345')
$b = ConvertFrom-BatteryDump $battery
Check 'battery: USB powered' $b.UsbPowered $true; Check 'battery: AC' $b.AcPowered $false; Check 'battery: level' $b.Level 85
Check 'battery: voltage' $b.VoltageMv 4012; Check 'battery: temp' $b.TempDeciC 301; Check 'battery: charge counter' $b.ChargeCounterUah 412345
$bEmpty = ConvertFrom-BatteryDump @('мусор', 'level: x')
Check 'battery: мусор не роняет' $bEmpty.Level $null

$gfx = @('Applications Graphics Acceleration Info:', '** Graphics info for pid 1234 [dev.labyrinth.watch] **', 'Stats since: 123456789ns',
 'Total frames rendered: 1200', 'Janky frames: 25 (2.08%)', 'Janky frames (legacy): 30 (2.50%)', '50th percentile: 6ms', '90th percentile: 9ms', '95th percentile: 12ms', '99th percentile: 24ms')
$g = ConvertFrom-GfxInfo $gfx
Check 'gfx: кадров' $g.TotalFrames 1200; Check 'gfx: рваных %' $g.JankyPct 2.08 0.001; Check 'gfx: p95' $g.P95 12
$g2 = ConvertFrom-GfxInfo @('Janky frames: 5 (0,42%)')      # запятая в локали прошивки
Check 'gfx: запятая в процентах' $g2.JankyPct 0.42 0.001
$g0 = ConvertFrom-GfxInfo @('Total frames rendered: 0', 'Janky frames: 0 (0.00%)', '50th percentile: 4950ms', '95th percentile: 4950ms')
Check 'gfx: при нуле кадров перцентили пустые (заглушка 4950 не измерение)' $g0.P50 $null

$perfLog = @(
 '12-06 10:00:01.000 1 1 I Labyrinth: SETTINGS gravity=1.60 wallFriction=0.050 sensorEco=true idleGate=true wallBrightness=1.0',
 '12-06 10:00:06.000 1 1 I Labyrinth: PERF win=5.0 fps=60.0 steps=60.0 acc=50.0 grv=50.0 gyr=50.0 bursts=48.0 idle=0 cpu=8.0 lvl=2-1 mode=LIVE',
 '12-06 10:00:11.000 1 1 I Labyrinth: PERF win=5.0 fps=0.0 steps=0.0 acc=50.0 grv=50.0 gyr=50.0 bursts=50.0 idle=100 cpu=2.0 lvl=2-1 mode=LIVE',
 '12-06 10:00:12.000 1 1 I Labyrinth: lvl=2-1 mode=LIVE gx=0,45 gy=-0,73',                    # обычная строка с запятыми — не PERF
 '12-06 10:00:16.000 1 1 I Labyrinth: PERF win=10.0 fps=30.0 steps=30.0 acc=50.0 grv=50.0 gyr=50.0 bursts=49.0 idle=50 cpu=5.0 lvl=2-1 mode=LIVE')
$p = ConvertFrom-PerfLog $perfLog
Check 'perf: окон' $p.Samples 3
Check 'perf: fps (взвешенно: (60·5+0·5+30·10)/20)' $p.Fps 30.0 0.001
Check 'perf: простой %' $p.IdlePct 50.0 0.001   # (0·5 + 100·5 + 50·10)/20 = 50
Check 'perf: cpu' $p.CpuPct 5.0 0.001
Check 'perf: настройки из SETTINGS' ($p.Settings -like '*sensorEco=true*') $true
$p2 = ConvertFrom-PerfLog @('12-06 10:00:06.000 1 1 I Labyrinth: PERF win=5.0 fps=0.0 steps=0.0 acc=50.0 grv=0.0 gyr=0.0 bursts=50.0 idle=100 cpu=3.0 lvl=2-1 mode=LIVE eco=1 gate=1 bright=1.0 layers=4')
Check 'perf: настройки варианта из хвоста PERF' $p2.Settings 'lvl=2-1 mode=LIVE eco=1 gate=1 bright=1.0 layers=4'
Check 'perf: acc в простое' $p2.Acc 50.0 0.001
$pNone = ConvertFrom-PerfLog @('ничего', 'PERF битая строка')
Check 'perf: пусто' $pNone.Samples 0

Check 'ток: средний по модулю (мА)' (Get-AverageCurrentMa @(-80000, -100000, -90000)) 90.0 0.001
Check 'ток: пусто' (Get-AverageCurrentMa @()) $null
Check 'ток по счётчику: 1500 мкА·ч за 10 мин = 9 мА' (Get-CurrentFromChargeMa 413845 412345 600) 9.0 0.001
Check 'ток по счётчику: нет данных' (Get-CurrentFromChargeMa $null 5 60) $null

if ($fail -eq 0) { Write-Host "`nВсе проверки разборщиков прошли." -ForegroundColor Green; exit 0 } else { Write-Host "`nПровалено: $fail" -ForegroundColor Red; exit 1 }
