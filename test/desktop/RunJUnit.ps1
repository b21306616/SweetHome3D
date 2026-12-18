# PowerShell 7. Each JUnit class runs in its own JVM and disposable working directory.
[CmdletBinding()]
param([string]$JUnit = $env:JUNIT_JAR, [string]$Hamcrest = $env:HAMCREST_JAR,
      [string[]]$Tests = @('*'), [int]$TimeoutSeconds = 180)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../..").Path
Push-Location $root
try {
    if (!$JUnit) {
        $JUnit = (Get-ChildItem "$HOME/.vscode/extensions/redhat.java-*/server/plugins/org.junit_4.13*.jar" -ErrorAction SilentlyContinue |
            Sort-Object FullName | Select-Object -Last 1).FullName
    }
    if (!$Hamcrest -and $JUnit) {
        $Hamcrest = (Get-ChildItem (Split-Path $JUnit) -Filter '*hamcrest*.jar' | Select-Object -First 1).FullName
    }
    if (!$JUnit -or !$Hamcrest) { throw 'Provide -JUnit and -Hamcrest paths to the JUnit 4 and Hamcrest jars.' }
    $run = (New-Item -ItemType Directory -Path "out/junit-$([guid]::NewGuid())").FullName
    # Keep this run on one build even if Ant rebuilds the application during the suite.
    $jar = "$run/application.jar"
    $lib = "$run/lib"
    Copy-Item -LiteralPath 'install/Arwana3DHomeDesign-7.6.3.jar' -Destination $jar
    [void](New-Item -ItemType Directory -Path $lib)
    Get-ChildItem -LiteralPath 'out/desktop' | Where-Object { $_.Extension -eq '.jar' -or $_.Name -in 'java3d-1.6','yafaray' } |
        Copy-Item -Destination $lib -Recurse
    $cp = "$run/classes;$root/test;$jar;$lib/*;$lib/java3d-1.6/*;$root/libtest/*;$(Resolve-Path $JUnit);$(Resolve-Path $Hamcrest)"
    $src = 'test/com/eteks/sweethome3d/junit'
    javac -encoding ISO-8859-1 -cp $cp -d "$run/classes" "$src/*.java" test/desktop/LaunchPreferences.java
    if ($LASTEXITCODE) { throw 'JUnit compilation failed' }
    $failures = @()
    $cases = Get-ChildItem $src -Filter '*Test.java' | Where-Object { $Tests -contains '*' -or $_.BaseName -in $Tests }
    if (!$cases) { throw 'No matching tests' }
    Write-Output "Results in $run"
    foreach ($case in $cases) {
        $name = $case.BaseName
        $dir = (New-Item -ItemType Directory -Path "$run/$name").FullName
        # A fresh preferences.xml prevents fallback to pre-3.0 registry settings.
        $profile = (New-Item -ItemType Directory -Path "$dir/eTeks/Sweet Home 3D JDK 25").FullName
        '<!DOCTYPE properties SYSTEM "http://java.sun.com/dtd/properties.dtd"><properties/>' |
            Set-Content -Encoding ascii -LiteralPath "$profile/preferences.xml"
        $start = [Diagnostics.ProcessStartInfo]::new((Get-Command java.exe).Source)
        $start.WorkingDirectory = $dir
        $start.UseShellExecute = $false
        $start.CreateNoWindow = $true
        $start.RedirectStandardOutput = $true
        $start.RedirectStandardError = $true
        $start.Environment['APPDATA'] = $dir
        foreach ($arg in @('--enable-native-access=ALL-UNNAMED','--add-opens=java.base/java.util=ALL-UNNAMED','--add-opens=java.desktop/java.awt=ALL-UNNAMED',
            '--add-opens=java.desktop/sun.awt=ALL-UNNAMED','-Djogamp.gluegen.UseTempJarCache=false',
            "-Djava.library.path=$lib/java3d-1.6/windows/amd64;$lib/yafaray/windows/x64",
            "-Duser.home=$dir", "-Djava.io.tmpdir=$dir",'-Duser.language=en','-Duser.country=US',
            '-Djava.util.prefs.PreferencesFactory=LaunchPreferences',"-Dcom.eteks.sweethome3d.preferencesFolder=$profile",
            '-Dcom.eteks.sweethome3d.singleInstance=false','-cp',$cp,'org.junit.runner.JUnitCore',
            "com.eteks.sweethome3d.junit.$name")) { $start.ArgumentList.Add($arg) }
        $process = [Diagnostics.Process]::Start($start)
        try {
            $stdout = $process.StandardOutput.ReadToEndAsync()
            $stderr = $process.StandardError.ReadToEndAsync()
            $timeout = !$process.WaitForExit(1000 * $TimeoutSeconds)
            if ($timeout) { $process.Kill($true); $process.WaitForExit() }
            $log = $stdout.Result + $stderr.Result
            if ($timeout) { $log += "Timeout after $TimeoutSeconds seconds" }
            Set-Content -LiteralPath "$run/$name.log" -Value $log
            if ($timeout -or $process.ExitCode -or $log -notmatch 'OK \(\d+ tests?\)' -or $log -match 'Exception in thread|SEVERE:') {
                Write-Output "FAIL $name"
                $failures += $name
            } else {
                Write-Output "PASS $name"
                $extra = $log -replace 'JUnit version [\d.]+\s*\.+\s*Time: [\d,.]+\s*OK \(\d+ tests?\)', ''
                if ($extra.Trim()) { Write-Warning "Additional console output from $name. See $run/$name.log" }
            }
        } finally {
            $process.Dispose()
        }
    }
    if ($failures) { throw "Failed $($failures.Count) of $($cases.Count) classes. $failures" }
} finally { Pop-Location }
