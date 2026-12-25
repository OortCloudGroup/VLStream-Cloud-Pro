param([ValidateSet('All','Stage','Package')][string]$Step='All')
$ErrorActionPreference='Stop'
$build=[IO.Path]::GetFullPath("$PSScriptRoot\../../codex/cms-exe-x64")
$compiler="$env:WINDIR/Microsoft.NET/Framework64/v4.0.30319/csc.exe"
if($Step -eq 'All'){
    rtk bypass python "$PSScriptRoot\prepare.py" prepare
    if($LASTEXITCODE){exit $LASTEXITCODE}
}
rtk bypass $compiler /nologo /optimize+ /codepage:65001 /target:exe /platform:x64 /define:MAKEICON /r:System.Drawing.dll "/out:$build\MakeIcon.exe" "$PSScriptRoot\Icon.cs"
if($LASTEXITCODE){exit $LASTEXITCODE}
rtk bypass "$build\MakeIcon.exe" "$build\VLStream.ico"
if($LASTEXITCODE){exit $LASTEXITCODE}
rtk bypass $compiler /nologo /optimize+ /codepage:65001 /target:winexe /platform:x64 /r:System.Drawing.dll /r:System.Windows.Forms.dll /r:System.IO.Compression.dll /r:Microsoft.CSharp.dll "/win32manifest:$PSScriptRoot\setup.manifest" "/win32icon:$build\VLStream.ico" "/out:$build\Setup.exe" "$PSScriptRoot\Icon.cs" "$PSScriptRoot\Setup.cs"
if($LASTEXITCODE){exit $LASTEXITCODE}
$task=if($Step -eq 'Stage'){'sync'}else{'bundle'}
rtk bypass python "$PSScriptRoot\prepare.py" $task
if($LASTEXITCODE){exit $LASTEXITCODE}
