<#
  Signs an APK that was built on GitHub (.github/workflows/new-app-apk.yml) with the key of this PC.
    powershell -NoProfile -ExecutionPolicy Bypass -File scripts/sign-apk.ps1 -Apk <path to app-release.apk>
#>
# The key stays outside this public repository.
param([Parameter(Mandatory)][string]$Apk, [string]$Keys = 'C:\Projects\HQ\projects\apps\new-app\.keys')
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$env:JAVA_HOME = (Get-ChildItem 'C:\Android\jdk' -Directory | Select-Object -First 1).FullName
$tools = (Get-ChildItem 'C:\Android\Sdk\build-tools' -Directory | Sort-Object { [version]$_.Name } | Select-Object -Last 1).FullName
$version = (Get-Content (Join-Path $root 'app.json') -Raw -Encoding utf8 | ConvertFrom-Json).expo.version
$dist = Join-Path $root 'dist'; New-Item -ItemType Directory -Force $dist | Out-Null
$aligned = Join-Path $dist 'aligned.apk'; $out = Join-Path $dist "kol-mefutach-$version.apk"
& "$tools\zipalign.exe" -f -P 16 4 $Apk $aligned; if ($LASTEXITCODE) { throw 'align failed' }
& "$tools\apksigner.bat" sign --ks (Join-Path $Keys 'release.jks') --ks-key-alias kol --ks-pass "file:$(Join-Path $Keys 'password.txt')" --out $out $aligned; if ($LASTEXITCODE) { throw 'sign failed' }
Remove-Item $aligned -Confirm:$false
& "$tools\apksigner.bat" verify --print-certs $out; if ($LASTEXITCODE) { throw 'verify failed' }
Write-Host "APK: $out"
