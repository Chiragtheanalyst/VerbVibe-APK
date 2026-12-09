Add-Type -AssemblyName PresentationCore, WindowsBase

$inAppLogoPath = "www\assets\logo.png"
$sourceIcon    = "verbvibe-playstore-icon-512.png"

if (-not (Test-Path $sourceIcon)) {
    Write-Host "Missing $sourceIcon in project root." -ForegroundColor Red
    return
}

# 1. Decode verbvibe-playstore-icon-512.png and overwrite www\assets\logo.png (256x256 PNG)
$uri = New-Object System.Uri((Resolve-Path $sourceIcon).Path)
$decoder = [System.Windows.Media.Imaging.BitmapDecoder]::Create(
    $uri,
    [System.Windows.Media.Imaging.BitmapCreateOptions]::PreservePixelFormat,
    [System.Windows.Media.Imaging.BitmapCacheOption]::OnLoad
)
$frame = $decoder.Frames[0]

$scaleX = 256.0 / $frame.PixelWidth
$scaleY = 256.0 / $frame.PixelHeight
$transformed = New-Object System.Windows.Media.Imaging.TransformedBitmap(
    $frame,
    (New-Object System.Windows.Media.ScaleTransform($scaleX, $scaleY))
)
$encoder = New-Object System.Windows.Media.Imaging.PngBitmapEncoder
$encoder.Frames.Add([System.Windows.Media.Imaging.BitmapFrame]::Create($transformed))
$stream = [System.IO.File]::Open($inAppLogoPath, [System.IO.FileMode]::Create)
$encoder.Save($stream)
$stream.Close()

$kb = [Math]::Round((Get-Item $inAppLogoPath).Length / 1KB, 1)
Write-Host "Updated $inAppLogoPath (256x256 PNG, $kb KB)" -ForegroundColor Green

# 2. Sync Capacitor web assets to Android if npx/cap is configured
if (Test-Path "capacitor.config.json" -or Test-Path "capacitor.config.ts") {
    npx cap copy android
    Write-Host "Copied updated www/assets/logo.png into Android assets!" -ForegroundColor Green
}

# 3. Bump versionCode 10 -> 11 and versionName "1.9" -> "1.10"
$gradlePath = "android\app\build.gradle"
if (Test-Path $gradlePath) {
    $gradle = Get-Content $gradlePath -Raw
    $gradle = $gradle -replace 'versionCode\s+10', 'versionCode 11'
    $gradle = $gradle -replace 'versionName\s+"1\.9"', 'versionName "1.10"'
    Set-Content -Path $gradlePath -Value $gradle -NoNewline
    Write-Host "Updated $gradlePath to versionCode 11 / versionName 1.10" -ForegroundColor Green
}

if (Test-Path "package.json") {
    $pkg = Get-Content "package.json" -Raw
    $pkg = $pkg -replace '"version":\s*"1\.9(\.0)?"', '"version": "1.10.0"'
    Set-Content -Path "package.json" -Value $pkg -NoNewline
    Write-Host "Updated package.json to 1.10.0" -ForegroundColor Green
}
