param([switch]$RefreshCatalog,[switch]$NoLaunch,[switch]$DownloadQwen8B)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
function CheckExit([string]$step) { if ($LASTEXITCODE -ne 0) { throw "$step failed (exit $LASTEXITCODE)" } }
function RefreshPath {
    $env:Path = [Environment]::GetEnvironmentVariable("Path","Machine")+";"+[Environment]::GetEnvironmentVariable("Path","User")+";"+$env:Path
}
function InstallWinget([string]$id) {
    if (!(Get-Command winget -ErrorAction SilentlyContinue)) { throw "WinGet not found. Install App Installer or $id manually." }
    & winget install --id $id -e --accept-package-agreements --accept-source-agreements
    CheckExit "WinGet $id"
    RefreshPath
}
$disk = Get-PSDrive -Name (Get-Item $PSScriptRoot).PSDrive.Name
if ($disk.Free -lt 5GB) { throw "Need at least 5 GB free for dependencies." }
if (!(Test-Path ".venv\Scripts\python.exe")) {
    $found = $false
    if (Get-Command py -ErrorAction SilentlyContinue) {
        & py -3.11 -c "import struct; assert struct.calcsize('P')==8"
        $found = ($LASTEXITCODE -eq 0)
    }
    if (!$found) { InstallWinget "Python.Python.3.11" }
    if (Get-Command py -ErrorAction SilentlyContinue) { & py -3.11 -m venv .venv }
    else {
        $p = Join-Path $env:LOCALAPPDATA "Programs\Python\Python311\python.exe"
        if (!(Test-Path $p)) { throw "Python not found; reopen PowerShell." }
        & $p -m venv .venv
    }
    CheckExit "Create virtual environment"
}
$python = ".\.venv\Scripts\python.exe"
& $python -c "import struct,sys; assert sys.version_info[:2]==(3,11) and struct.calcsize('P')==8"
CheckExit "Verify Python"
& $python -m pip install -r requirements.txt
CheckExit "Install dependencies"
& $python -m unittest discover -s tests -v
CheckExit "Unit tests"
& $python benchmark.py
CheckExit "Hardware profile"
try {
    if ($RefreshCatalog) { & $python catalog.py --refresh } else { & $python catalog.py }
    CheckExit "Card catalog"
} catch { Write-Warning "Catalog unavailable: $_. Existing cache retained; demo still works." }
if ($DownloadQwen8B) {
    if ($disk.Free -lt 12GB) { throw "Need at least 12 GB free for optional Ollama/model." }
    if (!(Get-Command ollama -ErrorAction SilentlyContinue)) { InstallWinget "Ollama.Ollama" }
    if (!(Get-Command ollama -ErrorAction SilentlyContinue)) { throw "Ollama not on PATH; reopen PowerShell." }
    $local = & ollama list
    if ($LASTEXITCODE -ne 0) { throw "Start Ollama from Windows Start menu then rerun." }
    if (!($local -match '^qwen3:8b\s')) {
        & ollama pull qwen3:8b
        CheckExit "Download Qwen3 8B"
    }
    Write-Host "Qwen3 8B downloaded for isolated testing only; not loaded by Nami."
}
if (!$NoLaunch) { & $python app.py; CheckExit "Nami Royal" }
