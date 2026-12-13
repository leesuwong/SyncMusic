param([string[]]$DnsNames=@('localhost'),[string[]]$IpAddresses=@('127.0.0.1'),[int]$ValidityDays=365,[string]$OutputDirectory=(Join-Path $PSScriptRoot 'certificates'))
& (Join-Path $PSScriptRoot 'scripts/New-TlsCertificate.ps1') -DnsNames $DnsNames -IpAddresses $IpAddresses -ValidityDays $ValidityDays -OutputDirectory $OutputDirectory
