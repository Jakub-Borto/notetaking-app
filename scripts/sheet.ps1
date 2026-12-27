# Puts parts of screenshots next to each other. Usage: sheet.ps1 out.png "a.png:x,y,w,h:scale" ...
param([string]$out, [Parameter(ValueFromRemainingArguments)][string[]]$parts)
Add-Type -AssemblyName System.Drawing
$cut = foreach ($p in $parts) {
  $f, $r, $s = $p -split ':(?![\\/])'; if (-not (Test-Path $f)) { Write-Host "missing: $f"; continue }; $x, $y, $w, $h = $r -split ',' | ForEach-Object { [int]$_ }
  $i = [Drawing.Image]::FromFile((Resolve-Path $f)); if (-not $w) { $x = 0; $y = 0; $w = $i.Width; $h = $i.Height }
  $b = New-Object Drawing.Bitmap ([int]($w * [double]$s)), ([int]($h * [double]$s)); $g = [Drawing.Graphics]::FromImage($b); $g.InterpolationMode = 'HighQualityBicubic'
  $g.DrawImage($i, (New-Object Drawing.Rectangle 0, 0, $b.Width, $b.Height), $x, $y, $w, $h, 'Pixel'); $g.Dispose(); $i.Dispose(); $b
}
$x = 0; $y = 0; $row = 0; $at = New-Object Collections.ArrayList; foreach ($b in $cut) { if ($x -and $x + $b.Width -gt 1602) { $x = 0; $y += $row + 6; $row = 0 }; [void]$at.Add(@($b, $x, $y)); $x += $b.Width + 6; $row = [Math]::Max($row, $b.Height) }
$sheet = New-Object Drawing.Bitmap 1602, ($y + $row); $g = [Drawing.Graphics]::FromImage($sheet)
foreach ($a in $at) { $g.DrawImageUnscaled($a[0], $a[1], $a[2]) }; $sheet.Save($out)
