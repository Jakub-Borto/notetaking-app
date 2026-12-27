# INST-1: starts the finished Windows folder and lists every file that appeared or changed outside of it, and every new registry key of the app.
# Usage: try_portable.ps1 <app folder>
param([string]$folder)
$folder = (Resolve-Path $folder).Path; $exe = Get-ChildItem $folder -Filter *.exe | Select-Object -First 1; $name = $exe.BaseName
$places = $env:APPDATA, $env:LOCALAPPDATA, $env:TEMP, "$env:USERPROFILE\AppData\LocalLow", $env:ProgramData
$reg = 'HKCU:\Software\JavaSoft', 'HKCU:\Software\Notetaking App', "HKCU:\Software\$name"
$before = $reg | ForEach-Object { Test-Path $_ }; $home0 = Get-ChildItem $env:USERPROFILE -Force | ForEach-Object Name
$start = Get-Date; Start-Sleep -m 1200; $p = Start-Process $exe.FullName -WorkingDirectory $env:SystemRoot -PassThru; Start-Sleep 9
& "$PSScriptRoot\close.ps1" $name
# Other programs write all the time. Only files whose path or neighbours point to this app or its libraries count.
$words = 'notetaking|skiko|sqlite|jna|jansi|kotlin|compose|pdfbox|fontbox|msal|hsperfdata|\.java|javafx|ktor'
$new = foreach ($d in $places) { Get-ChildItem $d -Recurse -Force -File -ErrorAction SilentlyContinue | Where-Object { $_.LastWriteTime -gt $start -and $_.FullName -match $words -and -not $_.FullName.StartsWith($folder) } | ForEach-Object FullName }
"files outside: $(@($new).Count)"; $new
"new in the user folder: " + ((Get-ChildItem $env:USERPROFILE -Force | ForEach-Object Name | Where-Object { $_ -notin $home0 }) -join ', ')
for ($i = 0; $i -lt $reg.Count; $i++) { if (-not $before[$i] -and (Test-Path $reg[$i])) { "new registry key: $($reg[$i])" } }
"data folder: " + ((Get-ChildItem "$folder\data" | ForEach-Object Name) -join ', ')
