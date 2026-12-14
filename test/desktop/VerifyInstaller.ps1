# Read-only inspection of the actual MSI generated for the Windows installer.
[CmdletBinding()]
param([string]$Version = '7.6.1')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$msi = Join-Path $root "install\windows\build\temp\msi\Sweet Home 3D-$Version.msi"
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
$properties = @{}
Read-InstallerRows Property @('Property','Value') | ForEach-Object { $properties[$_.Property] = $_.Value }
if ($properties.ALLUSERS -ne '1' -or $properties.ProductVersion -ne $Version -or
    $properties.UpgradeCode -ne '{159AFC0E-B980-4E0C-9A78-B6AF218917B4}') {
    throw "Unexpected scope, version or upgrade code for $msi"
}
$directory = Read-InstallerRows Directory @('Directory','DefaultDir') |
    Where-Object { $_.Directory -eq 'INSTALLDIR' }
if ($directory.DefaultDir -notmatch 'Sweet Home 3D JDK 25$') { throw 'Incorrect install folder' }
$rows = Read-InstallerRows Registry @('Root','Key','Name','Value')
foreach ($ext in 'sh3d','sh3x','sh3f','sh3t','sh3l','sh3p') {
    $key = "Software\Classes\.$ext"
    if ($rows | Where-Object { $_.Key -eq $key -and !$_.Name }) { throw "Replaces .$ext default" }
    if (!($rows | Where-Object { $_.Root -eq 2 -and $_.Key -eq "$key\OpenWithProgids" -and
            $_.Name -eq 'SweetHome3D.Desktop25' })) { throw "Missing .$ext registration" }
}
if (!($rows | Where-Object { $_.Key -eq 'Software\Classes\SweetHome3D.Desktop25\shell\open\command' -and
        $_.Value -eq '"[INSTALLDIR]Sweet Home 3D.exe" -open "%1"' })) { throw 'Invalid Open with command' }
if (!(Read-InstallerRows Shortcut @('Name') | Where-Object { $_.Name -match 'Sweet Home 3D$' })) {
    throw 'Missing Start menu shortcut'
}
Write-Output 'MSI scope, version, upgrade ID, folder, shortcut and six Open with registrations verified.'
