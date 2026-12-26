# Microsoft's own certification kit, on the copy that test.ps1 signed for testing.
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$work=Join-Path (Split-Path -Parent $PSScriptRoot) 'windows-store-build'
$copy=Join-Path $work 'test-only-signed.msix'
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
