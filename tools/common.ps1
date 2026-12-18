# Общие функции для скриптов tools\*.ps1. Подключается так:  . "$PSScriptRoot\common.ps1"
# Ничего не пишет на диск и не меняет систему — только поиск и вывод.

$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch { }
try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12 } catch { }

$script:ProjectRoot = Split-Path -Parent $PSScriptRoot
$script:AppId       = 'dev.labyrinth.watch'
$script:ApkPath     = Join-Path $script:ProjectRoot 'app\build\outputs\apk\debug\app-debug.apk'

function Write-Ok   { param([string]$m) Write-Host "[ OK ] $m" -ForegroundColor Green }
function Write-Bad  { param([string]$m) Write-Host "[FAIL] $m" -ForegroundColor Red }
function Write-Warn2{ param([string]$m) Write-Host "[WARN] $m" -ForegroundColor Yellow }
function Write-Info { param([string]$m) Write-Host "       $m" }

# Запуск нативной программы без падения на stderr (java -version и gradle пишут туда обычный текст).
function Invoke-Native {
    param([string]$Exe, [string[]]$Arguments = @())
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $out  = & $Exe @Arguments 2>&1 | ForEach-Object { $_.ToString() }
        $code = $LASTEXITCODE
    } finally { $ErrorActionPreference = $old }
    [pscustomobject]@{ Output = @($out); ExitCode = $code }
}


# Запуск нативной программы С ТАЙМАУТОМ: зависший adb (обрыв Wi-Fi-отладки, «спящее» радио часов) не должен вешать скрипт.
# Возвращает Output (строки), ExitCode и TimedOut. По таймауту процесс убивается.
function Invoke-NativeTimed {
    param([string]$Exe, [string[]]$Arguments = @(), [int]$TimeoutSec = 25)
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $Exe
    $quoted = foreach ($a in $Arguments) { if ($a -match '[\s"]') { '"' + ($a -replace '"', '\"') + '"' } else { $a } }
    $psi.Arguments = ($quoted -join ' ')
    $psi.RedirectStandardOutput = $true; $psi.RedirectStandardError = $true
    $psi.UseShellExecute = $false; $psi.CreateNoWindow = $true
    try { $psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8 } catch { }
    $p = New-Object System.Diagnostics.Process
    $p.StartInfo = $psi
    try { [void]$p.Start() } catch { return [pscustomobject]@{ Output = @(); ExitCode = -2; TimedOut = $false } }
    $so = $p.StandardOutput.ReadToEndAsync()
    $se = $p.StandardError.ReadToEndAsync()
    if (-not $p.WaitForExit($TimeoutSec * 1000)) {
        try { $p.Kill() } catch { }
        return [pscustomobject]@{ Output = @(); ExitCode = -1; TimedOut = $true }
    }
    [void]$so.Wait(3000); [void]$se.Wait(1000)
    $text = if ($so.IsCompleted) { $so.Result } else { '' }
    [pscustomobject]@{ Output = @($text -split "`r?`n"); ExitCode = $p.ExitCode; TimedOut = $false }
}

function Get-JavaMajor {
    param([string]$JavaExe)
    $r = Invoke-Native $JavaExe @('-version')
    $line = $r.Output | Where-Object { $_ -match 'version "' } | Select-Object -First 1
    if ($line -and $line -match 'version "(\d+)(?:\.(\d+))?') {
        $major = [int]$Matches[1]
        if ($major -eq 1 -and $Matches[2]) { $major = [int]$Matches[2] }
        return $major
    }
    return 0
}

# JDK 17+: JAVA_HOME → встроенный JBR Android Studio → JetBrains Toolbox → java из PATH.
function Find-Jdk {
    $cands = New-Object System.Collections.Generic.List[string]
    if ($env:JAVA_HOME) { $cands.Add($env:JAVA_HOME) }
    $bases = @($env:ProgramFiles, ${env:ProgramFiles(x86)})
    if ($env:LOCALAPPDATA) { $bases += (Join-Path $env:LOCALAPPDATA 'Programs') }
    foreach ($b in $bases) {
        if (-not $b) { continue }
        foreach ($rel in @('Android\Android Studio\jbr', 'Android Studio\jbr', 'Android\Android Studio\jre')) { $cands.Add((Join-Path $b $rel)) }
    }
    if ($env:LOCALAPPDATA) {
        $tb = Join-Path $env:LOCALAPPDATA 'JetBrains\Toolbox\apps'
        if (Test-Path $tb) {
            Get-ChildItem $tb -Recurse -Directory -Filter 'jbr' -Depth 5 -ErrorAction SilentlyContinue | ForEach-Object { $cands.Add($_.FullName) }
        }
    }
    $jc = Get-Command java -ErrorAction SilentlyContinue
    if ($jc -and $jc.Source) { $cands.Add((Split-Path -Parent (Split-Path -Parent $jc.Source))) }

    foreach ($c in $cands) {
        $exe = Join-Path $c 'bin\java.exe'
        if (-not (Test-Path $exe)) { $exe = Join-Path $c 'bin/java' }
        if (Test-Path $exe) {
            $v = Get-JavaMajor $exe
            if ($v -ge 17) { return [pscustomobject]@{ Home = $c; Exe = $exe; Major = $v } }
        }
    }
    return $null
}

function Find-AndroidSdk {
    $c = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
    if ($env:LOCALAPPDATA) { $c += (Join-Path $env:LOCALAPPDATA 'Android\Sdk') }
    foreach ($p in $c) {
        if ($p -and (Test-Path $p) -and ((Test-Path (Join-Path $p 'platform-tools')) -or (Test-Path (Join-Path $p 'platforms')))) { return $p }
    }
    return $null
}

function Find-Adb {
    param([string]$Sdk)
    if ($Sdk) {
        foreach ($rel in @('platform-tools\adb.exe', 'platform-tools/adb')) {
            $a = Join-Path $Sdk $rel
            if (Test-Path $a) { return $a }
        }
    }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

function Find-SdkManager {
    param([string]$Sdk)
    if (-not $Sdk) { return $null }
    $root = Join-Path $Sdk 'cmdline-tools'
    if (-not (Test-Path $root)) { return $null }
    $dirs = @(Get-ChildItem $root -Directory | Sort-Object { if ($_.Name -eq 'latest') { 0 } else { 1 } }, Name -Descending)
    foreach ($d in $dirs) {
        foreach ($f in @('bin\sdkmanager.bat', 'bin/sdkmanager')) {
            $p = Join-Path $d.FullName $f
            if (Test-Path $p) { return $p }
        }
    }
    return $null
}

# Разбор «adb devices -l»: Serial, State (device / unauthorized / offline), Info.
function Get-AdbDevices {
    param([string]$Adb)
    $r = Invoke-Native $Adb @('devices', '-l')
    $res = @()
    foreach ($line in $r.Output) {
        if ($line -match '^(\S+)\s+(device|unauthorized|offline|authorizing|no permissions)\b(.*)$') {
            $res += [pscustomobject]@{ Serial = $Matches[1]; State = $Matches[2]; Info = $Matches[3].Trim() }
        }
    }
    return $res
}

function Test-Url {
    param([string]$Url)
    try {
        $r = Invoke-WebRequest -Uri $Url -Method Head -UseBasicParsing -TimeoutSec 20 -ErrorAction Stop
        return [int]$r.StatusCode
    } catch {
        if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode }
        return 0
    }
}
