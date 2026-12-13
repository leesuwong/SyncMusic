param([int]$Port=5555,[int]$FilePort=5556,[ValidateSet('Private','Public','Domain')][string]$Profile='Private')
& (Join-Path $PSScriptRoot 'allow-server-firewall.ps1') -Port $Port -FilePort $FilePort -Profile $Profile -Remove
