# Installs the built package on this computer with a throw-away certificate, plays through
# it, removes it, then asks Microsoft's own certification kit. For a disposable machine.
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$here=$PSScriptRoot
$work=Join-Path (Split-Path -Parent $here) 'windows-store-build'
$package=(Get-ChildItem $work -Filter 'KeyboardHeroes-Store-v*.msix').FullName
$identity=Get-Content -LiteralPath (Join-Path $here 'identity.json') -Raw | ConvertFrom-Json
$bin=(Get-ChildItem 'C:\Program Files (x86)\Windows Kits\10\bin\10.*\x64\signtool.exe' | Sort-Object {[Version]$_.Directory.Parent.Name} | Select-Object -Last 1).DirectoryName
# Only a copy is signed; the package for Microsoft is left as it was built.
$copy=Join-Path $work 'test-only-signed.msix'
Copy-Item -LiteralPath $package -Destination $copy -Force
$certificate=New-SelfSignedCertificate -Type Custom -Subject $identity.publisher -KeyUsage DigitalSignature -FriendlyName 'Keyboard Heroes package test' -CertStoreLocation 'Cert:\CurrentUser\My' -TextExtension @('2.5.29.37={text}1.3.6.1.5.5.7.3.3','2.5.29.19={text}')
$cer=Join-Path $work 'test.cer'
Export-Certificate -Cert $certificate -FilePath $cer | Out-Null
Import-Certificate -FilePath $cer -CertStoreLocation 'Cert:\LocalMachine\TrustedPeople' | Out-Null
& "$bin\signtool.exe" sign /fd SHA256 /sha1 $certificate.Thumbprint $copy
if($LASTEXITCODE -ne 0){throw 'Test signing failed'}
Add-AppxPackage -Path $copy
$installed=Get-AppxPackage -Name $identity.name
if(!$installed -or $installed.Status -ne 'Ok'){throw 'The package is not installed'}
Write-Host "PASS installed $($installed.PackageFullName)"
# A test may only look into the app through WebView2's documented policy.
$policy='HKLM:\Software\Policies\Microsoft\Edge\WebView2\AdditionalBrowserArguments'
New-Item -Path $policy -Force | Out-Null
New-ItemProperty -Path $policy -Name 'KeyboardHeroes.exe' -Value '--remote-debugging-port=9444' -PropertyType String -Force | Out-Null
$data=Join-Path $env:LOCALAPPDATA "Packages\$($installed.PackageFamilyName)"
$app=$null
try{
 Start-Process explorer.exe "shell:AppsFolder\$($installed.PackageFamilyName)!KeyboardHeroes"
 for($i=0;$i -lt 60 -and !$app;$i++){Start-Sleep -Milliseconds 500;$app=Get-Process -Name KeyboardHeroes -ErrorAction SilentlyContinue | Where-Object {$_.Path -and $_.Path.StartsWith($installed.InstallLocation)} | Select-Object -First 1}
 if(!$app){throw 'The installed app did not start'}
 & node (Join-Path $here 'tests/store-app.cjs') 9444 $app.Id (Join-Path $work 'screen.jpg')
 if($LASTEXITCODE -ne 0){throw 'The installed app failed its test'}
 if(!$app.WaitForExit(20000)){throw 'The app did not close'}
 if(!(Test-Path (Join-Path $data 'LocalState\WebView2'))){throw 'The profile is not in the package folder'}
 foreach($other in @('KeyboardHeroes','KeyboardHeroesStore')){if(Test-Path (Join-Path $env:LOCALAPPDATA $other)){throw "The app wrote outside its package: $other"}}
}finally{
 Get-Process -Name KeyboardHeroes -ErrorAction SilentlyContinue | Where-Object {$_.Path -and $_.Path.StartsWith($installed.InstallLocation)} | Stop-Process -Force
 Remove-Item -Path $policy -Recurse -Force
}
Start-Sleep -Seconds 5
Remove-AppxPackage -Package $installed.PackageFullName
for($i=0;$i -lt 20 -and (Test-Path $data);$i++){Start-Sleep -Seconds 1}
if(Test-Path $data){throw 'Removing the app left its data behind'}
Write-Host 'PASS removed without leftovers'
$kit='C:\Program Files (x86)\Windows Kits\10\App Certification Kit\appcert.exe'
if(!(Test-Path $kit)){throw 'Windows App Certification Kit missing'}
$report=Join-Path $work 'certification.xml'
& $kit reset | Out-Null
& $kit test -appxpackagepath $copy -reportoutputpath $report
if(!(Test-Path $report)){throw 'The certification kit wrote no report'}
[xml]$xml=Get-Content -LiteralPath $report -Raw
foreach($test in $xml.SelectNodes('//TEST')){
 $result=$test.SelectSingleNode('RESULT').InnerText.Trim()
 Write-Host ("{0,-8} {1}{2}" -f $result,$test.NAME,$(if($test.GetAttribute('OPTIONAL') -eq 'TRUE'){' (optional)'}else{''}))
 if($result -ne 'PASS'){foreach($message in $test.SelectNodes('.//MESSAGE')){Write-Host "         $($message.GetAttribute('TEXT'))"}}
}
$overall=$xml.REPORT.GetAttribute('OVERALL_RESULT')
Write-Host "Windows App Certification Kit: $overall"
if($overall -notin @('PASS','WARNING')){throw 'The certification kit rejects the package'}
