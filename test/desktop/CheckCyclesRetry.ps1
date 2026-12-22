# Simulate a GPU failure in a test-only copy of the worker. The CPU retry uses real Cycles.
[CmdletBinding()]
param([string]$Version = '7.6.5', [switch]$Stall)
$ErrorActionPreference = 'Stop'
Push-Location (Resolve-Path (Join-Path $PSScriptRoot '../..'))
try {
    $image = 'install/windows/build/Arwana 3D Home Design/app'
    $blender = (Resolve-Path "$image/cycles/blender.exe").Path
    $jar = (Resolve-Path "$image/Arwana3DHomeDesign-$Version.jar").Path
    $override = Join-Path $PWD "out/retry-$([guid]::NewGuid())"
    $package = 'com/eteks/sweethome3d/j3d'
    $worker = Join-Path $override "$package/cycles_worker.py"
    [void](New-Item -ItemType Directory -Path (Split-Path $worker))
    $archive = [IO.Compression.ZipFile]::OpenRead($jar)
    try {
        $reader = [IO.StreamReader]::new($archive.GetEntry("$package/cycles_worker.py").Open())
        try { $script = $reader.ReadToEnd() } finally { $reader.Dispose() }
    } finally { $archive.Dispose() }
    $injection = @'
import sys
if sys.argv[-1] == 'auto':
    print('ARWANA1 DEVICE GPU', flush=True)
    raise RuntimeError('Simulated GPU initialization error')

'@
    Set-Content -LiteralPath $worker -Encoding utf8NoBOM -Value ($injection + [Environment]::NewLine + $script)
    $classpath = "$override;$jar;out/desktop;out/desktop/*;out/desktop/java3d-1.6/*"
    $options = @('--enable-native-access=ALL-UNNAMED', '--add-opens=java.desktop/java.awt=ALL-UNNAMED',
        '--add-opens=java.desktop/sun.awt=ALL-UNNAMED', '-Djogamp.gluegen.UseTempJarCache=false',
        '-Djava.library.path=out/desktop/java3d-1.6/windows/amd64;out/desktop/yafaray/windows/x64',
        "-Darwana.cycles.executable=$blender", '-Darwana.testRetry=true', '-cp', $classpath)
    if ($Stall) {
        $silent = @"
import pathlib, sys, time
marker = pathlib.Path("stalled")
if not marker.exists():
    marker.touch()
    print("ARWANA1 DEVICE CPU", flush=True)
    print("ARWANA1 READY", flush=True)
    sys.stdin.readline()
    time.sleep(210)
"@
        Set-Content -LiteralPath $worker -Encoding utf8NoBOM -Value ($silent + [Environment]::NewLine + $script)
        java @options com.eteks.sweethome3d.j3d.CyclesProgressTest --stall
        if ($LASTEXITCODE) { throw 'Cycles stall recovery failed' }
        return
    }
    java @options CyclesTest 2BedroomApartmentWithBowWindow Hall 256 extended
    if ($LASTEXITCODE) { throw 'Cycles retry test failed' }
    foreach ($scenario in 'storage','cpu','cancel') {
        $simulate = @"
import sys, time
mode = '$scenario'
if sys.argv[-1] == 'auto':
    print('ARWANA1 DEVICE GPU', flush=True)
    if mode == 'storage':
        print('ARWANA1 READY', flush=True)
        sys.stdin.readline()
        print('ARWANA1 STORAGE Simulated full temporary volume', flush=True)
    raise RuntimeError('Simulated GPU failure')
print('ARWANA1 DEVICE CPU', flush=True)
if mode == 'cancel':
    time.sleep(90)
raise RuntimeError('Simulated CPU failure')
"@
        Set-Content -LiteralPath $worker -Encoding utf8NoBOM -Value $simulate
        java @options CyclesTest --failure $scenario
        if ($LASTEXITCODE) { throw "Cycles failure handling failed for $scenario" }
    }
} finally {
    Pop-Location
}
