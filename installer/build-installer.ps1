$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    $env:JAVA_HOME = 'C:\Users\querr\AppData\Local\Programs\jdk-21\jdk-21.0.13.1+2'
    Write-Host '1/2 Building Lumix Windows x64 self-contained distribution...' -ForegroundColor Cyan
    & '.\gradlew.bat' ':desktop:createDistributable' '--no-configuration-cache'
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed with exit code $LASTEXITCODE" }

    $isccPaths = @(
        "$env:LOCALAPPDATA\Programs\Inno Setup 6\ISCC.exe",
        'C:\Program Files (x86)\Inno Setup 6\ISCC.exe',
        'C:\Program Files\Inno Setup 6\ISCC.exe'
    )
    $iscc = $isccPaths | Where-Object { Test-Path $_ } | Select-Object -First 1
    if (-not $iscc) { throw 'Inno Setup 6 (ISCC.exe) not found.' }

    Write-Host '2/2 Packaging Lumix-Windows-Setup.exe...' -ForegroundColor Cyan
    & $iscc (Join-Path $root 'installer\LumixSetup.iss')
    if ($LASTEXITCODE -ne 0) { throw "ISCC failed with exit code $LASTEXITCODE" }

    $out = Get-Item (Join-Path $root 'Lumix-Windows-Setup.exe')
    Write-Host "Done: $($out.FullName) ($([math]::Round($out.Length / 1MB, 2)) MB)" -ForegroundColor Green
} finally {
    Pop-Location
}
