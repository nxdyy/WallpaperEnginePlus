<#
.SYNOPSIS
Build the sample hotfix DEX and produce a signed hotfix.zip.

.DESCRIPTION
Only for testing the hot-update pipeline. For real hotfixes, replace the
sources under hotfix-sample/src or pass -SourceDir, then run this script.

.EXAMPLE
  .\build-sample-hotfix.ps1 -StorePass ******
#>
param(
    [string]$SourceDir = "",
    [string]$OutDir = "",
    [Parameter(Mandatory = $true)][string]$StorePass,
    [string]$Keystore = "C:\Users\nxdyy\Documents\android studio keys\nxdyy",
    [string]$Alias = "nxdyy",
    [string]$LibPath = ""
)

$ErrorActionPreference = "Stop"
$repo = Split-Path $PSScriptRoot -Parent
if (-not $SourceDir) { $SourceDir = Join-Path $PSScriptRoot "hotfix-sample\src" }
if (-not $OutDir) { $OutDir = Join-Path $PSScriptRoot "hotfix-sample\out" }

Write-Host "Building module classes..."
& (Join-Path $repo "gradlew.bat") :app:compileDebugKotlin --offline -q
if ($LASTEXITCODE -ne 0) { throw "gradle compileDebugKotlin failed" }

$apiClass = Get-ChildItem (Join-Path $repo "app\build") -Recurse -Filter "HotfixPatch.class" `
    -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $apiClass) { throw "HotfixPatch.class not found; run compileDebugKotlin first" }
$suffix = "io\wallpaper\soundfix\hotfix\HotfixPatch.class"
$classRoot = $apiClass.FullName.Substring(0, $apiClass.FullName.Length - $suffix.Length)

$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME }
       elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT }
       elseif (Test-Path "H:\androidsdk") { "H:\androidsdk" }
       else { throw "Android SDK not found; set ANDROID_HOME" }

$d8 = Get-ChildItem (Join-Path $sdk "build-tools") -Directory |
    Sort-Object Name -Descending |
    ForEach-Object { Join-Path $_.FullName "d8.bat" } |
    Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $d8) { throw "d8.bat not found in build-tools" }

$androidJar = Get-ChildItem (Join-Path $sdk "platforms") -Directory |
    Sort-Object Name -Descending |
    ForEach-Object { Join-Path $_.FullName "android.jar" } |
    Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $androidJar) { throw "android.jar not found in platforms" }

$javaHome = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { Split-Path (Split-Path (Get-Command javac.exe).Source -Parent) -Parent }
$javac = Join-Path $javaHome "bin\javac.exe"
if (-not (Test-Path $javac)) { throw "javac.exe not found; set JAVA_HOME" }

$work = Join-Path $OutDir "work"
if (Test-Path $work) { Remove-Item $work -Recurse -Force }
New-Item -ItemType Directory -Force -Path (Join-Path $work "classes"), (Join-Path $work "dex") | Out-Null

$sources = Get-ChildItem $SourceDir -Recurse -Filter *.java | ForEach-Object { $_.FullName }
if (-not $sources) { throw "no .java sources under $SourceDir" }

Write-Host "Compiling patch sources..."
& $javac -source 11 -target 11 -encoding UTF-8 -cp "$classRoot;$androidJar" `
    -d (Join-Path $work "classes") $sources
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

$classFiles = Get-ChildItem (Join-Path $work "classes") -Recurse -Filter *.class |
    ForEach-Object { $_.FullName }

Write-Host "Dexing patch..."
& $d8 --release --lib $androidJar --classpath $classRoot --output (Join-Path $work "dex") $classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

$zip = Join-Path $OutDir "hotfix.zip"
$signArgs = @{
    DexPath = Join-Path $work "dex\classes.dex"
    OutZip = $zip
    Keystore = $Keystore
    StorePass = $StorePass
    Alias = $Alias
}
if ($LibPath) { $signArgs.LibPath = $LibPath }

& (Join-Path $PSScriptRoot "sign-hotfix.ps1") @signArgs
if ($LASTEXITCODE -ne 0) { throw "sign-hotfix.ps1 failed" }

Write-Host ""
Write-Host "Sample hotfix ready: $zip"
Write-Host "Unzip it into /data/data/io.wallpaperengine.weclient/files/wep_hotfix/current/ (root must contain classes.dex), then restart Wallpaper Engine."
