param(
    [Parameter(Mandatory)] [string] $Create,
    [Parameter(Mandatory)] [string] $Sable,
    [Parameter(Mandatory)] [string] $Photomancy101,
    [string] $Photomancy102,
    [string] $Photomancy103
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$libs = Join-Path $PSScriptRoot 'libs'
New-Item -ItemType Directory -Path (Join-Path $libs 'verification') -Force | Out-Null
function Get-Sha256([string] $path) {
    (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()
}
function Stage([string] $source, [string] $name, [string] $sha256) {
    $target = Join-Path $libs $name
    $hash = Get-Sha256 $source
    if ($hash -ne $sha256) { throw "Unexpected SHA-256 for $name" }
    if (Test-Path -LiteralPath $target) {
        if ((Get-Sha256 $target) -ne $hash) { throw "Existing file differs: $name" }
    } else { Copy-Item -LiteralPath $source -Destination $target }
}
function StageOptional([string] $source, [string] $name, [string] $sha256) {
    if ($source) {
        Stage $source $name $sha256
    } else {
        $existing = Join-Path $libs $name
        if ((Test-Path -LiteralPath $existing) -and ((Get-Sha256 $existing) -ne $sha256)) {
            throw "Existing file differs: $name"
        }
    }
}
Stage $Create 'create-1.21.1-6.0.10.jar' 'ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a'
Stage $Sable 'sable.jar' 'ab8727c58c190263d93c7b2b1f0e2fb0a541a1905ad3b3e999a5c254ee2b7716'
Stage $Photomancy101 'sable-photomancy-1.0.1.jar' '1d0805f537f27ce3160488331755497417514a3dfb30d5ca3fdca1b000e7e920'
StageOptional $Photomancy102 'verification/sable-photomancy-1.0.2.jar' '9996b78c15653f35ed78579382bb56cf899c261422923608d3fc2c2d4fc25f97'
StageOptional $Photomancy103 'verification/sable-photomancy-1.0.3.jar' '962d515684dfaefb94890cd771d64739eaa39105631628b3403062b2bfccdf13'
$nestedHashes = @{
    'companion.jar' = '873633e35046e3761b277ff8a1ecad0d55d9a3014fa81a0b084c9aecba1f3bed'
    'flywheel-neoforge-1.21.1-1.0.6.jar' = '31dda15c205eb596d3b3449ef03f6af7363a6cd35b3da4bfe916b304f9e5337e'
    'ponder-neoforge-1.0.82+mc1.21.1.jar' = '0cf4611ad853042b689ac386184c5bbe02950efcffddb49e5f604e82baddb0dc'
    'Registrate-MC1.21-1.3.0+67.jar' = '510f4041c41739f1d8ea8850ab8364d3e3a5fada8529beed5d9f479e2523db52'
}
$verifiedEmbedded = @{}
foreach ($source in $Create, $Sable) {
    $zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $source).Path)
    try {
        foreach ($entry in $zip.Entries) {
            if ($entry.FullName -notmatch '^META-INF/jarjar/(flywheel-|Registrate-|ponder-|sable-companion-)[^/]+\.jar$') { continue }
            $name = if ($entry.Name -like 'sable-companion-*') { 'companion.jar' } else { $entry.Name }
            if (-not $nestedHashes.ContainsKey($name)) { throw "No pinned SHA-256 for embedded JAR: $name" }
            $expected = $nestedHashes[$name]
            $target = Join-Path $libs $name
            if (Test-Path -LiteralPath $target) {
                if ((Get-Sha256 $target) -ne $expected) { throw "Existing embedded JAR differs: $name" }
            } else {
                try {
                    [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target)
                    if ((Get-Sha256 $target) -ne $expected) { throw "Unexpected SHA-256 for embedded JAR: $name" }
                } catch {
                    if (Test-Path -LiteralPath $target) { Remove-Item -LiteralPath $target -ErrorAction SilentlyContinue }
                    throw
                }
            }
            $verifiedEmbedded[$name] = $true
        }
    } finally { $zip.Dispose() }
}
foreach ($name in $nestedHashes.Keys) {
    if (-not $verifiedEmbedded.ContainsKey($name)) { throw "Required embedded JAR was not found: $name" }
}
