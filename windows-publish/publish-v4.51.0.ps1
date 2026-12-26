$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$ProgressPreference = 'SilentlyContinue'
$root=(Get-Location).Path
$version='4.51.0'
$baseVersion='4.35.0'
$expectedBaseSha='21617688265571251362cf3a19e43dd7122d70d6d457cd87d0b885b3f67b2465'
$source=Join-Path $root 'windows-publish/v4.51.0'
$work=Join-Path $root 'windows-build-451'
$stage=Join-Path $work 'KeyboardHeroes'
$baseZip=Join-Path $work 'KeyboardHeroes-Desktop-v4.35.0.zip'
$outZip=Join-Path $root 'updates/KeyboardHeroes-Desktop-v4.51.0.zip'
$outSetup=Join-Path $root 'KeyboardHeroesSetup.exe'
New-Item -ItemType Directory -Force -Path $work,$stage,(Join-Path $root 'updates') | Out-Null
if(!(Test-Path $source)){throw 'Missing v4.51.0 launcher source'}
$base='https://github.com/OzancanAksu/KeyboardHeroes-Downloads/releases/download/v4.35.0/KeyboardHeroes-Desktop-v4.35.0.zip'
$downloaded=$false
for($i=0;$i -lt 4;$i++){
 try{
  Invoke-WebRequest -Uri $base -OutFile $baseZip -TimeoutSec 120
  if((Get-FileHash -LiteralPath $baseZip -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expectedBaseSha){
   throw 'Published v4.35.0 ZIP SHA-256 mismatch'
  }
  $downloaded=$true;break
 }catch{if($i -eq 3){throw};Start-Sleep -Seconds 3}
}
if(!$downloaded){throw 'Unable to download verified v4.35.0 base ZIP'}
Expand-Archive -LiteralPath $baseZip -DestinationPath $stage -Force
foreach($name in @('KeyboardHeroes.exe','KeyboardHeroesUpdater.exe','dist/index.html','server.cjs','runtime/node.exe','Microsoft.Web.WebView2.Core.dll','Microsoft.Web.WebView2.WinForms.dll')){
 if(!(Test-Path -LiteralPath (Join-Path $stage $name))){throw "Missing baseline game file: $name"}
}
# Players always run the live game from the server. Only the app itself is new here;
# the bundled offline copy stays exactly as it was published in v3.2.0.
# Setup, launcher and updater are all freshly compiled from v4.51.0 C# source.
$csc='C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if(!(Test-Path $csc)){throw 'Microsoft .NET C# compiler missing'}
$launcher=(Join-Path $stage 'KeyboardHeroes.exe')
Add-Type -AssemblyName System.Drawing
$iconFile=Join-Path $work 'KeyboardHeroes.ico'
$icon=[Drawing.Icon]::ExtractAssociatedIcon($launcher)
try{
 if(!$icon){throw 'Baseline launcher icon missing'}
 $stream=[IO.File]::Create($iconFile)
 try{$icon.Save($stream)}finally{$stream.Dispose()}
}finally{if($icon){$icon.Dispose()}}
$cs=Join-Path $source 'desktop-launcher'
$webCore=Join-Path $stage 'Microsoft.Web.WebView2.Core.dll'
$webForms=Join-Path $stage 'Microsoft.Web.WebView2.WinForms.dll'
& $csc /nologo /target:winexe /platform:x64 "/out:$launcher" "/win32icon:$iconFile" /reference:System.dll /reference:System.Core.dll /reference:System.Drawing.dll /reference:System.Windows.Forms.dll /reference:System.Web.Extensions.dll "/reference:$webCore" "/reference:$webForms" (Join-Path $cs 'KeyboardHeroesLauncher.cs') (Join-Path $cs 'MouseLock.cs') (Join-Path $cs 'GoogleSignIn.cs')
if($LASTEXITCODE -ne 0){throw 'KeyboardHeroesLauncher v4.51.0 C# compilation failed'}
$updater=Join-Path $stage 'KeyboardHeroesUpdater.exe'
& $csc /nologo /target:winexe /platform:x64 "/out:$updater" "/win32icon:$iconFile" /reference:System.dll /reference:System.Core.dll /reference:System.Drawing.dll /reference:System.Windows.Forms.dll /reference:System.IO.Compression.dll /reference:System.IO.Compression.FileSystem.dll (Join-Path $cs 'KeyboardHeroesUpdater.cs')
if($LASTEXITCODE -ne 0){throw 'KeyboardHeroesUpdater v4.51.0 C# compilation failed'}
$mouseTest=Join-Path $work 'MouseLockTest.exe'
& $csc /nologo /target:exe /platform:x64 "/out:$mouseTest" /reference:System.dll /reference:System.Drawing.dll /reference:System.Windows.Forms.dll (Join-Path $cs 'MouseLock.cs') (Join-Path $source 'tests/MouseLockTest.cs')
if($LASTEXITCODE -ne 0){throw 'MouseLockTest compilation failed'}
& $mouseTest
if($LASTEXITCODE -ne 0){throw 'The mouse lock does not work'}
$googleTest=Join-Path $work 'GoogleSignInTest.exe'
& $csc /nologo /target:exe /platform:x64 "/out:$googleTest" /reference:System.dll /reference:System.Core.dll (Join-Path $cs 'GoogleSignIn.cs') (Join-Path $source 'tests/GoogleSignInTest.cs')
if($LASTEXITCODE -ne 0){throw 'GoogleSignInTest compilation failed'}
& $googleTest
if($LASTEXITCODE -ne 0){throw 'The return from the browser does not work'}
foreach($file in @($launcher,$updater)){
 $actual=[Reflection.AssemblyName]::GetAssemblyName($file).Version.ToString()
 if($actual -ne '4.51.0.0'){throw "Wrong compiled native executable version: $file => $actual"}
}
Compress-Archive -Path (Join-Path $stage '*') -DestinationPath $outZip -Force
$setupSource=Join-Path $cs 'KeyboardHeroesSetup.cs'
$payloadArg="/resource:$outZip,payload"
& $csc /nologo /target:winexe /platform:x64 "/out:$outSetup" "/win32icon:$iconFile" $payloadArg /reference:System.dll /reference:System.Core.dll /reference:System.Windows.Forms.dll /reference:Microsoft.CSharp.dll /reference:System.IO.Compression.dll /reference:System.IO.Compression.FileSystem.dll $setupSource
if($LASTEXITCODE -ne 0){throw 'KeyboardHeroesSetup v4.51.0 compilation failed'}
if([Reflection.AssemblyName]::GetAssemblyName($outSetup).Version.ToString() -ne '4.51.0.0'){
 throw 'Wrong final Setup.exe AssemblyVersion'
}
foreach($file in @($outZip,$outSetup)){
 $size=(Get-Item $file).Length
 if($size -lt 2000000){throw "Suspicious release artifact size: $file"}
 Write-Host "PASS release artifact: $file bytes=$size SHA256=$((Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash)"
}
# The already installed v4.35.0 updater must accept this package, and the new app must start.
$install=Join-Path $work 'installed-4.35.0'
Expand-Archive -LiteralPath $baseZip -DestinationPath $install -Force
$installedExe=Join-Path $install 'KeyboardHeroes.exe'
if([Reflection.AssemblyName]::GetAssemblyName($installedExe).Version.ToString() -ne '4.35.0.0'){throw 'Update test must start from v4.35.0'}
$updates=Join-Path $work 'updates'
New-Item -ItemType Directory -Force -Path $updates | Out-Null
$updateZip=Join-Path $updates (Split-Path -Leaf $outZip)
Copy-Item -LiteralPath $outZip -Destination $updateZip
$oldUpdater=Join-Path $updates 'KeyboardHeroesUpdater-old.exe'
Copy-Item -LiteralPath (Join-Path $install 'KeyboardHeroesUpdater.exe') -Destination $oldUpdater
$sha=(Get-FileHash -LiteralPath $updateZip -Algorithm SHA256).Hash.ToLowerInvariant()
$old=Start-Process -FilePath $oldUpdater -ArgumentList @('--apply',$install,$updateZip,$sha,'999999') -WorkingDirectory $updates -PassThru
if(!$old.WaitForExit(180000)){
 Stop-Process -Id $old.Id -Force
 throw "The v4.35.0 updater did not finish: $(Get-Content (Join-Path $env:LOCALAPPDATA 'KeyboardHeroes/Updates/updater-history.log') -Raw -ErrorAction SilentlyContinue)"
}
if([Reflection.AssemblyName]::GetAssemblyName($installedExe).Version.ToString() -ne '4.51.0.0'){throw 'The v4.35.0 updater did not install v4.51.0'}
Start-Sleep -Seconds 12
$app=@(Get-Process | Where-Object { $_.Path -eq $installedExe })
if($app.Count -ne 1){throw 'The updated app did not start'}
if($app[0].MainWindowTitle -ne 'Keyboard Heroes'){throw "Unexpected window: $($app[0].MainWindowTitle)"}
Stop-Process -Id $app[0].Id -Force
Start-Sleep -Seconds 3
# Full screen, signing out and closing, in the app players get.
$env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS='--remote-debugging-port=9333'
$run=Start-Process -FilePath $installedExe -WorkingDirectory $install -PassThru
& (Join-Path $install 'runtime/node.exe') (Join-Path $source 'tests/app-exit.cjs') 9333 $run.Id
$exitTest=$LASTEXITCODE
$ended=$run.WaitForExit(15000)
if(!$ended){Stop-Process -Id $run.Id -Force}
if($exitTest -ne 0 -or !$ended){throw 'Google sign-in, signing out or closing the app failed'}
Write-Host 'PASS: v4.35.0 updates itself to v4.51.0 and the new app opens'
Write-Host 'Keyboard Heroes Windows v4.51.0 release candidate ready. No Windows signing certificate required.'
