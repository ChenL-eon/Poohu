$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$srcPath = 'G:\Logo\Poohu\Poohu.png'
$resRoot = 'E:\Demo\Poohu\app\src\main\res'
$outDir  = 'E:\Demo\Poohu\tools\icon-preview'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$src = [System.Drawing.Bitmap]::FromFile($srcPath)
$W = $src.Width; $H = $src.Height

# ---- 1. 提取白色主体为带 alpha 的白色图层 ----
$rect = New-Object System.Drawing.Rectangle 0, 0, $W, $H
$srcData = $src.LockBits($rect, [System.Drawing.Imaging.ImageLockMode]::ReadOnly, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$stride = $srcData.Stride
$buf = New-Object byte[] ($stride * $H)
[System.Runtime.InteropServices.Marshal]::Copy($srcData.Scan0, $buf, 0, $buf.Length)
$src.UnlockBits($srcData)
$src.Dispose()

$glyph = New-Object byte[] ($stride * $H)
for ($y = 0; $y -lt $H; $y++) {
    $row = $y * $stride
    $tY = $y / ($H - 1)
    for ($x = 0; $x -lt $W; $x++) {
        $i = $row + $x * 4
        $g = $buf[$i + 1]
        $t = ($x / ($W - 1) + $tY) / 2
        $gbg = 14 + 104 * $t
        $a = ($g - $gbg - 6) / (255 - $gbg - 6)
        if ($a -lt 0.35) { $a = 0 } elseif ($a -gt 1) { $a = 1 }
        else { $a = ($a - 0.35) / 0.65 }
        $glyph[$i]     = 255
        $glyph[$i + 1] = 255
        $glyph[$i + 2] = 255
        $glyph[$i + 3] = [byte][math]::Round($a * 255)
    }
}

$glyphBmp = New-Object System.Drawing.Bitmap ($W, $H, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$dstData = $glyphBmp.LockBits($rect, [System.Drawing.Imaging.ImageLockMode]::WriteOnly, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
[System.Runtime.InteropServices.Marshal]::Copy($glyph, 0, $dstData.Scan0, $glyph.Length)
$glyphBmp.UnlockBits($dstData)

# 主体边界框（含 alpha 的紧包围盒）
$minX = $W; $minY = $H; $maxX = -1; $maxY = -1
for ($y = 0; $y -lt $H; $y++) {
    $row = $y * $stride
    for ($x = 0; $x -lt $W; $x++) {
        if ($glyph[$row + $x * 4 + 3] -gt 150) {
            if ($x -lt $minX) { $minX = $x }
            if ($x -gt $maxX) { $maxX = $x }
            if ($y -lt $minY) { $minY = $y }
            if ($y -gt $maxY) { $maxY = $y }
        }
    }
}
$bw = $maxX - $minX + 1
$bh = $maxY - $minY + 1
"glyph bbox: $minX,$minY ${bw}x${bh}"

$c1 = [System.Drawing.Color]::FromArgb(255, 0xEC, 0x0E, 0x20)
$c2 = [System.Drawing.Color]::FromArgb(255, 0xFA, 0x76, 0x81)

function New-Gradient([int]$size) {
    $bmp = New-Object System.Drawing.Bitmap ($size, $size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
        (New-Object System.Drawing.PointF 0, 0),
        (New-Object System.Drawing.PointF $size, $size),
        $c1, $c2)
    $g.FillRectangle($brush, 0, 0, $size, $size)
    $brush.Dispose()
    $g.Dispose()
    return $bmp
}

function Add-Glyph([System.Drawing.Bitmap]$canvas, [double]$widthRatio) {
    $g = [System.Drawing.Graphics]::FromImage($canvas)
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
    $targetW = [math]::Round($canvas.Width * $widthRatio)
    $targetH = [math]::Round($targetW * $bh / $bw)
    $dx = [math]::Round(($canvas.Width - $targetW) / 2)
    $dy = [math]::Round(($canvas.Height - $targetH) / 2)
    $dest = New-Object System.Drawing.Rectangle $dx, $dy, $targetW, $targetH
    $srcRect = New-Object System.Drawing.Rectangle $minX, $minY, $bw, $bh
    $g.DrawImage($glyphBmp, $dest, $srcRect, [System.Drawing.GraphicsUnit]::Pixel)
    $g.Dispose()
}

function Save-Png($bmp, [string]$path) {
    New-Item -ItemType Directory -Force -Path (Split-Path $path) | Out-Null
    $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
}

$densities = @(
    @{ name = 'mdpi';    layer = 108; legacy = 48  },
    @{ name = 'hdpi';    layer = 162; legacy = 72  },
    @{ name = 'xhdpi';   layer = 216; legacy = 96  },
    @{ name = 'xxhdpi';  layer = 324; legacy = 144 },
    @{ name = 'xxxhdpi'; layer = 432; legacy = 192 }
)

foreach ($d in $densities) {
    $layer = $d.layer
    $legacy = $d.legacy

    # 自适应层：背景渐变（满幅）、前景白色主体（占 44%，落在安全圆内）
    $bg = New-Gradient $layer
    Save-Png $bg "$resRoot\drawable-$($d.name)\ic_launcher_background.png"
    $bg.Dispose()

    $fg = New-Object System.Drawing.Bitmap ($layer, $layer, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    Add-Glyph $fg 0.44
    Save-Png $fg "$resRoot\drawable-$($d.name)\ic_launcher_foreground.png"
    $fg.Dispose()

    # 旧版方形图标：完整 logo 构图（主体占 66.6%，与原图一致）
    $square = New-Gradient $legacy
    Add-Glyph $square 0.666
    Save-Png $square "$resRoot\mipmap-$($d.name)\ic_launcher.png"
    $square.Dispose()

    # 旧版圆形图标：同构图，套圆形蒙版
    $tmp = New-Gradient $legacy
    Add-Glyph $tmp 0.62
    $round = New-Object System.Drawing.Bitmap ($legacy, $legacy, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($round)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
    $path = New-Object System.Drawing.Drawing2D.GraphicsPath
    $path.AddEllipse(0, 0, $legacy, $legacy)
    $g.SetClip($path)
    $g.DrawImage($tmp, 0, 0, $legacy, $legacy)
    $g.Dispose()
    $path.Dispose()
    $tmp.Dispose()
    Save-Png $round "$resRoot\mipmap-$($d.name)\ic_launcher_round.png"
    $round.Dispose()
}

# 预览图（不是资源）：方形完整 logo + 圆形自适应效果，方便肉眼确认
$preview = New-Object System.Drawing.Bitmap (1024, 512, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$g = [System.Drawing.Graphics]::FromImage($preview)
$g.Clear([System.Drawing.Color]::FromArgb(255, 0xF4, 0xF5, 0xF7))
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$sq = New-Gradient 512
Add-Glyph $sq 0.666
$g.DrawImage($sq, 0, 0, 512, 512)
$sq.Dispose()
$lg = New-Gradient 512
Add-Glyph $lg 0.44
$cl = New-Object System.Drawing.Drawing2D.GraphicsPath
$cl.AddEllipse(544, 16, 464, 464)
$g.SetClip($cl)
# 启动器实际可见区域是自适应图层中心 72/108（约 66.7%），按真实裁切预览
$visible = [int](512 * 72 / 108)
$cropX = [int]((512 - $visible) / 2)
$g.DrawImage($lg, (New-Object System.Drawing.Rectangle 544, 16, 464, 464), (New-Object System.Drawing.Rectangle $cropX, $cropX, $visible, $visible), [System.Drawing.GraphicsUnit]::Pixel)
$g.ResetClip()
$lg.Dispose()
$g.Dispose()
$cl.Dispose()
Save-Png $preview "$outDir\icon_preview.png"
$preview.Dispose()

# Play 商店 512 图标（纯方形 logo）
$store = New-Gradient 512
Add-Glyph $store 0.666
Save-Png $store "$outDir\icon-512.png"
$store.Dispose()

$glyphBmp.Dispose()
'DONE'