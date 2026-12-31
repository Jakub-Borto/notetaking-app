# Puts pictures on one sheet, two next to each other.  Usage: sheet2.ps1 <target> <picture> [<picture> ...]
param([string]$to, [Parameter(ValueFromRemainingArguments=$true)][string[]]$p)
Add-Type -AssemblyName System.Drawing; $rows=[Math]::Ceiling($p.Count/2); $b=New-Object System.Drawing.Bitmap 2000,($rows*640); $g=[System.Drawing.Graphics]::FromImage($b); $g.InterpolationMode='HighQualityBicubic'; $g.Clear([System.Drawing.Color]::Gray); $n=0
foreach($f in $p){ $i=[System.Drawing.Image]::FromFile($f); $k=[Math]::Min(990/$i.Width,630/$i.Height); $g.DrawImage($i,[single](($n%2)*1000),[single]([Math]::Floor($n/2)*640),[single]($i.Width*$k),[single]($i.Height*$k)); $i.Dispose(); $n++ }
$g.Dispose(); $b.Save($to); $b.Dispose()
