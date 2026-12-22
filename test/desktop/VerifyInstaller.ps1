# Read-only inspection of the actual MSI generated for the Windows installer.
[CmdletBinding()]
param([string]$Version = '7.6.5')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$image = Join-Path $root "install\windows\build\Arwana 3D Home Design"
$jar = "Arwana3DHomeDesign-$Version.jar"
$standalone = Get-FileHash -LiteralPath (Join-Path $root "install\$jar")
$packaged = Get-FileHash -LiteralPath (Join-Path $image "app\$jar")
if ($standalone.Hash -ne $packaged.Hash) { throw 'Launcher and standalone JAR differ' }
$runtime = Get-Content -Raw -LiteralPath (Join-Path $image 'runtime\release')
function Assert-X64Image([string]$File) {
    $stream = [IO.BinaryReader]::new([IO.File]::OpenRead($File))
    try {
        $stream.BaseStream.Position = 0x3c
        $stream.BaseStream.Position = $stream.ReadInt32()
        if ($stream.ReadUInt32() -ne 0x4550 -or $stream.ReadUInt16() -ne 0x8664) {
            throw "Expected x64 image in $File"
        }
    } finally { $stream.Dispose() }
}
Assert-X64Image (Join-Path $image 'runtime\bin\server\jvm.dll')
$cycles = Join-Path $image 'app\cycles'
Assert-X64Image (Join-Path $cycles 'blender.exe')
foreach ($asset in 'copyright.txt','license','5.3\scripts\addons_core\cycles\__init__.py',
         '5.3\scripts\addons_core\cycles\lib','5.3\datafiles\colormanagement\config.ocio','5.3\python') {
    if (!(Test-Path -LiteralPath (Join-Path $cycles $asset))) { throw "Missing Cycles asset $asset" }
}
Assert-X64Image (Join-Path $image 'Arwana 3D Home Design.exe')
Get-ChildItem -LiteralPath (Join-Path $image 'runtime') -File -Recurse |
    Where-Object { $_.Extension -in '.dll','.exe' } |
    ForEach-Object { Assert-X64Image $_.FullName }
if ($runtime -notmatch 'JAVA_VERSION="25[."]') {
    throw 'Unexpected bundled Java runtime'
}
Write-Output "Java 25 x64 and matching SHA256 $($standalone.Hash)"
$msi = Join-Path $root "install\windows\build\temp\msi\Arwana 3D Home Design-$Version.msi"
$installer = New-Object -ComObject WindowsInstaller.Installer
$database = $installer.OpenDatabase($msi, 0)
function Read-InstallerRows([string]$Table, [string[]]$Columns) {
    $query = $database.OpenView('SELECT `' + ($Columns -join '`,`') + '` FROM `' + $Table + '`')
    try {
        [void]$query.Execute()
        while ($row = $query.Fetch()) {
            $data = @{}
            for ($i = 0; $i -lt $Columns.Count; $i++) {
                $data[$Columns[$i]] = $row.StringData($i + 1)
            }
            [pscustomobject]$data
        }
    } finally {
        [void]$query.Close()
    }
}
if (!(Read-InstallerRows File @('FileName') | Where-Object { $_.FileName -match '(^|\|)blender\.exe$' })) {
    throw 'Private rendering runtime missing from MSI'
}
$properties = @{}
Read-InstallerRows Property @('Property','Value') | ForEach-Object { $properties[$_.Property] = $_.Value }
if ($properties.ProductName -ne 'Arwana 3D Home Design' -or $properties.Manufacturer -ne 'Arwana') {
    throw 'Incorrect product name or publisher'
}
if ($properties.ALLUSERS -ne '1' -or $properties.ProductVersion -ne $Version -or
    $properties.UpgradeCode -ne '{159AFC0E-B980-4E0C-9A78-B6AF218917B4}') {
    throw "Unexpected scope, version or upgrade code for $msi"
}
$directory = Read-InstallerRows Directory @('Directory','DefaultDir') |
    Where-Object { $_.Directory -eq 'INSTALLDIR' }
if ($directory.DefaultDir -notmatch 'Arwana 3D Home Design$') { throw 'Incorrect install folder' }
$rows = Read-InstallerRows Registry @('Root','Key','Name','Value')
foreach ($entry in @(
    @('Software\Classes\SweetHome3D.Desktop25','Arwana 3D Home Design'),
    @('Software\Classes\SweetHome3D.Desktop25\DefaultIcon','"[INSTALLDIR]Arwana 3D Home Design.exe",0')
)) {
    if (!($rows | Where-Object { $_.Key -eq $entry[0] -and $_.Value -eq $entry[1] })) {
        throw "Missing branded registry entry $($entry[0])"
    }
}
foreach ($ext in 'sh3d','sh3x','sh3f','sh3t','sh3l','sh3p') {
    $key = "Software\Classes\.$ext"
    if ($rows | Where-Object { $_.Key -eq $key -and !$_.Name }) { throw "Replaces .$ext default" }
    if (!($rows | Where-Object { $_.Root -eq 2 -and $_.Key -eq "$key\OpenWithProgids" -and
            $_.Name -eq 'SweetHome3D.Desktop25' })) { throw "Missing .$ext registration" }
}
if (!($rows | Where-Object { $_.Key -eq 'Software\Classes\SweetHome3D.Desktop25\shell\open\command' -and
        $_.Value -eq '"[INSTALLDIR]Arwana 3D Home Design.exe" -open "%1"' })) { throw 'Invalid Open with command' }
if (!(Read-InstallerRows Shortcut @('Name') | Where-Object { $_.Name -match 'Arwana 3D Home Design$' })) {
    throw 'Missing Start menu shortcut'
}
Write-Output 'MSI scope, version, upgrade ID, folder, shortcut and six Open with registrations verified.'
