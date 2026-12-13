param(
 [Parameter(Mandatory=$true)][string]$Server,
 [ValidateRange(1,65535)][int]$Port=5555,
 [ValidateRange(1,65535)][int]$FilePort=5556,
 [string]$CertificateFile,
 [switch]$Local
)
$ErrorActionPreference='Stop'
foreach($number in @($Port,$FilePort)|Select-Object -Unique) {
 $client=New-Object Net.Sockets.TcpClient
 try {
  $pending=$client.BeginConnect($Server,$number,$null,$null)
  try {
   if(-not $pending.AsyncWaitHandle.WaitOne(5000)){throw 'TCP timeout (5s)'}
   $client.EndConnect($pending)
   Write-Host "TCP reachable: ${Server}:$number (TLS/login not checked)"
  } finally {$pending.AsyncWaitHandle.Close()}
 } catch { Write-Warning "TCP failed: ${Server}:$number. Check server, firewall and router." }
 finally {$client.Close()}
}
if($CertificateFile) {
 $certificate=New-Object Security.Cryptography.X509Certificates.X509Certificate2((Resolve-Path -LiteralPath $CertificateFile).Path)
 try {
  Write-Host "Certificate subject: $($certificate.Subject)"
  Write-Host "Valid until: $($certificate.NotAfter.ToString('yyyy-MM-dd HH:mm:ss'))"
  if([DateTime]::Now -lt $certificate.NotBefore -or [DateTime]::Now -gt $certificate.NotAfter){Write-Warning 'Certificate expired or not yet valid'}
  $hash=[Security.Cryptography.SHA256]::Create()
  try {Write-Host ('SHA-256: '+([BitConverter]::ToString($hash.ComputeHash($certificate.RawData))).Replace('-',''))}finally{$hash.Dispose()}
  $certificate.Extensions | Where-Object {$_.Oid.Value -eq '2.5.29.17'} | ForEach-Object {Write-Host $_.Format($true)}
 } finally {$certificate.Dispose()}
}
if($Local) {
 try {Get-NetTCPConnection -State Listen | Where-Object {$_.LocalPort -in @($Port,$FilePort)} | Select-Object LocalAddress,LocalPort,OwningProcess | Format-Table} catch {Write-Warning 'Cannot enumerate listening ports in this environment'}
 try {Get-NetIPConfiguration | Select-Object InterfaceAlias,IPv4Address,IPv4DefaultGateway | Format-List} catch {Write-Warning 'Cannot enumerate network adapters'}
 try {Get-NetFirewallRule -Name 'SyncMusic-*' | Select-Object DisplayName,Enabled,Profile | Format-Table} catch {Write-Warning 'Firewall rule inspection needs additional Windows permissions'}
 $diagnostics=if($env:SYNCMUSIC_DIAGNOSTICS_PORT){$env:SYNCMUSIC_DIAGNOSTICS_PORT}else{'9090'}
 try {Invoke-RestMethod "http://127.0.0.1:$diagnostics/health" -TimeoutSec 3 | ConvertTo-Json -Compress} catch {Write-Warning 'Local server diagnostics are unavailable'}
 Write-Host 'Health is process liveness. Check server startup/Flyway/Hikari logs for DB readiness; this script does not expose DB credentials.'
}
