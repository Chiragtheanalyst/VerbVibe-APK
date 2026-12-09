Add-Type -AssemblyName PresentationCore, WindowsBase

# 1. Locate the saved feature graphic in current folder or Downloads (ignoring existing icons)
$downloadsDir = Join-Path $env:USERPROFILE "Downloads"
$searchPaths = @(".")
if (Test-Path $downloadsDir) { $searchPaths += $downloadsDir }

$f = @(Get-ChildItem -Path $searchPaths -File -ErrorAction SilentlyContinue |
    Where-Object {
        $_.Extension -match '^\.(png|jpg|jpeg|webp)$' -and
        $_.Name -notmatch '^(verbvibe-playstore-icon-512|verbvibe-feature-graphic-1024x500|ar-icon-raw.*|logo)\.' -and
        ($_.Name -match 'feature|graphic|Gemini_Generated|9a0134c6' -or $_.LastWriteTime -gt (Get-Date).AddMinutes(-30))
    } |
    Sort-Object LastWriteTime -Descending) | Select-Object -First 1

if (-not $f) {
    Write-Host "Could not find the saved feature graphic in project folder or Downloads." -ForegroundColor Red
    Write-Host "Files in current folder:" -ForegroundColor Yellow
    Get-ChildItem -File | Select-Object Name, LastWriteTime
    return
}

Write-Host "Using source image: $($f.FullName)" -ForegroundColor Cyan

# 2. Decode image via WPF (handles PNG, JPG, and WebP-in-PNG seamlessly)
$uri = New-Object System.Uri($f.FullName)
$decoder = [System.Windows.Media.Imaging.BitmapDecoder]::Create(
    $uri,
    [System.Windows.Media.Imaging.BitmapCreateOptions]::PreservePixelFormat,
    [System.Windows.Media.Imaging.BitmapCacheOption]::OnLoad
)
$frame = $decoder.Frames[0]

# 3. Resize to exact 1024 x 500 px and save as PNG
$scaleX = 1024.0 / $frame.PixelWidth
$scaleY = 500.0 / $frame.PixelHeight
$transformed = New-Object System.Windows.Media.Imaging.TransformedBitmap(
    $frame,
    (New-Object System.Windows.Media.ScaleTransform($scaleX, $scaleY))
)

$outPath = "verbvibe-feature-graphic-1024x500.png"
$encoder = New-Object System.Windows.Media.Imaging.PngBitmapEncoder
$encoder.Frames.Add([System.Windows.Media.Imaging.BitmapFrame]::Create($transformed))
$stream = [System.IO.File]::Open($outPath, [System.IO.FileMode]::Create)
$encoder.Save($stream)
$stream.Close()

$kb = [Math]::Round((Get-Item $outPath).Length / 1KB, 1)
Write-Host "Created $outPath (1024x500 PNG, $kb KB — ready for Google Play Console)!" -ForegroundColor Green
