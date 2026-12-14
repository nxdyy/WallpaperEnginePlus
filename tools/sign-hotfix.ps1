<#
.SYNOPSIS
Build and sign a WallpaperEnginePlus hotfix zip from a classes.dex.

.DESCRIPTION
Package layout:
  hotfix.zip
  ├─ classes.dex
  └─ lib/arm64-v8a/libsoundfix.so   (optional)

The zip is signed with jarsigner using the nxdyy keystore (for distribution
self-check only; the loader does not verify the certificate).

.EXAMPLE
  .\sign-hotfix.ps1 -DexPath .\classes.dex -OutZip .\hotfix.zip -StorePass ******
#>
param(
    [Parameter(Mandatory = $true)][string]$DexPath,
    [string]$LibPath = "",
    [string]$OutZip = "hotfix.zip",
    [string]$Keystore = "C:\Users\nxdyy\Documents\android studio keys\nxdyy",
    [Parameter(Mandatory = $true)][string]$StorePass,
    [string]$Alias = "nxdyy"
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $DexPath)) { throw "classes.dex not found: $DexPath" }
if (-not (Test-Path $Keystore)) { throw "keystore not found: $Keystore" }
if ($LibPath -and -not (Test-Path $LibPath)) { throw "native lib not found: $LibPath" }

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$outFull = if ([IO.Path]::IsPathRooted($OutZip)) {
    $OutZip
} else {
    Join-Path (Get-Location) $OutZip
}
$outFull = [IO.Path]::GetFullPath($outFull)
if (Test-Path $outFull) { Remove-Item $outFull -Force }

$stream = [IO.File]::Open($outFull, [IO.FileMode]::CreateNew)
try {
    $archive = New-Object IO.Compression.ZipArchive($stream, [IO.Compression.ZipArchiveMode]::Create)
    try {
        $dexEntry = $archive.CreateEntry("classes.dex", [IO.Compression.CompressionLevel]::Optimal)
        $dexOut = $dexEntry.Open()
        try {
            $dexIn = [IO.File]::OpenRead($DexPath)
            try { $dexIn.CopyTo($dexOut) } finally { $dexIn.Dispose() }
        } finally {
            $dexOut.Dispose()
        }

        if ($LibPath) {
            $soEntry = $archive.CreateEntry("lib/arm64-v8a/libsoundfix.so",
                [IO.Compression.CompressionLevel]::Optimal)
            $soOut = $soEntry.Open()
            try {
                $soIn = [IO.File]::OpenRead($LibPath)
                try { $soIn.CopyTo($soOut) } finally { $soIn.Dispose() }
            } finally {
                $soOut.Dispose()
            }
        }
    } finally {
        $archive.Dispose()
    }
} finally {
    $stream.Dispose()
}

$jarsigner = Join-Path $env:JAVA_HOME "bin\jarsigner.exe"
if (-not (Test-Path $jarsigner)) {
    $jarsigner = (Get-Command jarsigner.exe -ErrorAction Stop).Source
}

& $jarsigner -keystore $Keystore -storepass $StorePass -sigalg SHA256withRSA `
    -digestalg SHA-256 $outFull $Alias
if ($LASTEXITCODE -ne 0) { throw "jarsigner failed" }

& $jarsigner -verify -verbose -certs $outFull | Select-Object -Last 5
if ($LASTEXITCODE -ne 0) { throw "jarsigner verify failed" }

Write-Host "Signed hotfix: $outFull"
