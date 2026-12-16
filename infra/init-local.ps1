$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$secretDirectory = Join-Path $projectRoot '.local/secrets'
New-Item -ItemType Directory -Path $secretDirectory -Force | Out-Null
function New-LocalKey {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return [Convert]::ToBase64String($bytes)
}
function Write-NewSecret([string]$Name, [string]$Value) {
    $target = Join-Path $secretDirectory $Name
    if (-not (Test-Path -LiteralPath $target)) {
        [System.IO.File]::WriteAllText($target, $Value, [System.Text.UTF8Encoding]::new($false))
    }
}
Write-NewSecret 'hmac.key' (New-LocalKey)
Write-NewSecret 'object-keys.properties' ("active=v1`nv1=" + (New-LocalKey) + "`n")
Write-NewSecret 'deletion-keys.properties' ("active=v1`nv1=" + (New-LocalKey) + "`n")
Write-NewSecret 'support-keys.properties' ("active=v1`nv1=" + (New-LocalKey) + "`n")
Write-NewSecret 'storage.properties' "accessKey=local-synthetic`nsecretKey=local-synthetic`n"
$env:APP_LOCAL_SECRETS_DIR = (Resolve-Path -LiteralPath $secretDirectory).Path.Replace('\', '/')
Write-Output 'Local-only secret files are ready in .local/secrets. Existing keys were preserved.'

$manifestDirectory = Join-Path $projectRoot '.local/deletion-manifest'
if (-not (Test-Path -LiteralPath $manifestDirectory)) {
    New-Item -ItemType Directory -Path $manifestDirectory | Out-Null
    [System.IO.File]::WriteAllText((Join-Path $manifestDirectory 'manifest-v1'), 'finance-deletion-manifest-v1:NEW')
}
$env:APP_LOCAL_MANIFEST_DIR = (Resolve-Path -LiteralPath $manifestDirectory).Path.Replace('\', '/')
Write-Output 'Existing deletion manifest preserved. Never recreate a missing marker/catalog during recovery.'
