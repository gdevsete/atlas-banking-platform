$ErrorActionPreference = 'Stop'
$frontendRoot = Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) 'frontend'
Set-Location $frontendRoot
if (-not (Test-Path 'node_modules')) { npm install }
npm run dev
