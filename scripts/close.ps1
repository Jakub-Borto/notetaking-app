# Closes the window of a program like a user would, and says how long the program needed to end. Usage: close.ps1 <process name>
param([string]$name)
$p = Get-Process | Where-Object { $_.ProcessName -eq $name -and $_.MainWindowHandle -ne 0 } | Select-Object -First 1
if (-not $p) { "No window of $name"; exit 1 }
$t = [Diagnostics.Stopwatch]::StartNew(); $p.CloseMainWindow() | Out-Null; if ($p.WaitForExit(25000)) { "Closed after $($t.ElapsedMilliseconds) ms, exit code $($p.ExitCode)" } else { "Still running after 25 s" }
