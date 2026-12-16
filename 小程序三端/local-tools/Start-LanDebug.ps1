param([string]$LanAddress)
$ErrorActionPreference='Stop'
$projectRoot=Split-Path -Parent $PSScriptRoot
if(!$LanAddress){
 $LanAddress=Get-NetIPAddress -AddressFamily IPv4 | Where-Object {$_.InterfaceAlias -eq 'WLAN' -and $_.IPAddress -notlike '169.254.*'} | Select-Object -First 1 -ExpandProperty IPAddress
}
if(!$LanAddress -or $LanAddress -notmatch '^\d{1,3}(\.\d{1,3}){3}$'){throw '请使用 -LanAddress 指定当前电脑的局域网 IPv4 地址'}
if(!(Test-NetConnection 127.0.0.1 -Port 18081 -InformationLevel Quiet)){throw '请先启动现有的本地后端18081'}
$config=(Get-Content -LiteralPath (Join-Path $projectRoot 'config.js') -Raw) -replace 'http://(?:YOUR_LAN_IP|\d{1,3}(\.\d{1,3}){3}):18082',('http://'+$LanAddress+':18082')
Set-Content -LiteralPath (Join-Path $projectRoot 'config.js') -Value $config -Encoding utf8
$listener=Get-NetTCPConnection -State Listen -LocalPort 18082 -ErrorAction SilentlyContinue
if($listener){
 if(!($listener.LocalAddress -contains $LanAddress)){throw '18082已被其他地址占用，请关闭旧调试转发进程后重试'}
}else{
 $nodeExecutable=(Get-Command node -ErrorAction Stop).Source
 $proxy=Join-Path $PSScriptRoot 'lan-proxy.cjs'
 $script=(Get-Content -LiteralPath $proxy -Raw) -replace "'YOUR_LAN_IP'",("'"+$LanAddress+"'")
 Set-Content -LiteralPath $proxy -Value $script -Encoding utf8
 Start-Process -FilePath $nodeExecutable -ArgumentList 'local-tools/lan-proxy.cjs' -WorkingDirectory $projectRoot -WindowStyle Hidden -RedirectStandardOutput (Join-Path $PSScriptRoot 'lan.log') -RedirectStandardError (Join-Path $PSScriptRoot 'lan-error.log')
}
Write-Output ('手机联网验证入口 http://'+$LanAddress+':18082/api/v2/auth/me')
Write-Output '开发者工具重新编译后再点真机调试。'
