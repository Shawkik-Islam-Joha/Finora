# Windows PowerShell 5.1. Only for the owner's disposable Samsung M14 test ledger.
# No uninstall, data reset, production credentials, transaction exports or UI dumps.
[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][ValidateSet('Install','Measure')][string]$Step,
    [string]$Sdk = "$env:LOCALAPPDATA\Android\Sdk",
    [string]$DebugKey = "$HOME\.android\debug.keystore"
)
$ErrorActionPreference = 'Stop'
$pkg = 'com.shawkikjoha.finora'
$root = Split-Path $PSScriptRoot -Parent
$apk = Join-Path $root 'app\build\outputs\apk\release\app-release-unsigned.apk'
$tools = Join-Path $Sdk 'build-tools\36.0.0'
$signer = Join-Path $tools 'apksigner.bat'
$adbExe = Join-Path $Sdk 'platform-tools\adb.exe'
function Invoke-Phone {
    $lines = & $adbExe -d @args
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $lines" }
    return ($lines -join [Environment]::NewLine).Trim()
}
function Get-SignerDigest([string]$Path) {
    $output = & $signer verify --print-certs $Path
    if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
    $digest = @($output | Where-Object { $_ -match '^Signer #\d+ certificate SHA-256 digest: [a-f0-9]{64}$' })
    if ($digest.Count -ne 1) { throw 'Expected one signing certificate.' }
    return ($digest[0] -split ': ')[-1]
}
function Get-FinoraStats {
    $info = Invoke-Phone shell dumpsys package $pkg
    if ($info -notmatch 'versionCode=7\b' -or $info -notmatch 'versionName=1\.0\.0\b' -or
        $info -match 'flags=\[[^\]]*\b(DEBUGGABLE|TEST_ONLY)\b') {
        throw 'Expected the non-debuggable 1.0.0 (7) build.'
    }
}
$model = Invoke-Phone shell getprop ro.product.model
if ($model -notmatch '^SM-M14') { throw "Expected a USB Samsung M14, got $model" }
if ($Step -eq 'Install') {
    foreach ($file in @($apk,$DebugKey,$signer)) {
        if (!(Test-Path -LiteralPath $file -PathType Leaf)) { throw "Missing $file" }
    }
    $current = Invoke-Phone shell dumpsys package $pkg
    if ($current -notmatch 'flags=\[[^\]]*\bDEBUGGABLE\b') { throw 'Expected an existing debug installation.' }
    $meta = Get-Content (Join-Path (Split-Path $apk) 'output-metadata.json') -Raw | ConvertFrom-Json
    if ($meta.applicationId -ne $pkg -or $meta.variantName -ne 'release' -or $meta.elements[0].versionCode -ne 7) {
        throw 'Wrong release build metadata.'
    }
    $badging = & (Join-Path $tools 'aapt.exe') dump badging $apk
    if ($LASTEXITCODE -ne 0 -or $badging[0] -notlike "package: name='$pkg' versionCode='7' versionName='1.0.0'*" -or
        $badging -contains 'application-debuggable') { throw 'Unexpected APK identity or build type.' }
    $tmp = Join-Path $env:TEMP ("FinoraTest-" + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $tmp | Out-Null
    try {
        $old = Join-Path $tmp 'installed.apk'
        $new = Join-Path $tmp 'test-only.apk'
        $paths = Invoke-Phone shell pm path $pkg
        if ($paths -notmatch '(?m)^package:([^\r\n]+/base\.apk)\r?$') { throw 'Installed APK not found.' }
        Invoke-Phone pull $Matches[1] $old | Out-Null
        $before = Get-SignerDigest $old
        # Standard Android debug key only. Never use this command for distribution.
        & $signer sign --ks $DebugKey --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out $new $apk
        if ($LASTEXITCODE -ne 0) { throw 'Could not sign with the standard local debug key.' }
        if ((Get-SignerDigest $new) -ne $before) { throw 'Signing certificates differ. No update attempted.' }
        Write-Host 'Signing certificates match. Updating in place.'
        $result = Invoke-Phone install -r $new
        if ($result -notmatch 'Success') { throw $result }
        Get-FinoraStats
        Write-Host "Optimized local test APK installed. SHA256: $((Get-FileHash $new).Hash)"
    } finally {
        Remove-Item -LiteralPath $tmp -Recurse -Force
    }
    return
}

Get-FinoraStats
if ((Invoke-Phone shell settings get global airplane_mode_on) -ne '1' -or
    (Invoke-Phone shell settings get global low_power) -eq '1') {
    throw 'Enable airplane mode, turn off Wi-Fi and disable power saving for this baseline.'
}
Write-Host "$model / Android $(Invoke-Phone shell getprop ro.build.version.release)"
Write-Host (Invoke-Phone shell wm density)
Write-Host 'Use disposable data. Turn off Finora app lock temporarily, open Home and keep the phone unlocked.'
Read-Host 'Set screen timeout to 5 minutes. Press Enter to start' | Out-Null
function Start-FinoraSample([string]$Flags) {
    $out = Invoke-Phone shell "am start -W $Flags -n $pkg/.MainActivity"
    if ($out -notmatch 'Status: ok' -or $out -notmatch 'TotalTime:\s*(\d+)') { throw $out }
    $elapsed = [int]$Matches[1]
    Start-Sleep -Seconds 3
    if ((Invoke-Phone shell dumpsys window) -notmatch "mCurrentFocus=.*$pkg") { throw 'Finora lost focus.' }
    return $elapsed
}
function Get-PssMiB {
    $memory = Invoke-Phone shell dumpsys meminfo $pkg
    if ($memory -notmatch 'TOTAL PSS:\s*(\d+)') { throw 'Missing PSS sample.' }
    return [math]::Round([double]$Matches[1] / 1024, 1)
}
$launches = foreach ($i in 1..5) {
    Write-Host "Startup pair $i/5. Watch that Home loads the expected balance."
    Invoke-Phone shell am force-stop $pkg | Out-Null
    $cold = Start-FinoraSample ''
    $process = Invoke-Phone shell pidof $pkg
    $warm = Start-FinoraSample '-f 0x10008000'
    if (!$process -or (Invoke-Phone shell pidof $pkg) -ne $process) { throw 'Process changed during warm start.' }
    [pscustomobject]@{Run=$i; ColdMs=$cold; WarmMs=$warm; HomeMiB= (Get-PssMiB)}
}
$launches | Format-Table
Write-Host "Median first display (not usable balance): cold $(($launches.ColdMs | Sort-Object)[2]) ms, warm $(($launches.WarmMs | Sort-Object)[2]) ms"
Read-Host 'Open Activity with a scrollable list, at the top, portrait full screen. Press Enter' | Out-Null
$size = Invoke-Phone shell wm size
if ($size -notmatch '(\d+)x(\d+)\s*$') { throw 'Unknown display size.' }
$x = [int]([int]$Matches[1] * 0.4)
$top = [int]([int]$Matches[2] * 0.35)
$bottom = [int]([int]$Matches[2] * 0.72)
$scrolls = foreach ($i in 1..5) {
    if ((Invoke-Phone shell dumpsys window) -notmatch "mCurrentFocus=.*$pkg") { throw 'Finora lost focus.' }
    Invoke-Phone shell dumpsys gfxinfo $pkg reset | Out-Null
    foreach ($j in 1..5) {
        if (($i + $j) % 2 -eq 0) { $a=$bottom; $b=$top } else { $a=$top; $b=$bottom }
        Invoke-Phone shell input swipe $x $a $x $b 600 | Out-Null
        Start-Sleep -Milliseconds 350
    }
    $gfx = Invoke-Phone shell dumpsys gfxinfo $pkg framestats
    if ($gfx -notmatch 'Total frames rendered:\s*(\d+)') { throw 'No frame count.' }
    $count = [int]$Matches[1]
    if ($count -lt 1 -or $gfx -notmatch 'Janky frames:\s*(\d+)') { throw 'Missing scrolling metrics.' }
    $jank = [int]$Matches[1]
    $start = $end = -1
    $durations = foreach ($line in ($gfx -split '\r?\n')) {
        if ($line -match '^Flags,') {
            $cols = $line.Split(',')
            $start = [array]::IndexOf($cols,'IntendedVsync')
            $end = [array]::IndexOf($cols,'FrameCompleted')
        } elseif ($line -match '^0,' -and $start -gt 0 -and $end -gt 0) {
            $values = $line.Split(',')
            if ([long]$values[$end] -gt [long]$values[$start]) {
                ([long]$values[$end] - [long]$values[$start]) / 1000000.0
            }
        }
    }
    if (!$durations) { throw 'Missing frame timestamps.' }
    $longest = ($durations | Measure-Object -Maximum).Maximum
    [pscustomobject]@{Run=$i; Frames=$count; Janky=$jank; JankPct=[math]::Round(100*$jank/$count,2)
        SampledFrames=@($durations).Count; MaxSampleMs=[math]::Round($longest,1); ListMiB= (Get-PssMiB)}
}
$scrolls | Format-Table
Write-Host 'Only the retained frame history is sampled. Report any visible freezes or blank balances separately.'
Write-Host 'Restore your app lock and screen timeout settings.'
