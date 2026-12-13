param(
 [string]$OutputDirectory=(Join-Path $PSScriptRoot '../certificates'),
 [string[]]$DnsNames=@('localhost'),
 [string[]]$IpAddresses=@('127.0.0.1'),
 [ValidateRange(1,825)][int]$ValidityDays=365
)
$ErrorActionPreference='Stop'
$keytool=if($env:JAVA_HOME){Join-Path $env:JAVA_HOME 'bin/keytool.exe'}else{(Get-Command keytool -ErrorAction Stop).Source}
$entries=@()
foreach($name in $DnsNames){if($name -notmatch '^[a-zA-Z0-9][a-zA-Z0-9.-]*$'){throw 'DNS 이름을 확인하세요.'};$entries+="dns:$name"}
foreach($address in $IpAddresses){$parsed=$null;if(-not [Net.IPAddress]::TryParse($address,[ref]$parsed)){throw 'IP 주소를 확인하세요.'};$entries+="ip:$address"}
if($entries.Count -eq 0){throw '하나 이상의 SAN 이름/IP가 필요합니다.'}
$directory=[IO.Path]::GetFullPath($OutputDirectory)
[IO.Directory]::CreateDirectory($directory)|Out-Null
$key=Join-Path $directory 'server.p12'
$certificate=Join-Path $directory 'server.cer'
$trust=Join-Path $directory 'client-trust.p12'
foreach($path in @($key,$certificate,$trust)){if(Test-Path -LiteralPath $path){throw "기존 인증서를 덮어쓰지 않습니다: $path"}}
$oldPassword=$env:SYNCMUSIC_CERT_PASSWORD
try {
 if(-not $env:SYNCMUSIC_CERT_PASSWORD){
  $secure=Read-Host '새 TLS 저장소 비밀번호 (12자 이상)' -AsSecureString
  $pointer=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
  try{$env:SYNCMUSIC_CERT_PASSWORD=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)}
 }
 if($env:SYNCMUSIC_CERT_PASSWORD.Length -lt 12){throw 'TLS 저장소 비밀번호는 12자 이상으로 설정하세요.'}
 & $keytool -genkeypair -alias syncmusic -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -dname 'CN=SyncMusic Server' -ext ('SAN='+($entries -join ',')) -validity $ValidityDays -storetype PKCS12 -keystore $key '-storepass:env' SYNCMUSIC_CERT_PASSWORD -noprompt
 if($LASTEXITCODE -ne 0){throw '서버 인증서 생성 실패'}
 & $keytool -exportcert -alias syncmusic -keystore $key '-storepass:env' SYNCMUSIC_CERT_PASSWORD -file $certificate
 if($LASTEXITCODE -ne 0){throw '공개 인증서 내보내기 실패'}
 & $keytool -importcert -alias syncmusic -file $certificate -keystore $trust -storetype PKCS12 '-storepass:env' SYNCMUSIC_CERT_PASSWORD -noprompt
 if($LASTEXITCODE -ne 0){throw '클라이언트 신뢰 저장소 생성 실패'}
 Write-Host '생성 완료. server.p12는 서버 PC에만 보관하세요. 친구에게는 공개 인증서 server.cer만 전달합니다. PKCS12 방식을 선택한 경우 client-trust.p12도 사용할 수 있습니다.'
 Write-Host '실제 접속 주소가 SAN에 포함되어야 합니다. 인증서 갱신 시 새 공개 인증서를 다시 전달하세요.'
}finally{$env:SYNCMUSIC_CERT_PASSWORD=$oldPassword}
