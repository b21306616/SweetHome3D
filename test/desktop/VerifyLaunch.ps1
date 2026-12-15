# Run in an interactive Windows session. No installed profile or project is opened.
[CmdletBinding()]
param([string]$Version = '7.6.2')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$profileDir = Join-Path $root ('out\launch-' + [guid]::NewGuid())
[void](New-Item -ItemType Directory -Path $profileDir)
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
    $start.EnvironmentVariables['JAVA_TOOL_OPTIONS'] = '-Dcom.eteks.sweethome3d.singleInstance=false ' +
        '"-Dcom.eteks.sweethome3d.preferencesFolder=' + $profileDir + '" ' +
        '"-Dcom.eteks.sweethome3d.applicationFolders=' + $profileDir + '"'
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
                return
            }
        } while ([datetime]::UtcNow -lt $deadline)
        throw "Unexpected title from $Launcher - $($editor.MainWindowTitle)"
    } finally {
        if (!$app.HasExited) {
            [void]$editor.CloseMainWindow()
            if (!$app.WaitForExit(10000)) {
                if (!$editor.HasExited) { $editor.Kill() }
                if (!$app.WaitForExit(3000)) { $app.Kill() }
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
    Test-ArwanaLauncher (Get-Command java.exe).Source @('-jar',"install\Arwana3DHomeDesign-$Version.jar") $title
    Test-ArwanaLauncher (Join-Path $root 'install\windows\build\Arwana 3D Home Design\Arwana 3D Home Design.exe') @() $title
}
