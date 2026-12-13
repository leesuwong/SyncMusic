# Run explicitly from an elevated PowerShell on the SERVER PC.
# Example: .\allow-server-firewall.ps1 -Port 5555
[CmdletBinding()]
param(
    [ValidateRange(1, 65535)][int]$Port = 5555,
    [ValidateRange(1, 65535)][int]$FilePort = 5556,
    [ValidateSet('Private', 'Public', 'Domain')][string]$Profile = 'Private',
    [string[]]$RemoteAddress = @('LocalSubnet'),
    [switch]$Remove
)
$ErrorActionPreference = 'Stop'
$identity = [Security.Principal.WindowsIdentity]::GetCurrent()
$principal = New-Object Security.Principal.WindowsPrincipal($identity)
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw 'Open PowerShell as Administrator on the SERVER PC, cd to this project, then run this script again.'
}
$ruleName = "SyncMusic-DB-TCP-$Port-$FilePort-$Profile"
if ($Remove) {
    Get-NetFirewallRule -Name $ruleName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
    Write-Host "Removed: $ruleName"
    exit 0
}
if (Get-NetFirewallRule -Name $ruleName -ErrorAction SilentlyContinue) {
    throw "Rule exists: $ruleName. Use -Remove first if you want to change its scope."
}
New-NetFirewallRule -Name $ruleName -DisplayName "SyncMusic DB music TCP $Port / $FilePort ($Profile)" `
    -Direction Inbound -Action Allow -Protocol TCP -LocalPort @($Port,$FilePort) `
    -Profile $Profile -RemoteAddress $RemoteAddress | Out-Null
Write-Host "Allowed control TCP $Port and file TCP $FilePort on $Profile for $RemoteAddress. MySQL remains server-only."
