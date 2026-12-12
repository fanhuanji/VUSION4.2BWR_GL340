param([string]$SdccBin = "", [string]$OutputDir = "build/firmware")
$ErrorActionPreference = "Stop"
Push-Location $PSScriptRoot
$originalPath = $env:Path
try {
    if (!$SdccBin) { $SdccBin = Split-Path (Get-Command sdcc.exe).Source }
    $env:Path = "$(Resolve-Path $SdccBin);$originalPath"
    $compiler = Join-Path $SdccBin "sdcc.exe"
    $flags = @("-mmcs51", "-pcc2510fx", "--iram-size", "256", "--xram-loc", "0xF000",
        "--xram-size", "0xF00", "--code-size", "32768", "--model-small", "--std-sdcc11",
        "--opt-code-speed", "-Isrc")
    New-Item -ItemType Directory -Force -Path $OutputDir | Out-Null
    $objects = @()
    foreach ($source in "main","hal_clock","nfc/i2c","display/epd","flash/flash","time/time") {
        $obj = Join-Path $OutputDir ((Split-Path $source -Leaf) + ".rel")
        & $compiler @flags -c "src/$source.c" -o $obj
        if ($LASTEXITCODE) { throw "Compilation failed: $source" }
        $objects += $obj
    }
    $image = Join-Path $OutputDir "cc.ihx"
    & $compiler @flags @objects -o $image
    if ($LASTEXITCODE) { throw "Link failed" }
    & (Join-Path $SdccBin "makebin.exe") -p -s 32768 $image (Join-Path $OutputDir "cc.bin")
    if ($LASTEXITCODE) { throw "makebin failed" }
    Get-Item (Join-Path $OutputDir "cc.bin") | Select-Object FullName,Length
} finally {
    $env:Path = $originalPath
    Pop-Location
}
