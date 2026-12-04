$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $MyInvocation.MyCommand.Path

$securePassword = Read-Host 'Local PostgreSQL password' -AsSecureString
$passwordPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
try {
    $env:DB_URL = if ($env:DB_URL) { $env:DB_URL } else { 'jdbc:postgresql://localhost:5432/atlas_banking' }
    $env:DB_USERNAME = if ($env:DB_USERNAME) { $env:DB_USERNAME } else { 'postgres' }
    $env:DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordPointer)
    if (-not $env:JWT_SECRET) {
        $jwtBytes = [byte[]]::new(48)
        $random = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $random.GetBytes($jwtBytes) } finally { $random.Dispose() }
        $env:JWT_SECRET = [Convert]::ToBase64String($jwtBytes)
        [Array]::Clear($jwtBytes, 0, $jwtBytes.Length)
    }
    if (-not $env:CORS_ALLOWED_ORIGINS) { $env:CORS_ALLOWED_ORIGINS = 'http://localhost:5173' }
    Set-Location $repoRoot
    .\mvnw.cmd spring-boot:run
}
finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordPointer)
    Remove-Item Env:DB_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:JWT_SECRET -ErrorAction SilentlyContinue
}
