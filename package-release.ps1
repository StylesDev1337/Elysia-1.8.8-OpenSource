param(
    [switch]$SkipBuild
)

# Build a self-contained, double-clickable Windows app image for Elysia Launcher
# (uses the JDK's jpackage; no WiX / installer needed for --type app-image).

$ErrorActionPreference = "Stop"
Set-Location -LiteralPath $PSScriptRoot

function Info([string]$msg) { Write-Host "[package] $msg" -ForegroundColor Cyan }
function Fail([string]$msg) { Write-Host "[package] ERROR: $msg" -ForegroundColor Red; exit 1 }

try {
    if (-not $SkipBuild) {
        Info "Running gradlew installDist ..."
        & .\gradlew.bat installDist --console=plain -q
        if ($LASTEXITCODE -ne 0) { Fail "gradlew installDist failed (exit $LASTEXITCODE)" }
    }

    $gradle = [IO.File]::ReadAllText((Join-Path $PSScriptRoot "build.gradle"), [Text.Encoding]::UTF8)
    $m = [regex]::Match($gradle, "(?m)^\s*version\s*=\s*['""]([^'""]+)['""]")
    if (-not $m.Success) { Fail "Cannot read version from build.gradle" }
    $version = $m.Groups[1].Value.Trim()

    $libDir = Join-Path $PSScriptRoot "build\install\ElysiaLauncher\lib"
    $mainJar = "ElysiaLauncher-$version.jar"
    if (-not (Test-Path -LiteralPath (Join-Path $libDir $mainJar))) { Fail "Missing $mainJar in $libDir; run without -SkipBuild" }

    $dest = Join-Path $PSScriptRoot "build\package"
    $appDir = Join-Path $dest "ElysiaLauncher"
    if (Test-Path -LiteralPath $appDir) { Remove-Item -LiteralPath $appDir -Recurse -Force }
    if (-not (Test-Path -LiteralPath $dest)) { New-Item -ItemType Directory -Path $dest | Out-Null }

    $jpackage = (Get-Command jpackage -ErrorAction SilentlyContinue)
    if (-not $jpackage) { Fail "jpackage not found (need JDK 21)" }

    Info "Running jpackage (app-image, runtime + JavaFX jars bundled) ..."
    & jpackage --type app-image `
        --name ElysiaLauncher `
        --app-version $version `
        --vendor "Elysia" `
        --description "Elysia Launcher for Minecraft 1.8.8" `
        --input $libDir `
        --main-jar $mainJar `
        --main-class dev.elysia.launcher.LauncherApp `
        --dest $dest `
        --add-modules java.net.http,java.desktop,java.logging,java.xml,java.prefs,jdk.crypto.ec,jdk.crypto.mscapi,jdk.unsupported,jdk.zipfs,javafx.controls,javafx.swing `
        --java-options "-Dfile.encoding=UTF-8"
    if ($LASTEXITCODE -ne 0) { Fail "jpackage failed (exit $LASTEXITCODE)" }

    $exe = Join-Path $appDir "ElysiaLauncher.exe"
    if (-not (Test-Path -LiteralPath $exe)) { Fail "Expected exe not found: $exe" }
    Info "App image: $appDir"

    $zip = Join-Path $PSScriptRoot "build\ElysiaLauncher-$version-windows-x64.zip"
    if (Test-Path -LiteralPath $zip) { Remove-Item -LiteralPath $zip -Force }
    Info "Creating zip ..."
    Compress-Archive -Path $appDir -DestinationPath $zip -CompressionLevel Optimal
    if (-not (Test-Path -LiteralPath $zip)) { Fail "Zip creation failed" }

    $sha = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.ToLower()
    $size = (Get-Item -LiteralPath $zip).Length
    Info "Done: $zip ($([math]::Round($size / 1MB, 1)) MB)"
    Info "SHA-256: $sha"
    exit 0
} catch {
    Fail $_.Exception.Message
}
