<#
  GlucoFace battery report for the watch.

  1. Start a measurement (watch connected over Wireless debugging):
       powershell -ExecutionPolicy Bypass -File .\tools\battery-report.ps1 -Reset
  2. Turn Wireless debugging OFF, unplug the watch and wear it normally for 3+ hours.
  3. Turn Wireless debugging on again, reconnect, and get the report:
       powershell -ExecutionPolicy Bypass -File .\tools\battery-report.ps1

  The report lists the apps that used the most battery, the apps that kept the watch awake
  (wake locks) and woke it up (alarms), and how long the screen / always-on display was on.
  GlucoFace's own lines are highlighted. Everything is also saved to battery-<time>.txt.
#>
param([switch]$Reset)

$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { Write-Host "adb not found at $adb" -ForegroundColor Red; exit 1 }

# Find the watch among the connected devices
$serials = (& $adb devices) | Select-String "\tdevice$" | ForEach-Object { ($_ -split "`t")[0] }
$watch = $serials | Where-Object { (& $adb -s $_ shell getprop ro.build.characteristics) -match "watch" } | Select-Object -First 1
if (-not $watch) { Write-Host "No watch connected (turn on Wireless debugging and adb connect)." -ForegroundColor Red; exit 1 }
Write-Host "Watch: $watch"

if ($Reset) {
    & $adb -s $watch shell dumpsys batterystats --reset | Out-Null
    Write-Host ""
    Write-Host "Battery statistics reset." -ForegroundColor Green
    Write-Host "Now turn Wireless debugging OFF (it keeps Wi-Fi on and drains the battery), unplug the"
    Write-Host "watch and wear it normally for at least 3 hours. Then reconnect and run this script again."
    exit 0
}

$stamp = Get-Date -Format "yyyyMMdd-HHmm"
$file = "battery-$stamp.txt"
$stats = & $adb -s $watch shell dumpsys batterystats
$stats | Set-Content $file

# uid -> package names, to translate "UID u0a219" into app names
$uidNames = @{}
foreach ($line in (& $adb -s $watch shell pm list packages -U)) {
    if ($line -match "^package:(\S+) uid:(\d+)") {
        $uid = [int]$Matches[2]
        $name = $Matches[1]
        if ($uidNames.ContainsKey($uid)) { $uidNames[$uid] += ", $name" } else { $uidNames[$uid] = $name }
    }
}
function Resolve-Uid([string]$text) {
    # u0a219 -> 10219
    [regex]::Replace($text, "u0a(\d+)", { param($m) $id = 10000 + [int]$m.Groups[1].Value
        if ($uidNames.ContainsKey($id)) { "$($m.Value) [$($uidNames[$id])]" } else { $m.Value } })
}
function Show([string]$line) {
    $resolved = Resolve-Uid $line
    if ($resolved -match "glucoface|watchface\.runtime|dwf") { Write-Host $resolved -ForegroundColor Yellow }
    else { Write-Host $resolved }
}
# Prints the lines of a section that starts with $title (indented lines that follow it)
function Show-Section([string]$title, [int]$max) {
    $start = [array]::FindIndex([string[]]$stats, [Predicate[string]]{ param($l) $l.Trim().StartsWith($title) })
    if ($start -lt 0) { Write-Host "  (section '$title' not found)"; return }
    $count = 0
    for ($i = $start + 1; $i -lt $stats.Count -and $count -lt $max; $i++) {
        $l = $stats[$i]
        if ($l.Trim() -eq "") { break }
        Show $l
        $count++
    }
}

Write-Host ""
Write-Host "=== Time on battery, screen and radios (since reset) ===" -ForegroundColor Cyan
$stats | Select-String -Pattern "^\s+(Time on battery|Screen on|Screen doze|Interactive|Device idling|Wifi on|Wifi running|Bluetooth|Mobile radio active|Total run time)" |
    Select-Object -First 12 | ForEach-Object { Write-Host $_.Line }

Write-Host ""
Write-Host "=== Estimated battery use per app (mAh, biggest first) ===" -ForegroundColor Cyan
Show-Section "Estimated power use" 25

Write-Host ""
Write-Host "=== Wake locks: what kept the watch awake ===" -ForegroundColor Cyan
Show-Section "All partial wake locks" 15

Write-Host ""
Write-Host "=== Wake-up alarms per app ===" -ForegroundColor Cyan
# "Alarm Stats" lines look like: "  u0a219:com.g3rww.glucoface +2s32ms running, 12 wakeups:"
& $adb -s $watch shell dumpsys alarm | Select-String -Pattern "^\s+u0a\d+:\S+ .*\b(\d+) wakeups" |
    Sort-Object { [int]$_.Matches[0].Groups[1].Value } -Descending | Select-Object -First 15 |
    ForEach-Object { Show $_.Line }

Write-Host ""
Write-Host "Full statistics saved to $file (yellow lines are GlucoFace / the watch face renderer)." -ForegroundColor Green
