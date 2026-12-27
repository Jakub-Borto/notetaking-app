# Counts how many pixels differ in an area of two screenshots. Usage: compare.ps1 a.png b.png x y w h
param($a, $b, [int]$x, [int]$y, [int]$w, [int]$h)
Add-Type -AssemblyName System.Drawing
Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @'
using System; using System.Drawing; using System.Drawing.Imaging; using System.Runtime.InteropServices;
public static class Diff { public static string Run(string a, string b, Rectangle r) {
  using (var p = new Bitmap(a)) using (var q = new Bitmap(b)) {
    var u = Read(p, r); var v = Read(q, r); int n = 0, m = 0; double sum = 0;
    for (int i = 0; i < u.Length; i += 4) { int d = Math.Max(Math.Abs(u[i]-v[i]), Math.Max(Math.Abs(u[i+1]-v[i+1]), Math.Abs(u[i+2]-v[i+2]))); if (d > 0) n++; if (d > m) m = d; if (d > 0) sum += u[i+1]-v[i+1]; }
    return "different pixels: " + n + " of " + u.Length / 4 + ", largest difference: " + m + ", first is brighter by " + Math.Round(n == 0 ? 0 : sum / n, 1) + " on average"; } }
  static byte[] Read(Bitmap b, Rectangle r) { var d = b.LockBits(r, ImageLockMode.ReadOnly, PixelFormat.Format32bppArgb); var o = new byte[r.Width*r.Height*4]; for (int y = 0; y < r.Height; y++) Marshal.Copy(d.Scan0 + y*d.Stride, o, y*r.Width*4, r.Width*4); b.UnlockBits(d); return o; } }
'@
[Diff]::Run((Resolve-Path $a), (Resolve-Path $b), (New-Object Drawing.Rectangle $x, $y, $w, $h))
