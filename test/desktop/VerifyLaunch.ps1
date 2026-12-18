# Run in an interactive Windows session. No installed profile or project is opened.
[CmdletBinding()]
param([string]$Version = '7.6.4', [switch]$ForwardOnly, [switch]$JarOnly, [string]$CaptureFolder, [string]$InstalledExe)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$profileDir = Join-Path $root ('out\launch-' + [guid]::NewGuid())
[void](New-Item -ItemType Directory -Path $profileDir)
# Load only the test preferences provider from a separate directory.
$provider = (New-Item -ItemType Directory -Path "$profileDir/provider").FullName
javac -d $provider "$PSScriptRoot/LaunchPreferences.java"
if ($LASTEXITCODE) { throw 'Could not build the isolated preferences provider' }
$settings = Join-Path $profileDir 'preferences.xml'
@"
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE properties SYSTEM "http://java.sun.com/dtd/properties.dtd">
<properties>
  <entry key="language">fr</entry>
  <entry key="showWelcomeOnStartup">false</entry>
  <entry key="checkUpdatesEnabled">true</entry>
</properties>
"@ | Set-Content -LiteralPath $settings -Encoding ascii
@"
newUser=true
onboardingShown=true
onboardingForced=true
toolbarButton.enabled=true
"@ | Set-Content -LiteralPath (Join-Path $profileDir 'sourceforge.properties') -Encoding ascii

function Test-ArwanaLauncher([string]$Launcher, [string[]]$Arguments, [string]$ExpectedTitle) {
    $start = [System.Diagnostics.ProcessStartInfo]::new()
    $start.FileName = $Launcher
    $start.WorkingDirectory = $root
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardError = $true
    $start.Arguments = $Arguments -join ' '
    $forward = $Launcher.EndsWith('Design.exe') -and $ExpectedTitle.StartsWith('Sans titre')
    $start.EnvironmentVariables['JAVA_TOOL_OPTIONS'] = '"-Xbootclasspath/a:' + $provider + '" ' +
        '-Djava.util.prefs.PreferencesFactory=LaunchPreferences ' +
        '-Dcom.eteks.sweethome3d.singleInstance=' + $forward + ' ' +
        '"-Dcom.eteks.sweethome3d.preferencesFolder=' + $profileDir + '" ' +
        '"-Dcom.eteks.sweethome3d.applicationFolders=' + $profileDir + '"'
    if ($CaptureFolder) {
        $kind = if ($Launcher -eq $InstalledExe) { 'installed' } elseif ($Launcher.EndsWith('Design.exe')) { 'package' } else { 'jar' }
        $page = if ($ExpectedTitle.StartsWith('Bienvenue')) { 'welcome' } else { 'editor' }
        $capture = Join-Path $root "$CaptureFolder/$kind-$page"
        $captureStart = [DateTime]::UtcNow
        $start.EnvironmentVariables['JAVA_TOOL_OPTIONS'] += ' "-Darwana.capture=' + $capture + '"'
    }
    $timer = [Diagnostics.Stopwatch]::StartNew()
    $app = [System.Diagnostics.Process]::Start($start)
    $messages = $app.StandardError.ReadToEndAsync()
    $editor = $app
    try {
        $deadline = [datetime]::UtcNow.AddSeconds(45)
        do {
            Start-Sleep -Milliseconds 300
            $app.Refresh()
            if ($app.HasExited) { throw "Early exit from $Launcher" }
            # jpackage starts a second copy of its launcher to host the JVM.
            if ($editor.Id -eq $app.Id -and $Launcher.EndsWith('Design.exe')) {
                $child = Get-CimInstance Win32_Process -Filter "ParentProcessId = $($app.Id)" |
                    Where-Object { $_.ExecutablePath -eq $Launcher } | Select-Object -First 1
                if ($child) { $editor = Get-Process -Id $child.ProcessId }
            }
            $editor.Refresh()
            if ($editor.MainWindowTitle -eq $ExpectedTitle) {
                Write-Output "$Launcher opened $ExpectedTitle without onboarding."
                Write-Output "Window ready in $($timer.ElapsedMilliseconds) ms. Working set $([math]::Round($editor.WorkingSet64/1MB)) MiB"
                if ($CaptureFolder -and $ExpectedTitle -notlike 'Sample*') {
                    # LaunchPreferences writes the diagnostics only after ImageIO closes the PNG.
                    # Closing on file creation could interrupt a capture on a busy desktop.
                    for ($i=0; $i -lt 100; $i++) {
                        $info = Get-Item -LiteralPath "$capture.txt" -ErrorAction SilentlyContinue
                        if ($info -and $info.Length -gt 0 -and $info.LastWriteTimeUtc -ge $captureStart) { break }
                        Start-Sleep -Milliseconds 100
                    }
                    if ($i -eq 100 -or !(Test-Path -LiteralPath "$capture.png")) { throw "Missing capture $capture" }
                }
                if (!$forward) { return }
                if (!(Test-Path -LiteralPath "$profileDir/port")) { throw 'Missing isolated activation port' }
                $name = 'Sample room # 1.sh3d'
                $sample = Join-Path $profileDir $name
                Copy-Item -LiteralPath "$root/test/com/eteks/sweethome3d/junit/resources/home1.sh3d" -Destination $sample
                # Simulate the Explorer command line in a second launcher process.
                $start.Arguments = '-open "' + $sample + '"'
                $second = [Diagnostics.Process]::Start($start)
                try {
                    $output = $second.StandardError.ReadToEndAsync()
                    if (!$second.WaitForExit(20000)) {
                        $second.Kill($true)
                        throw 'Second EXE did not forward the open request'
                    }
                    if ($second.ExitCode -or $output.Result -match 'Exception|Error:|SEVERE:') { throw $output.Result }
                } finally { $second.Dispose() }
                $forward = $false
                $ExpectedTitle = "$name - Arwana 3D Home Design"
                $deadline = [datetime]::UtcNow.AddSeconds(45)
            }
        } while ([datetime]::UtcNow -lt $deadline)
        throw "Unexpected title from $Launcher - $($editor.MainWindowTitle)"
    } finally {
        if (!$app.HasExited) {
            [void]$editor.CloseMainWindow()
            if (!$app.WaitForExit(10000)) {
                if (!$editor.HasExited) { $editor.Kill() }
                if (!$app.WaitForExit(3000)) { $app.Kill() }
                throw "Launcher did not exit after window close: $Launcher"
            }
        }
        $app.Dispose()
        if ($messages.Wait(3000) -and $messages.Result -match 'Exception|Error:|SEVERE:|ClassNotFound|NoClassDefFound') {
            throw $messages.Result
        }
    }
}
foreach ($title in 'Sans titre - Arwana 3D Home Design', 'Bienvenue - Arwana 3D Home Design') {
    if ($title.StartsWith('Bienvenue')) {
        $xml = Get-Content -Raw -LiteralPath $settings
        $xml.Replace('key="showWelcomeOnStartup">false', 'key="showWelcomeOnStartup">true') |
            Set-Content -LiteralPath $settings -Encoding utf8NoBOM
    }
    if (!$ForwardOnly) {
        Test-ArwanaLauncher (Get-Command java.exe).Source @('-jar',"install\Arwana3DHomeDesign-$Version.jar") $title
    }
    if (!$JarOnly) {
        Test-ArwanaLauncher (Join-Path $root 'install\windows\build\Arwana 3D Home Design\Arwana 3D Home Design.exe') @() $title
    }
    if ($InstalledExe) { Test-ArwanaLauncher $InstalledExe @() $title }
    if ($ForwardOnly) { break }
}
