# Разбор вывода adb для tools\measure.ps1. Все функции чистые (текст на входе — объект на выходе) и проверяются tools\selftest.ps1.
# Разбор терпим к отсутствию полей: чего нет на конкретных часах — $null, а не ошибка.

$script:Inv = [System.Globalization.CultureInfo]::InvariantCulture

function ConvertTo-DoubleInv {
    param([string]$s)
    $v = 0.0
    if ([double]::TryParse($s, [System.Globalization.NumberStyles]::Float, $script:Inv, [ref]$v)) { return $v }
    return $null
}

# dumpsys battery → заряд, напряжение, температура, источники питания, счётчик заряда (мкА·ч)
function ConvertFrom-BatteryDump {
    param([string[]]$Lines)
    $r = [ordered]@{ AcPowered = $false; UsbPowered = $false; WirelessPowered = $false; Level = $null; VoltageMv = $null; TempDeciC = $null; ChargeCounterUah = $null; Status = $null }
    foreach ($raw in $Lines) {
        $l = $raw.Trim()
        if ($l -match '^(?i)AC powered:\s*(true|false)')       { $r.AcPowered = ($Matches[1].ToLower() -eq 'true'); continue }
        if ($l -match '^(?i)USB powered:\s*(true|false)')      { $r.UsbPowered = ($Matches[1].ToLower() -eq 'true'); continue }
        if ($l -match '^(?i)Wireless powered:\s*(true|false)') { $r.WirelessPowered = ($Matches[1].ToLower() -eq 'true'); continue }
        if ($l -match '^(?i)level:\s*(-?\d+)')                 { $r.Level = [int]$Matches[1]; continue }
        if ($l -match '^(?i)voltage:\s*(\d+)')                 { $r.VoltageMv = [int]$Matches[1]; continue }
        if ($l -match '^(?i)temperature:\s*(-?\d+)')           { $r.TempDeciC = [int]$Matches[1]; continue }
        if ($l -match '^(?i)Charge counter:\s*(-?\d+)')        { $r.ChargeCounterUah = [long]$Matches[1]; continue }
        if ($l -match '^(?i)status:\s*(\d+)')                  { $r.Status = [int]$Matches[1]; continue }
    }
    [pscustomobject]$r
}

# dumpsys gfxinfo <пакет> → число отрисованных кадров, «рваные» кадры, перцентили времени кадра
function ConvertFrom-GfxInfo {
    param([string[]]$Lines)
    $r = [ordered]@{ TotalFrames = $null; JankyFrames = $null; JankyPct = $null; P50 = $null; P90 = $null; P95 = $null; P99 = $null }
    foreach ($raw in $Lines) {
        $l = $raw.Trim()
        if ($l -match '^Total frames rendered:\s*(\d+)')                         { $r.TotalFrames = [int]$Matches[1]; continue }
        if ($l -match '^Janky frames:\s*(\d+)\s*\(([\d.,]+)%\)')                 { $r.JankyFrames = [int]$Matches[1]; $r.JankyPct = ConvertTo-DoubleInv ($Matches[2] -replace ',', '.'); continue }
        if ($l -match '^50th percentile:\s*(\d+)ms')                             { $r.P50 = [int]$Matches[1]; continue }
        if ($l -match '^90th percentile:\s*(\d+)ms')                             { $r.P90 = [int]$Matches[1]; continue }
        if ($l -match '^95th percentile:\s*(\d+)ms')                             { $r.P95 = [int]$Matches[1]; continue }
        if ($l -match '^99th percentile:\s*(\d+)ms')                             { $r.P99 = [int]$Matches[1]; continue }
    }
    # без отрисованных кадров перцентили gfxinfo — служебная заглушка (4950 мс), а не измерение
    if ($null -ne $r.TotalFrames -and $r.TotalFrames -eq 0) { $r.P50 = $null; $r.P90 = $null; $r.P95 = $null; $r.P99 = $null }
    [pscustomobject]$r
}

# Строки лога приложения «PERF win=5.0 fps=58.3 …» → средние, взвешенные длиной окна; последняя строка SETTINGS
function ConvertFrom-PerfLog {
    param([string[]]$Lines)
    $keys = 'fps', 'steps', 'acc', 'grv', 'gyr', 'bursts', 'idle', 'cpu'
    $sum = @{}; foreach ($k in $keys) { $sum[$k] = 0.0 }
    $wsum = 0.0; $n = 0; $settings = $null; $tailSettings = $null
    foreach ($l in $Lines) {
        if ($l -match 'SETTINGS\s+(.*)$') { $settings = $Matches[1].Trim() }
        if ($l -match '\bPERF\b.*\bcpu=[-\d.]+\s+(\S.*)$') { $tail = $Matches[1].Trim(); if ($tail -match 'eco=') { $tailSettings = $tail } }   # настройки варианта лежат прямо в строке PERF
        if ($l -notmatch '\bPERF\b') { continue }
        $kv = @{}
        foreach ($m in [regex]::Matches($l, '(\w+)=([-\d.]+)')) { $kv[$m.Groups[1].Value] = ConvertTo-DoubleInv $m.Groups[2].Value }
        if (-not $kv.ContainsKey('win') -or $null -eq $kv['win']) { continue }
        $w = $kv['win']; $ok = $true
        foreach ($k in $keys) { if (-not $kv.ContainsKey($k) -or $null -eq $kv[$k]) { $ok = $false } }
        if (-not $ok) { continue }
        foreach ($k in $keys) { $sum[$k] += $kv[$k] * $w }
        $wsum += $w; $n++
    }
    if ($tailSettings) { $settings = $tailSettings }
    if ($n -eq 0) { return [pscustomobject]@{ Samples = 0; Fps = $null; Steps = $null; Acc = $null; Grv = $null; Gyr = $null; Bursts = $null; IdlePct = $null; CpuPct = $null; Settings = $settings } }
    [pscustomobject]@{
        Samples = $n; Fps = $sum['fps'] / $wsum; Steps = $sum['steps'] / $wsum; Acc = $sum['acc'] / $wsum; Grv = $sum['grv'] / $wsum; Gyr = $sum['gyr'] / $wsum
        Bursts = $sum['bursts'] / $wsum; IdlePct = $sum['idle'] / $wsum; CpuPct = $sum['cpu'] / $wsum; Settings = $settings
    }
}

# Средний ток (мА) по отсчётам current_now (мкА; знак зависит от прошивки — берём модуль)
function Get-AverageCurrentMa {
    param([double[]]$MicroAmps)
    if (-not $MicroAmps -or $MicroAmps.Count -eq 0) { return $null }
    $abs = $MicroAmps | ForEach-Object { [math]::Abs($_) }
    return [math]::Round((($abs | Measure-Object -Average).Average) / 1000.0, 1)
}

# Средний ток (мА) по изменению счётчика заряда: ΔQ[мкА·ч] / время[ч] / 1000
function Get-CurrentFromChargeMa {
    param($StartUah, $EndUah, [double]$Seconds)
    if ($null -eq $StartUah -or $null -eq $EndUah -or $Seconds -le 0) { return $null }
    return [math]::Round(([math]::Abs([double]($StartUah - $EndUah)) / 1000.0) / ($Seconds / 3600.0), 1)
}
