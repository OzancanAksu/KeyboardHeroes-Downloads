# Builds the Microsoft Store package. Run on Windows with the Windows SDK:
#   ./windows-store/build.ps1        -> windows-store-build/KeyboardHeroes-Store-v4.51.0.msix
# The package stays unsigned: Microsoft signs it after certification.
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$ProgressPreference='SilentlyContinue'
$here=$PSScriptRoot
$root=Split-Path -Parent $here
$work=Join-Path $root 'windows-store-build'
$stage=Join-Path $work 'package'
if(Test-Path $work){Remove-Item -LiteralPath $work -Recurse -Force}
New-Item -ItemType Directory -Force -Path $stage | Out-Null
$source=Join-Path $here 'StoreLauncher.cs'
if((Get-Content -LiteralPath $source -Raw) -notmatch 'const string Version="(\d+\.\d+\.\d+)"'){throw 'Version missing in StoreLauncher.cs'}
$version=$Matches[1]
$identity=Get-Content -LiteralPath (Join-Path $here 'identity.json') -Raw | ConvertFrom-Json
# MouseLock and GoogleSignIn are the very files of the published website app.
$shared=Join-Path $root 'windows-publish/v4.51.0/desktop-launcher'
$sdkVersion='1.0.4314.35'
$nuget=Join-Path $work 'webview2.zip'
Invoke-WebRequest -Uri "https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/$sdkVersion/microsoft.web.webview2.$sdkVersion.nupkg" -OutFile $nuget -TimeoutSec 120
$sdk=Join-Path $work 'webview2'
Expand-Archive -LiteralPath $nuget -DestinationPath $sdk -Force
$lib=Join-Path $sdk 'lib/net462'
Copy-Item -LiteralPath (Join-Path $lib 'Microsoft.Web.WebView2.Core.dll'),(Join-Path $lib 'Microsoft.Web.WebView2.WinForms.dll'),(Join-Path $sdk 'runtimes/win-x64/native/WebView2Loader.dll') -Destination $stage
foreach($file in Get-ChildItem -LiteralPath $stage -Filter '*.dll'){
 $signature=Get-AuthenticodeSignature -LiteralPath $file.FullName
 if($signature.Status -ne 'Valid' -or $signature.SignerCertificate.Subject -notmatch 'O=Microsoft Corporation'){throw "Not Microsoft's file: $($file.Name)"}
}
$csc='C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$exe=Join-Path $stage 'KeyboardHeroes.exe'
& $csc /nologo /target:winexe /platform:x64 /optimize+ "/out:$exe" "/win32icon:$(Join-Path $here 'art/KeyboardHeroes.ico')" /reference:System.dll /reference:System.Core.dll /reference:System.Drawing.dll /reference:System.Windows.Forms.dll /reference:System.Web.Extensions.dll "/reference:$(Join-Path $stage 'Microsoft.Web.WebView2.Core.dll')" "/reference:$(Join-Path $stage 'Microsoft.Web.WebView2.WinForms.dll')" $source (Join-Path $shared 'MouseLock.cs') (Join-Path $shared 'GoogleSignIn.cs')
if($LASTEXITCODE -ne 0){throw 'StoreLauncher compilation failed'}
if([Reflection.AssemblyName]::GetAssemblyName($exe).Version.ToString() -ne "$version.0"){throw 'The app and its version constant differ'}
Copy-Item -LiteralPath (Join-Path $here 'Assets') -Destination $stage -Recurse
$manifest=Get-Content -LiteralPath (Join-Path $here 'AppxManifest.xml') -Raw
foreach($pair in @(@('{{NAME}}',$identity.name),@('{{PUBLISHER}}',$identity.publisher),@('{{PUBLISHER_DISPLAY_NAME}}',$identity.publisherDisplayName),@('{{VERSION}}',$version))){
 $manifest=$manifest.Replace($pair[0],[Security.SecurityElement]::Escape($pair[1]))
}
if($manifest.Contains('{{')){throw 'A value is missing in AppxManifest.xml'}
[IO.File]::WriteAllText((Join-Path $stage 'AppxManifest.xml'),$manifest)
$kits=Get-ChildItem 'C:\Program Files (x86)\Windows Kits\10\bin\10.*\x64\makeappx.exe' | Sort-Object {[Version]$_.Directory.Parent.Name} | Select-Object -Last 1
if(!$kits){throw 'Windows SDK missing'}
$bin=$kits.DirectoryName
$pri=Join-Path $work 'priconfig.xml'
& "$bin\makepri.exe" createconfig /cf $pri /dq en-US /pv 10.0.0 /o | Out-Null
if($LASTEXITCODE -ne 0){throw 'makepri config failed'}
# One resources.pri with every size, not one package per language and scale.
[xml]$config=Get-Content -LiteralPath $pri -Raw
$packaging=$config.resources.SelectSingleNode('packaging')
if($packaging){[void]$config.resources.RemoveChild($packaging);$config.Save($pri)}
& "$bin\makepri.exe" new /pr $stage /cf $pri /mn (Join-Path $stage 'AppxManifest.xml') /of (Join-Path $stage 'resources.pri') /o | Out-Null
if($LASTEXITCODE -ne 0){throw 'makepri failed'}
$package=Join-Path $work "KeyboardHeroes-Store-v$version.msix"
& "$bin\makeappx.exe" pack /d $stage /p $package /o
if($LASTEXITCODE -ne 0){throw 'makeappx refused the package'}
Write-Host "PASS package $package bytes=$((Get-Item $package).Length) SHA256=$((Get-FileHash -LiteralPath $package).Hash)"
if(!$identity.fromPartnerCenter){Write-Host '::warning::identity.json still holds placeholder values: this package cannot be uploaded to Partner Center yet.'}
