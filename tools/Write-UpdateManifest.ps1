param(
    [Parameter(Mandatory=$true)][string]$ApkPath,
    [Parameter(Mandatory=$true)][string]$Version,
    [Parameter(Mandatory=$true)][string]$Tag,
    [Parameter(Mandatory=$true)][string]$PackageName,
    [string]$OutputPath = 'update.json',
    [string]$AaptPath
)
$ErrorActionPreference = 'Stop'
$resolvedApk = (Resolve-Path -LiteralPath $ApkPath).Path
$item = Get-Item -LiteralPath $resolvedApk
$sha = (Get-FileHash -LiteralPath $resolvedApk -Algorithm SHA256).Hash.ToLowerInvariant()
if ($item.Extension -ne '.apk') { throw 'ApkPath must point to an .apk file.' }
if ($Tag -notmatch '^v?[0-9]+(\.[0-9]+){1,3}$' -or ($Tag -replace '^[vV]', '') -ne $Version) { throw 'Tag must match Version, with an optional leading v.' }
if ($sha -notmatch '^[0-9a-f]{64}$') { throw 'Could not calculate a valid SHA-256.' }
if (-not $AaptPath) {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }
    if ($sdk) {
        $AaptPath = Get-ChildItem -Path (Join-Path $sdk 'build-tools/*/aapt*') -File |
            Where-Object Name -in 'aapt', 'aapt.exe' |
            Sort-Object { [version]($_.Directory.Name -replace '-.*$','') } -Descending |
            Select-Object -First 1 -ExpandProperty FullName
    }
    if (-not $AaptPath) {
        $AaptPath = (Get-Command aapt -ErrorAction SilentlyContinue).Source
    }
}
if (-not $AaptPath) { throw 'Set ANDROID_HOME or pass -AaptPath to validate the APK metadata.' }
$packageLine = & $AaptPath dump badging $resolvedApk | Select-String '^package:' | Select-Object -First 1
if ($LASTEXITCODE -ne 0 -or -not $packageLine) {
    throw 'Could not read the Android package metadata.'
}
$metadata = [regex]::Match($packageLine.Line, "^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'")
if (-not $metadata.Success) { throw 'Unexpected Android package metadata.' }
if ($metadata.Groups[1].Value -ne $PackageName -or $metadata.Groups[3].Value -ne $Version) {
    throw 'APK package name or version differs from the requested manifest.'
}
$manifest = [ordered]@{
    schema = 1
    version = $Version
    versionCode = [long]$metadata.Groups[2].Value
    tag = $Tag
    apk = $item.Name
    size = [long]$item.Length
    sha256 = $sha
    package = $PackageName
}
$json = $manifest | ConvertTo-Json -Depth 3
$absoluteOutput = [System.IO.Path]::GetFullPath($OutputPath)
[System.IO.Directory]::CreateDirectory([System.IO.Path]::GetDirectoryName($absoluteOutput)) | Out-Null
[System.IO.File]::WriteAllText($absoluteOutput, $json + [Environment]::NewLine, [System.Text.UTF8Encoding]::new($false))
Write-Output "Wrote $absoluteOutput"
