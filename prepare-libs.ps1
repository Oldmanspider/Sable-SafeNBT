param(
    [Parameter(Mandatory)] [string] $Create,
    [Parameter(Mandatory)] [string] $Sable,
    [Parameter(Mandatory)] [string] $Photomancy103
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$libs = Join-Path $PSScriptRoot 'libs'
$lock = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'sable-lock.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$sableHash = (Get-FileHash -LiteralPath $Sable -Algorithm SHA256).Hash
$matchesFound = @($lock.PSObject.Properties | Where-Object { $_.Value.sha256 -eq $sableHash })
if ($matchesFound.Count -ne 1) { throw "Unrecognized Sable SHA-256: $sableHash. See sable-lock.json." }
$release = $matchesFound[0]
$nested = $release.Value.nested

function StreamHash([System.IO.Compression.ZipArchiveEntry] $entry) {
    $stream = $entry.Open()
    try { (Get-FileHash -InputStream $stream -Algorithm SHA256).Hash }
    finally { $stream.Dispose() }
}

function Stage([string] $source, [string] $name, [string] $sha256) {
    $target = Join-Path $libs $name
    if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash -ne $sha256) { throw "Unexpected SHA-256 for $name" }
    if (Test-Path -LiteralPath $target) {
        if ((Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash -ne $sha256) { throw "Existing file differs: $name. Use a clean libs directory." }
    } else { Copy-Item -LiteralPath $source -Destination $target }
}
New-Item -ItemType Directory -Path (Join-Path $libs 'verification') -Force | Out-Null
Stage $Sable 'sable.jar' $release.Value.sha256
Stage $Create 'create-1.21.1-6.0.10.jar' 'ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a'
Stage $Photomancy103 'verification/sable-photomancy-1.0.3.jar' '962d515684dfaefb94890cd771d64739eaa39105631628b3403062b2bfccdf13'
foreach ($source in 'sable.jar', 'create-1.21.1-6.0.10.jar') {
    $zip = [IO.Compression.ZipFile]::OpenRead((Join-Path $libs $source))
    try {
        if ($source -eq 'sable.jar') {
            $entries = @($zip.Entries | Where-Object { $_.FullName -cmatch '^META-INF/jarjar/.*\.jar$' })
            $expected = @($nested.PSObject.Properties)
            if ($entries.Count -ne $expected.Count) { throw 'Unexpected Sable nested JAR count' }
            foreach ($file in $expected) {
                $entry = $zip.GetEntry('META-INF/jarjar/' + $file.Name)
                if (!$entry -or (StreamHash $entry) -ne $file.Value) { throw "Unexpected Sable nested dependency: $($file.Name)" }
            }
        }
        foreach ($entry in $zip.Entries) {
            if ($entry.FullName -notmatch '^META-INF/jarjar/(flywheel-|Registrate-|ponder-|sable-companion-)[^/]+\.jar$') { continue }
            $name = if ($entry.Name -like 'sable-companion-*') { 'companion.jar' } else { $entry.Name }
            $target = Join-Path $libs $name
            if (!(Test-Path -LiteralPath $target)) { [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target) }
            if ((Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash -ne (StreamHash $entry)) {
                throw "Extracted dependency differs from $source`: $name"
            }
        }
    } finally { $zip.Dispose() }
}
Write-Output "Verified Sable $($release.Name) and its nested JARs: $sableHash"
