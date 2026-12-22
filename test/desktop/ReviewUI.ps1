# Interactive Windows session. Run the desktop Ant checks first to extract the runtime and compile tests.
[CmdletBinding()]
param(
    [string]$Jar = "install/Arwana3DHomeDesign-7.6.5.jar",
    [ValidateSet('layouts','wizards','quality','rendererRecovery','rendering','video','batch','welcomeLanguages','session','toolbar','before','after','files','capture','locales','details','tour','example','exampleLock','recent','direct','recovery','broken')]
    [string[]]$Scenarios = @('tour','example','exampleLock','direct','recent','broken','recovery','capture','toolbar','session','batch','video','details','files','after'),
    [ValidateSet('1','1.25','1.5','1.75','2','2.5','3')]
    [string[]]$Scales = @('1'),
    [switch]$ObserveBounds,
    [string]$Classes,
    [string]$Output = 'out/ui'
)
$ErrorActionPreference = 'Stop'
Push-Location (Resolve-Path (Join-Path $PSScriptRoot '../..'))
try {
    $classpath = "$Jar;out/desktop;out/desktop/*;out/desktop/java3d-1.6/*"
    if ($Classes) { $classpath = "$Classes;$classpath" }
    if (!(Test-Path -LiteralPath 'out/desktop/ScreenReview.class')) {
        throw 'Run ant -f test/desktop/build.xml before reviewing the UI'
    }
    foreach ($scale in $Scales) {
        foreach ($scenario in $Scenarios) {
            $test = if ($scenario -in @('welcomeLanguages','tour','example','exampleLock','recent','direct','recovery','broken')) {
                'WelcomeTest'
            } else {
                'ScreenReview'
            }
            $folder = "$Output-$scenario-$scale"
            $profile = (New-Item -ItemType Directory -Path "out/review-$([guid]::NewGuid())").FullName
            java "-Darwana.review.observeBounds=$($ObserveBounds.IsPresent)" "-Djava.util.prefs.PreferencesFactory=LaunchPreferences" "-Dcom.eteks.sweethome3d.preferencesFolder=$profile" `
                "-Dcom.eteks.sweethome3d.applicationFolders=$profile" --enable-native-access=ALL-UNNAMED --add-opens=java.desktop/java.awt=ALL-UNNAMED `
                --add-opens=java.desktop/sun.awt=ALL-UNNAMED "-Dsun.java2d.uiScale=$scale" `
                "-Djogamp.gluegen.UseTempJarCache=false" "-Duser.home=$PWD/out/desktop" `
                "-Djava.library.path=out/desktop/java3d-1.6/windows/amd64;out/desktop/yafaray/windows/x64" `
                -cp $classpath $test $folder $scenario
            if ($LASTEXITCODE) { throw "$scenario failed at scale $scale" }
        }
    }
} finally {
    Pop-Location
}
