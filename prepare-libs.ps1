param(
    [Parameter(Mandatory)] [string] $Create,
    [Parameter(Mandatory)] [string] $Sable,
    [Parameter(Mandatory)] [string] $Photomancy103
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$libs = Join-Path $PSScriptRoot 'libs'
New-Item -ItemType Directory -Path (Join-Path $libs 'verification') -Force | Out-Null
function Stage([string] $source, [string] $name, [string] $sha1) {
    $target = Join-Path $libs $name
    $hash = (Get-FileHash -LiteralPath $source -Algorithm SHA1).Hash
    if ($sha1 -and $hash -ne $sha1) { throw "Unexpected version for $name" }
    if (Test-Path -LiteralPath $target) {
        if ((Get-FileHash -LiteralPath $target -Algorithm SHA1).Hash -ne $hash) { throw "Existing file differs: $name" }
    } else { Copy-Item -LiteralPath $source -Destination $target }
}
Stage $Create 'create-1.21.1-6.0.10.jar' '0e97e49837bed766e6f28a4c95b04885d6acc353'
Stage $Sable 'sable.jar' ''
Stage $Photomancy103 'verification/sable-photomancy-1.0.3.jar' '2bd3a749c59bc4f5ad17b2d25adae6588ea09fba'
foreach ($source in $Create, $Sable) {
    $zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $source).Path)
    try {
        foreach ($entry in $zip.Entries) {
            if ($entry.FullName -notmatch '^META-INF/jarjar/(flywheel-|Registrate-|ponder-|sable-companion-)[^/]+\.jar$') { continue }
            $name = if ($entry.Name -like 'sable-companion-*') { 'companion.jar' } else { $entry.Name }
            $target = Join-Path $libs $name
            if (!(Test-Path -LiteralPath $target)) { [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target) }
        }
    } finally { $zip.Dispose() }
}
