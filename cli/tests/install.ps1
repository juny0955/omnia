$ErrorActionPreference = 'Stop'
$installer = Join-Path $PSScriptRoot '..\install.ps1'
$testRoot = Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString())
$oldLocation = Get-Location
$oldInstallDir = $env:OMNIA_INSTALL_DIR
$oldVersion = $env:OMNIA_VERSION
New-Item -ItemType Directory -Path $testRoot | Out-Null
try {
    Set-Location $testRoot
    $env:OMNIA_INSTALL_DIR = 'relative\bin'
    Remove-Item Env:OMNIA_VERSION -ErrorAction SilentlyContinue
    $release = Join-Path $testRoot 'release'
    $package = Join-Path $testRoot 'package'
    New-Item -ItemType Directory -Path $release, $package | Out-Null
    $asset = 'omnia-windows-x86_64.zip'
    function Invoke-WebRequest {
        param([string]$Uri, [string]$OutFile, [switch]$UseBasicParsing)
        if (-not $Uri.StartsWith('https://github.com/juny0955/omnia/releases/')) { throw 'Unexpected URL' }
        Copy-Item (Join-Path $release ($Uri.Split('/')[-1])) $OutFile
    }
    function New-FakeRelease([string]$content) {
        [IO.File]::WriteAllText((Join-Path $package 'omnia.exe'), $content)
        $archive = Join-Path $release $asset
        Compress-Archive -Path (Join-Path $package 'omnia.exe') -DestinationPath $archive -Force
        $hash = (Get-FileHash $archive -Algorithm SHA256).Hash.ToLowerInvariant()
        [IO.File]::WriteAllText((Join-Path $release 'SHA256SUMS'), "$hash  $asset`n")
    }
    function Assert-Installed([string]$expected) {
        if ([IO.File]::ReadAllText((Join-Path $testRoot 'relative\bin\omnia.exe')) -ne $expected) { throw 'Installed content mismatch' }
    }
    New-FakeRelease 'first'
    & $installer
    Assert-Installed 'first'
    New-FakeRelease 'second'
    & $installer
    Assert-Installed 'second'
    [IO.File]::WriteAllText((Join-Path $release 'SHA256SUMS'), (('0' * 64) + "  $asset`n"))
    $failed = $false
    try { & $installer } catch { $failed = $true }
    if (-not $failed) { throw 'Expected checksum failure' }
    Assert-Installed 'second'
    [IO.File]::WriteAllText((Join-Path $release 'SHA256SUMS'), "missing`n")
    $failed = $false
    try { & $installer } catch { $failed = $true }
    if (-not $failed) { throw 'Expected missing checksum failure' }
    Assert-Installed 'second'
    Write-Host 'Windows installer tests passed'
} finally {
    Set-Location $oldLocation
    $env:OMNIA_INSTALL_DIR = $oldInstallDir
    $env:OMNIA_VERSION = $oldVersion
    Remove-Item -Recurse -Force $testRoot
}
