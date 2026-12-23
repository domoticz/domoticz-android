<#
.SYNOPSIS
Takes store screenshots over adb: one per Enter press. Never taps the screen.
.EXAMPLE
.\capture.ps1 -Profile phone -Mode dark
#>
[CmdletBinding()]
param(
    [string]$Adb,
    [string]$Serial,
    [Alias('Profile')]
    [ValidateSet('phone', 'tablet7', 'tablet10')]
    [string]$DeviceProfile,
    [ValidateSet('light', 'dark')]
    [string]$Mode = 'light',
    [string]$OutDir
)

$ErrorActionPreference = 'Stop'

$profiles = @{
    phone    = @{ Size = '1080x1920'; Density = 420 }
    tablet7  = @{ Size = '1200x1920'; Density = 320 }
    tablet10 = @{ Size = '2560x1600'; Density = 320 }
}
$remote = '/sdcard/store-screenshot.png'

function Find-Adb {
    if ($Adb) {
        if (-not (Test-Path -LiteralPath $Adb)) { throw "adb not found: $Adb" }
        return (Resolve-Path -LiteralPath $Adb).Path
    }
    $roots = @($env:ANDROID_HOME)
    if ($env:LOCALAPPDATA) { $roots += Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    foreach ($root in $roots) {
        if (-not $root) { continue }
        foreach ($name in 'adb.exe', 'adb') {
            $candidate = Join-Path (Join-Path $root 'platform-tools') $name
            if (Test-Path -LiteralPath $candidate) { return $candidate }
        }
    }
    throw 'adb not found. Pass -Adb or set ANDROID_HOME.'
}

function Invoke-Adb([string[]]$Arguments) {
    $output = & $script:adbPath -s $script:device @Arguments
    if ($LASTEXITCODE -ne 0) { throw "adb failed: $($Arguments -join ' ')" }
    return (@($output) -join "`n").Trim()
}

function Send-Demo([string[]]$Extras) {
    Invoke-Adb (@('shell', 'am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command') + $Extras) | Out-Null
}

# Restoring goes on when one step fails.
function Restore-Step([string]$What, [scriptblock]$Step) {
    try { & $Step } catch { Write-Warning "Could not restore $What. $_" }
}

$adbPath = Find-Adb
$devices = @(& $adbPath devices | Where-Object { $_ -match "^(\S+)\tdevice$" } | ForEach-Object { ($_ -split "`t")[0] })
if ($LASTEXITCODE -ne 0) { throw 'adb devices failed' }
if ($Serial) {
    if ($devices -notcontains $Serial) { throw "Device $Serial is not connected and ready." }
    $device = $Serial
} elseif ($devices.Count -eq 1) {
    $device = $devices[0]
} elseif ($devices.Count -eq 0) {
    throw 'No device connected.'
} else {
    throw "More than one device, pass -Serial: $($devices -join ', ')"
}

$isEmulator = $device -like 'emulator-*'
if ($DeviceProfile -and -not $isEmulator) {
    throw '-Profile changes size and density and is only allowed on an emulator.'
}

if (-not $OutDir) {
    $label = if ($DeviceProfile) { $DeviceProfile } else { 'device' }
    $OutDir = Join-Path (Join-Path $PSScriptRoot 'captures') "$label-$Mode"
}
$OutDir = (New-Item -ItemType Directory -Force -Path $OutDir).FullName

# What was there before; $null means "not read, so not changed".
$oldSize = $null
$oldDensity = $null
$oldNight = $null
$oldDemo = $null

try {
    if ($DeviceProfile) {
        $oldSize = Invoke-Adb @('shell', 'wm', 'size')
        $oldDensity = Invoke-Adb @('shell', 'wm', 'density')
        Invoke-Adb @('shell', 'wm', 'size', $profiles[$DeviceProfile].Size) | Out-Null
        Invoke-Adb @('shell', 'wm', 'density', "$($profiles[$DeviceProfile].Density)") | Out-Null
    }

    if ((Invoke-Adb @('shell', 'cmd', 'uimode', 'night')) -notmatch 'Night mode:\s*(\w+)') {
        throw 'Cannot read the night mode.'
    }
    $oldNight = $Matches[1]
    $night = if ($Mode -eq 'dark') { 'yes' } else { 'no' }
    Invoke-Adb @('shell', 'cmd', 'uimode', 'night', $night) | Out-Null

    $oldDemo = Invoke-Adb @('shell', 'settings', 'get', 'global', 'sysui_demo_allowed')
    Invoke-Adb @('shell', 'settings', 'put', 'global', 'sysui_demo_allowed', '1') | Out-Null
    Send-Demo @('enter')
    Send-Demo @('clock', '-e', 'hhmm', '1200')
    Send-Demo @('battery', '-e', 'level', '100', '-e', 'plugged', 'false')
    Send-Demo @('network', '-e', 'wifi', 'show', '-e', 'level', '4')
    Send-Demo @('network', '-e', 'mobile', 'hide')
    Send-Demo @('notifications', '-e', 'visible', 'false')

    Write-Host "Device $device. Images go to $OutDir"
    Write-Host 'Open a screen in the app, type a name and press Enter. q stops.'
    $number = 0
    while ($true) {
        $name = "$(Read-Host 'Name')".Trim()
        if ($name -eq 'q') { break }
        if (-not $name) {
            $number++
            $name = 'shot-{0:d2}' -f $number
        }
        if ($name -notmatch '^[A-Za-z0-9_-]+$') {
            Write-Warning 'Use letters, digits, - and _ only.'
            continue
        }
        $file = Join-Path $OutDir "$name.png"
        $copy = 1
        while (Test-Path -LiteralPath $file) {
            $copy++
            $file = Join-Path $OutDir "$name-$copy.png"
        }
        # Through a file on the device: PowerShell would corrupt a binary pipe.
        Invoke-Adb @('shell', 'screencap', '-p', $remote) | Out-Null
        Invoke-Adb @('pull', $remote, $file) | Out-Null
        Write-Host "Saved $file"
    }
}
finally {
    if ($null -ne $oldDemo) {
        Restore-Step 'the status bar' { Send-Demo @('exit') }
        Restore-Step 'sysui_demo_allowed' {
            if ($oldDemo -eq 'null') {
                Invoke-Adb @('shell', 'settings', 'delete', 'global', 'sysui_demo_allowed') | Out-Null
            } else {
                Invoke-Adb @('shell', 'settings', 'put', 'global', 'sysui_demo_allowed', $oldDemo) | Out-Null
            }
        }
        Restore-Step 'the temporary file' { Invoke-Adb @('shell', 'rm', '-f', $remote) | Out-Null }
    }
    if ($null -ne $oldNight) {
        Restore-Step 'night mode' { Invoke-Adb @('shell', 'cmd', 'uimode', 'night', $oldNight) | Out-Null }
    }
    if ($null -ne $oldDensity) {
        Restore-Step 'density' {
            $value = if ($oldDensity -match 'Override density:\s*(\d+)') { $Matches[1] } else { 'reset' }
            Invoke-Adb @('shell', 'wm', 'density', $value) | Out-Null
        }
    }
    if ($null -ne $oldSize) {
        Restore-Step 'size' {
            $value = if ($oldSize -match 'Override size:\s*(\d+x\d+)') { $Matches[1] } else { 'reset' }
            Invoke-Adb @('shell', 'wm', 'size', $value) | Out-Null
        }
    }
}
