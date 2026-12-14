param([switch]$InstallConverter,[switch]$TrustCheckpoints,[int]$Size=896,[int]$Threads=12)
$ErrorActionPreference="Stop"
Set-Location $PSScriptRoot
function Check([string]$Step) { if ($LASTEXITCODE -ne 0) { throw "$Step failed (exit $LASTEXITCODE)" } }
if (!(Test-Path ".venv\Scripts\python.exe")) { throw "Run install.ps1 first." }
if ($Size -lt 320 -or $Size -gt 1280 -or $Size % 32 -ne 0) { throw "Size must be a multiple of 32, 320-1280." }
$models=Join-Path $PSScriptRoot "models\katacr"
New-Item -ItemType Directory -Force $models | Out-Null
$names=@("detector1_v0.7.13.pt","detector2_v0.7.13.pt")
$links=@("https://drive.google.com/file/d/1DMD-EYXa1qn8lN4JjPQ7UIuOMwaqS5w_/view","https://drive.google.com/file/d/1yEq-6liLhs_pUfipJM1E-tMj6l4FSbxD/view")
$missing=$false
for ($i=0;$i -lt $names.Count;$i++) {
    $p=Join-Path $models $names[$i]
    if (!(Test-Path $p)) { Write-Host "Download $($names[$i]) from $($links[$i])"; $missing=$true }
    else { Get-FileHash -Algorithm SHA256 $p | Format-List }
}
Write-Host "Weight directory: $models"
if ($missing) { Write-Host "Save both original files above in this directory. No automatic login."; exit 0 }
if (!$InstallConverter) { Write-Host "Weights present. Review provenance and rights; conversion is explicit."; exit 0 }
if (!$TrustCheckpoints) { throw "PyTorch .pt files can execute code. Only proceed with trusted original files and verified provenance. Use -TrustCheckpoints to acknowledge." }
$drive=Get-PSDrive -Name (Get-Item $PSScriptRoot).PSDrive.Name
if ($drive.Free -lt 10GB) { throw "Need at least 10 GB free for conversion environment." }
if (!(Test-Path ".vision-venv\Scripts\python.exe")) {
    & ".\.venv\Scripts\python.exe" -m venv .vision-venv
    Check "Create converter environment"
}
$python=".\.vision-venv\Scripts\python.exe"
& $python -m pip install "torch==2.6.0" "torchvision==0.21.0" --index-url https://download.pytorch.org/whl/cpu
Check "Install CPU PyTorch"
& $python -m pip install "numpy==1.26.4" "opencv-python<4.12" "ultralytics==8.1.24" "onnx==1.17.0" "onnxruntime>=1.18,<2" "psutil>=6,<8"
Check "Install exporter"
$source=Join-Path $models "upstream"
$sha="36ceb9fcfbd117c2ce3d97eacee435c1898eb7b8"
if (!(Test-Path (Join-Path $source ".git"))) {
    & git clone --no-checkout https://github.com/wty-yy/KataCR.git $source
    Check "Clone KataCR source"
}
& git -C $source checkout --detach $sha
Check "Pin upstream revision"
foreach ($name in $names) {
    $weight=Join-Path $models $name
    & $python convert_katacr.py --source $source --weight $weight --size $Size --threads $Threads --trust-checkpoint
    Check "Convert $name"
}
Write-Host "Conversion completed. Run benchmarks separately, using the generated manifest paths."
