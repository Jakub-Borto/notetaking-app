# Takes a picture of one window of a program, never of the rest of the screen. Usage: window.ps1 <process name> out.png [only from this folder]
param([string]$name, [string]$out, [string]$folder = "")
Add-Type -AssemblyName System.Drawing
Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; public static class W { [DllImport("user32.dll")] public static extern bool PrintWindow(IntPtr h, IntPtr dc, uint f); [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out R r); [DllImport("user32.dll")] public static extern bool SetProcessDPIAware(); public struct R { public int L, T, Rt, B; } }'
[W]::SetProcessDPIAware() | Out-Null
$p = Get-Process | Where-Object { $_.ProcessName -eq $name -and $_.MainWindowHandle -ne 0 -and (-not $folder -or $_.Path -like "$folder\*") } | Select-Object -First 1
if (-not $p) { "No window of $name"; exit 1 }
$r = New-Object W+R; [W]::GetWindowRect($p.MainWindowHandle, [ref]$r) | Out-Null
$b = New-Object Drawing.Bitmap ($r.Rt - $r.L), ($r.B - $r.T); $g = [Drawing.Graphics]::FromImage($b); $dc = $g.GetHdc()
[W]::PrintWindow($p.MainWindowHandle, $dc, 2) | Out-Null; $g.ReleaseHdc($dc); $b.Save($out); "$($b.Width) x $($b.Height), $($p.MainWindowTitle), $([math]::Round($p.WorkingSet64/1MB)) MB"
