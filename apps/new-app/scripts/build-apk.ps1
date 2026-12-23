<#
  Builds a signed APK on this PC, with no Expo account.
    powershell -NoProfile -ExecutionPolicy Bypass -File scripts/build-apk.ps1
  Result: dist\kol-mefutach-<version>.apk
  The signing key is not in this repository (see below). Without it a new version cannot be installed over the old one.
#>
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$env:ANDROID_HOME = 'C:\Android\Sdk'
$env:JAVA_HOME = (Get-ChildItem 'C:\Android\jdk' -Directory | Select-Object -First 1).FullName
$env:GRADLE_USER_HOME = 'C:\Android\gradle-home'
$env:NODE_ENV = 'production'
$env:CI = '1'
function Invoke-Step([string]$What, [scriptblock]$Run) {
  Write-Host "== $What"
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  & $Run
  $code = $LASTEXITCODE; $ErrorActionPreference = $old
  if ($code -ne 0) { throw "$What failed ($code)" }
}

# The key stays outside this public repository. A missing key stops the build: a new key cannot update the app on the phone.
$keys = 'C:\Projects\HQ\projects\apps\new-app\.keys'; $store = Join-Path $keys 'release.jks'; $passFile = Join-Path $keys 'password.txt'
if (-not (Test-Path $store)) { throw "No signing key in $keys" }

# Windows refuses very long paths, and some of the C++ files here have very long names. So the build runs in a copy with the shortest name there is (C:\Android\k was one letter too long).
$short = 'C:\k'
Write-Host '== copy'
robocopy $root $short /MIR /MT:16 /XD "$root\.git" "$root\.expo" "$root\.keys" "$root\dist" "$root\dist-web" "$root\android" "$short\android" "$short\.expo" /XF .env* /NFL /NDL /NJH /NJS /NP | Out-Null
if ($LASTEXITCODE -ge 8) { throw "copy failed ($LASTEXITCODE)" }
if (Test-Path "$root\.env") { Copy-Item "$root\.env" "$short\.env" }
Set-Location $short
Invoke-Step 'android project' { npx expo prebuild --platform android --no-install }
# cmakeObjectPathMax=0: CMake goes back to shortening names that are too long for Windows. Expo turns that off.
# verifyReleaseResources only checks the libraries one by one. On a busy PC its tool ran out of time and failed the whole build (2026-12-23). The app's own resources are still linked and checked.
Push-Location android
try { Invoke-Step 'gradle' { .\gradlew.bat assembleRelease '-PreactNativeArchitectures=arm64-v8a' '-Pexpo.android.cmakeObjectPathMax=0' '-Dorg.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1024m' --max-workers=3 -x verifyReleaseResources --no-daemon --console=plain } } finally { Pop-Location }

Set-Location $root
$tools = (Get-ChildItem "$env:ANDROID_HOME\build-tools" -Directory | Sort-Object { [version]$_.Name } | Select-Object -Last 1).FullName
$version = (Get-Content app.json -Raw -Encoding utf8 | ConvertFrom-Json).expo.version
$dist = Join-Path $root 'dist'; New-Item -ItemType Directory -Force $dist | Out-Null
$aligned = Join-Path $dist 'aligned.apk'; $apk = Join-Path $dist "kol-mefutach-$version.apk"
Invoke-Step 'align' { & "$tools\zipalign.exe" -f -P 16 4 $short\android\app\build\outputs\apk\release\app-release.apk $aligned }
Invoke-Step 'sign' { & "$tools\apksigner.bat" sign --ks $store --ks-key-alias kol --ks-pass "file:$passFile" --out $apk $aligned }
Remove-Item $aligned -Confirm:$false
Invoke-Step 'check the signature' { & "$tools\apksigner.bat" verify --print-certs $apk }
Write-Host "APK: $apk"
