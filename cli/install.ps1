$ErrorActionPreference = 'Stop'
if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT -or $env:PROCESSOR_ARCHITECTURE -ne 'AMD64') { throw 'Unsupported operating system or architecture' }
$asset = 'omnia-windows-x86_64.zip'
$base = 'https://github.com/juny0955/omnia/releases'
if ($env:OMNIA_VERSION) {
    if ($env:OMNIA_VERSION -notmatch '^[A-Za-z0-9._-]+$') { throw 'Invalid tag' }
    $base += '/download/' + $env:OMNIA_VERSION
} else { $base += '/latest/download' }
$tmp = Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString())
New-Item -ItemType Directory -Path $tmp | Out-Null
$staged = $null
try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    Invoke-WebRequest "$base/$asset" -OutFile (Join-Path $tmp $asset) -UseBasicParsing
    Invoke-WebRequest "$base/SHA256SUMS" -OutFile (Join-Path $tmp 'SHA256SUMS') -UseBasicParsing
    $checksumLines = @(Get-Content (Join-Path $tmp 'SHA256SUMS') | Where-Object { $_ -match ('^[a-fA-F0-9]{64}  ' + [regex]::Escape($asset) + '$') })
    if ($checksumLines.Count -ne 1) { throw 'Missing or invalid checksum' }
    $expected = $checksumLines[0].Substring(0, 64)
    if ((Get-FileHash (Join-Path $tmp $asset) -Algorithm SHA256).Hash -ne $expected) { throw 'Checksum mismatch' }
    Expand-Archive (Join-Path $tmp $asset) -DestinationPath (Join-Path $tmp 'extract')
    $dir = if ($env:OMNIA_INSTALL_DIR) { $env:OMNIA_INSTALL_DIR } else { Join-Path $env:LOCALAPPDATA 'Omnia\bin' }
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $dir = (Resolve-Path -LiteralPath $dir).ProviderPath
    $staged = Join-Path $dir ('.omnia-' + [guid]::NewGuid().ToString() + '.tmp')
    Copy-Item (Join-Path $tmp 'extract\omnia.exe') $staged
    $destination = Join-Path $dir 'omnia.exe'
    if (Test-Path $destination) { [IO.File]::Replace($staged, $destination, [NullString]::Value) } else { [IO.File]::Move($staged, $destination) }
    Write-Host "Installed $destination"
    Write-Host "Run omnia login <server-url> to log in and sync."
    if (($env:PATH -split ';') -notcontains $dir) { Write-Host "Add $dir to your PATH." }
} finally {
    if ($staged -and (Test-Path $staged)) { Remove-Item -Force $staged }
    Remove-Item -Recurse -Force $tmp
}
