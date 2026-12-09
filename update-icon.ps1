Add-Type -AssemblyName PresentationCore, WindowsBase

$srcPath = (Resolve-Path "ar-icon-raw-image.png").Path
$uri = New-Object System.Uri($srcPath)
$decoder = [System.Windows.Media.Imaging.BitmapDecoder]::Create(
    $uri,
    [System.Windows.Media.Imaging.BitmapCreateOptions]::PreservePixelFormat,
    [System.Windows.Media.Imaging.BitmapCacheOption]::OnLoad
)
$frame = $decoder.Frames[0]

function Save-WpfIcon($bitmapSource, $sz, $outPath) {
    $scaleX = [double]$sz / $bitmapSource.PixelWidth
    $scaleY = [double]$sz / $bitmapSource.PixelHeight
    $transformed = New-Object System.Windows.Media.Imaging.TransformedBitmap(
        $bitmapSource,
        (New-Object System.Windows.Media.ScaleTransform($scaleX, $scaleY))
    )
    $encoder = New-Object System.Windows.Media.Imaging.PngBitmapEncoder
    $encoder.Frames.Add([System.Windows.Media.Imaging.BitmapFrame]::Create($transformed))
    $stream = [System.IO.File]::Open($outPath, [System.IO.FileMode]::Create)
    $encoder.Save($stream)
    $stream.Close()
}

Save-WpfIcon $frame 512 "verbvibe-playstore-icon-512.png"
$kb = [Math]::Round((Get-Item "verbvibe-playstore-icon-512.png").Length / 1KB, 1)
Write-Host "Created verbvibe-playstore-icon-512.png (512x512 PNG, $kb KB)" -ForegroundColor Green

$sizes  = @{ "mipmap-mdpi"=48; "mipmap-hdpi"=72; "mipmap-xhdpi"=96; "mipmap-xxhdpi"=144; "mipmap-xxxhdpi"=192 }
$asizes = @{ "mipmap-mdpi"=108; "mipmap-hdpi"=162; "mipmap-xhdpi"=216; "mipmap-xxhdpi"=324; "mipmap-xxxhdpi"=432 }

foreach ($k in $sizes.Keys) {
    $d = "android\app\src\main\res\$k"
    if (Test-Path $d) {
        Save-WpfIcon $frame $sizes[$k] "$d\ic_launcher.png"
        Save-WpfIcon $frame $sizes[$k] "$d\ic_launcher_round.png"
        if (Test-Path "$d\ic_launcher_foreground.png") {
            Save-WpfIcon $frame $asizes[$k] "$d\ic_launcher_foreground.png"
        }
    }
}

Write-Host "Updated all Android mipmap launcher icons!" -ForegroundColor Green
