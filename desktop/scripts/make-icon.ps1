Add-Type -AssemblyName System.Drawing

function New-TempoIcon([int]$size) {
  $bmp = New-Object System.Drawing.Bitmap($size, $size)
  $g = [System.Drawing.Graphics]::FromImage($bmp)
  $g.SmoothingMode = 'AntiAlias'
  $g.InterpolationMode = 'HighQualityBicubic'
  $g.Clear([System.Drawing.Color]::FromArgb(255, 7, 8, 10))

  $accent = [System.Drawing.Color]::FromArgb(255, 216, 255, 62)
  $pen = New-Object System.Drawing.Pen($accent, [float]($size * 0.075))
  $pen.StartCap = 'Round'
  $pen.EndCap = 'Round'

  $cx = $size / 2.0
  $cy = $size / 2.0 + $size * 0.03
  $r  = $size * 0.30

  # stopwatch body ring
  $g.DrawEllipse($pen, [float]($cx - $r), [float]($cy - $r), [float](2 * $r), [float](2 * $r))

  # crown / stem at top
  $stemPen = New-Object System.Drawing.Pen($accent, [float]($size * 0.075))
  $stemPen.StartCap = 'Round'
  $stemPen.EndCap = 'Round'
  $g.DrawLine($stemPen, [float]$cx, [float]($cy - $r - $size * 0.015), [float]$cx, [float]($cy - $r - $size * 0.13))

  # side button
  $g.DrawLine($stemPen, [float]($cx + $r * 0.62), [float]($cy - $r * 0.80), [float]($cx + $r * 0.95), [float]($cy - $r * 1.13))

  # hands: one to 12, one to 4 (10:10-ish split like a stopwatch ad)
  $h1 = New-Object System.Drawing.Pen($accent, [float]($size * 0.065))
  $h1.StartCap = 'Round'; $h1.EndCap = 'Round'
  $g.DrawLine($h1, [float]$cx, [float]$cy, [float]$cx, [float]($cy - $r * 0.58))
  $rad4 = [Math]::PI / 3.0   # 60 degrees -> pointing at 4 o'clock
  $hx = $cx + [Math]::Sin($rad4) * $r * 0.48
  $hy = $cy - [Math]::Cos($rad4) * $r * 0.48
  $g.DrawLine($h1, [float]$cx, [float]$cy, [float]$hx, [float]$hy)

  # center dot
  $brush = New-Object System.Drawing.SolidBrush($accent)
  $dot = [float]($size * 0.05)
  $g.FillEllipse($brush, [float]($cx - $dot / 2), [float]($cy - $dot / 2), $dot, $dot)

  $g.Dispose()
  return $bmp
}

function Save-Png([int]$size, [string]$path) {
  $bmp = New-TempoIcon $size
  $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
  $bmp.Dispose()
}

function Save-Ico([string]$pngDir, [string]$outPath, [int[]]$sizes) {
  $ms = New-Object System.IO.MemoryStream
  $bw = New-Object System.IO.BinaryWriter($ms)
  $bw.Write([uint16]0)          # reserved
  $bw.Write([uint16]1)          # type: icon
  $bw.Write([uint16]$sizes.Count)
  $datas = @()
  foreach ($s in $sizes) {
    $png = [System.IO.File]::ReadAllBytes((Join-Path $pngDir "tempo-$s.png"))
    $datas += ,$png
    $bw.Write([byte]($(if ($s -ge 256) { 0 } else { $s })))  # width
    $bw.Write([byte]($(if ($s -ge 256) { 0 } else { $s })))  # height
    $bw.Write([byte]0)          # palette
    $bw.Write([byte]0)          # reserved
    $bw.Write([uint16]1)        # planes
    $bw.Write([uint16]32)       # bpp
    $bw.Write([uint32]$png.Length)
    $bw.Write([uint32]0)        # offset placeholder
  }
  $bw.Flush()
  $offset = 6 + 16 * $sizes.Count
  $bytes = $ms.ToArray()
  for ($i = 0; $i -lt $sizes.Count; $i++) {
    $offPos = 6 + 16 * $i + 12
    [BitConverter]::GetBytes([uint32]$offset).CopyTo($bytes, $offPos)
    $offset += $datas[$i].Length
  }
  $fs = [System.IO.File]::Create($outPath)
  $fs.Write($bytes, 0, $bytes.Length)
  foreach ($d in $datas) { $fs.Write($d, 0, $d.Length) }
  $fs.Close()
}

$dir = "E:\Personal Projects\Tempo\desktop\packaging"
New-Item -ItemType Directory -Force $dir | Out-Null
$tmp = Join-Path $env:TEMP "tempo-icon-gen"
New-Item -ItemType Directory -Force $tmp | Out-Null

$sizes = @(16, 24, 32, 48, 64, 128, 256)
foreach ($s in $sizes) { Save-Png $s (Join-Path $tmp "tempo-$s.png") }
Save-Ico $tmp (Join-Path $dir "icon.ico") $sizes

Copy-Item (Join-Path $tmp "tempo-256.png") (Join-Path $dir "icon.png") -Force
Write-Output "icon.ico written: $((Get-Item (Join-Path $dir 'icon.ico')).Length) bytes"
