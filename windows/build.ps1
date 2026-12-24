param([switch]$Test)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$framework = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319'
if (-not (Test-Path "$framework\csc.exe")) {
    $framework = Join-Path $env:WINDIR 'Microsoft.NET\Framework\v4.0.30319'
}
$null = New-Item -ItemType Directory -Path build -Force

# An ICO directory can reference an unmodified PNG for each size.
$icons = foreach ($dpi in 'mdpi','hdpi','xhdpi','xxhdpi','xxxhdpi') {
    $path = Resolve-Path "..\app\src\main\res\mipmap-$dpi\ic_launcher.png"
    ,([IO.File]::ReadAllBytes($path.Path))
}
$icon = [IO.BinaryWriter]::new([IO.File]::Create("$PSScriptRoot\build\Juzhong.ico"))
try {
    $icon.Write([uint16]0)
    $icon.Write([uint16]1)
    $icon.Write([uint16]$icons.Count)
    $offset = 6 + 16 * $icons.Count
    foreach ($png in $icons) {
        $icon.Write([byte]$png[19])
        $icon.Write([byte]$png[23])
        $icon.Write([uint16]0)
        $icon.Write([uint16]1)
        $icon.Write([uint16]32)
        $icon.Write([int]$png.Length)
        $icon.Write([int]$offset)
        $offset += $png.Length
    }
    foreach ($png in $icons) { $icon.Write([byte[]]$png) }
} finally { $icon.Dispose() }

$refs = @('System.dll','System.Core.dll','System.Xaml.dll','System.Web.Extensions.dll',
          'WPF\PresentationCore.dll','WPF\PresentationFramework.dll','WPF\WindowsBase.dll')
$flags = foreach ($ref in $refs) { "/reference:$framework\$ref" }
$flags += '/nologo','/codepage:65001','/optimize+','/warnaserror+','/win32icon:build\Juzhong.ico',
          '/resource:Window.xaml,Window.xaml','/win32manifest:app.manifest'
$code = @('Library.cs','Reader.cs','Desktop.cs')
& "$framework\csc.exe" @flags /target:winexe /out:build\Juzhong.exe @code
if ($LASTEXITCODE) { throw 'Windows build failed' }
if ($Test) {
    $flags += "/reference:$framework\WPF\UIAutomationProvider.dll","/reference:$framework\WPF\UIAutomationTypes.dll"
    & "$framework\csc.exe" @flags /target:exe /out:build\Tests.exe /main:Juzhong.Tests @code Tests.cs
    if ($LASTEXITCODE) { throw 'Test build failed' }
    & .\build\Tests.exe
    if ($LASTEXITCODE) { throw 'Tests failed' }
}
Copy-Item ..\LICENSE build\LICENSE -Force
Copy-Item README.md build\README.md -Force
Compress-Archive -LiteralPath build\Juzhong.exe,build\README.md,build\LICENSE -DestinationPath build\Juzhong-Windows.zip -Force
Write-Output "Built $PSScriptRoot\build\Juzhong.exe"
