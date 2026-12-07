# Windows packaging. EXE/MSI installers require WiX 3 on PATH.
param([ValidateSet('app-image','exe','msi')][string]$Type = 'app-image')
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot)
$output = 'target\installer'
if (Test-Path $output) { throw "Remove $output manually before rebuilding; existing files were preserved." }
mvn package
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
New-Item -ItemType Directory "$output\input", "$output\dist" | Out-Null
Copy-Item target\libs\*.jar "$output\input"
Copy-Item target\todo-app-desktop-1.0.0.jar "$output\input"

# jpackage defaults to the Java icon; build an .ico (PNG-embedded entries) from the app PNGs.
$sizes = 16, 32, 48, 256
$pngs = $sizes | ForEach-Object { ,[IO.File]::ReadAllBytes("src\main\resources\icons\app-icon-$_.png") }
$ms = New-Object IO.MemoryStream
$w = New-Object IO.BinaryWriter $ms
$w.Write([uint16]0); $w.Write([uint16]1); $w.Write([uint16]$sizes.Count)
$offset = 6 + 16 * $sizes.Count
for ($i = 0; $i -lt $sizes.Count; $i++) {
    $dim = if ($sizes[$i] -eq 256) { 0 } else { $sizes[$i] }
    $w.Write([byte]$dim); $w.Write([byte]$dim); $w.Write([byte]0); $w.Write([byte]0)
    $w.Write([uint16]1); $w.Write([uint16]32); $w.Write([uint32]$pngs[$i].Length); $w.Write([uint32]$offset)
    $offset += $pngs[$i].Length
}
foreach ($p in $pngs) { $w.Write($p) }
$w.Flush()
$icon = Join-Path (Get-Location) "$output\app.ico"
[IO.File]::WriteAllBytes($icon, $ms.ToArray())

$arguments = @('--type', $Type, '--name', 'TodoApp', '--app-version', '1.0.0',
    '--input', "$output\input", '--main-jar', 'todo-app-desktop-1.0.0.jar',
    '--main-class', 'com.example.todo.Launcher', '--dest', "$output\dist", '--icon', $icon)
if ($Type -ne 'app-image') {
    $arguments += '--win-menu', '--win-shortcut', '--win-dir-chooser', '--win-upgrade-uuid', '7b1d4c52-3f0e-4a4b-9a55-6e0c1f2a8d31'
}
jpackage @arguments
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
