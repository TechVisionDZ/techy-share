# Generates legacy launcher icon PNGs (square + round) at all Android densities.
# Renders the same Techy Share motif as the adaptive vector icon:
#   - emerald -> forest diagonal gradient background
#   - white sender node, accent (#36D98A) receiver node
#   - white send arrow (top), accent receive arrow (bottom)
Add-Type -AssemblyName System.Drawing

$outDir = Join-Path $PSScriptRoot "..\app\src\main\res"

$densities = @{
    "mdpi"    = 48
    "hdpi"    = 72
    "xhdpi"   = 96
    "xxhdpi"  = 144
    "xxxhdpi" = 192
}

$emerald = [System.Drawing.Color]::FromArgb(255, 11, 64, 33)    # 0B4021
$forest  = [System.Drawing.Color]::FromArgb(255, 6, 28, 19)     # 062813
$white   = [System.Drawing.Color]::FromArgb(255, 255, 255, 255)
$accent  = [System.Drawing.Color]::FromArgb(255, 54, 217, 138)  # 36D98A
$glow    = [System.Drawing.Color]::FromArgb(46, 54, 217, 138)   # ~18% accent

function New-Icon {
    param([int]$Px, [bool]$Round, [string]$Path)

    $bmp = New-Object System.Drawing.Bitmap $Px, $Px
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $s = $Px / 108.0

    # Clip: circle for round icons, rounded rect (18% radius) otherwise.
    $clip = New-Object System.Drawing.Drawing2D.GraphicsPath
    if ($Round) {
        $clip.AddEllipse(0, 0, $Px, $Px)
    } else {
        $r = $Px * 0.18
        $clip.AddArc(0, 0, $r * 2, $r * 2, 180, 90)
        $clip.AddArc($Px - $r * 2, 0, $r * 2, $r * 2, 270, 90)
        $clip.AddArc($Px - $r * 2, $Px - $r * 2, $r * 2, $r * 2, 0, 90)
        $clip.AddArc(0, $Px - $r * 2, $r * 2, $r * 2, 90, 90)
        $clip.CloseFigure()
    }
    $g.SetClip($clip)

    # Background gradient (diagonal, matching the vector adaptive background)
    $rect = New-Object System.Drawing.Rectangle 0, 0, $Px, $Px
    $brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, $emerald, $forest, 45.0
    $g.FillRectangle($brush, $rect)

    # Soft accent glow behind the motif
    $glowR = 38 * $s
    $glowBrush = New-Object System.Drawing.SolidBrush $glow
    $g.FillEllipse($glowBrush, 54 * $s - $glowR, 54 * $s - $glowR, $glowR * 2, $glowR * 2)

    # Glyph helper
    function Pt { param($x, $y) New-Object System.Drawing.PointF ((54 * $s) + ($x - 54) * $s), ((54 * $s) + ($y - 54) * $s) }

    # Left device node (white)
    $whiteBrush = New-Object System.Drawing.SolidBrush $white
    $lr = 8 * $s
    $lp = Pt 30 54
    $g.FillEllipse($whiteBrush, $lp.X - $lr, $lp.Y - $lr, $lr * 2, $lr * 2)

    # Right device node (accent)
    $accentBrush = New-Object System.Drawing.SolidBrush $accent
    $rp = Pt 78 54
    $g.FillEllipse($accentBrush, $rp.X - $lr, $rp.Y - $lr, $lr * 2, $lr * 2)

    # Arrows: shafts (round-cap pens) + heads (filled triangles)
    $pen = New-Object System.Drawing.Pen $white, (5.0 * $s)
    $pen.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
    $pen.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
    $a1 = Pt 43 46.5; $b1 = Pt 61 46.5
    $g.DrawLine($pen, $a1, $b1)
    $pen2 = New-Object System.Drawing.Pen $accent, (5.0 * $s)
    $pen2.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
    $pen2.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
    $a2 = Pt 65 61.5; $b2 = Pt 47 61.5
    $g.DrawLine($pen2, $a2, $b2)

    function Head {
        param($p1, $p2, $p3, [System.Drawing.Brush]$Brush)
        $gp = New-Object System.Drawing.Drawing2D.GraphicsPath
        $gp.AddPolygon([System.Drawing.PointF[]]@($p1, $p2, $p3))
        $g.FillPath($Brush, $gp)
    }
    Head (Pt 59 40) (Pt 69 46.5) (Pt 59 53) $whiteBrush
    Head (Pt 49 55) (Pt 39 61.5) (Pt 49 68) $accentBrush

    $g.Dispose()
    $bmp.Save($Path, [System.Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
    Write-Host "Wrote $Path ($Px px)"
}

foreach ($density in $densities.Keys) {
    $px = $densities[$density]
    $dir = Join-Path $outDir "mipmap-$density"
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
    New-Icon -Px $px -Round $false -Path (Join-Path $dir "ic_launcher.png")
    New-Icon -Px $px -Round $true  -Path (Join-Path $dir "ic_launcher_round.png")
}
Write-Host "Done."
