# Download MediaPipe HandLandmarker model and synthesize offline WAV audio cues
$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $PSScriptRoot
$AssetsDir = Join-Path $ProjectRoot "app\src\main\assets"
$ModelPath = Join-Path $AssetsDir "hand_landmarker.task"
$ModelUrl = "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task"

New-Item -ItemType Directory -Force -Path $AssetsDir | Out-Null

if (-not (Test-Path $ModelPath)) {
    Write-Host "Downloading hand_landmarker.task from MediaPipe official storage..."
    curl.exe -L --fail --output $ModelPath $ModelUrl
    Write-Host "Saved model to $ModelPath"
} else {
    Write-Host "Model already exists at $ModelPath"
}

Write-Host "Generating offline radar beep & lock chime WAV files..."
python (Join-Path $PSScriptRoot "generate_audio_cues.py")
Write-Host "Done!"
