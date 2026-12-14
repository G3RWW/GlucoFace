<#
  Creates the GlucoFace release keystore (run once, then keep the file and password safe).

    .\tools\new-release-key.ps1

  - Makes %USERPROFILE%\.android\glucoface-release.jks with two keys:
      glucoface  signs the phone app and the watch app
      watchface  signs the watch face (Watch Face Push needs a different key)
  - Writes keystore.properties in the project root (git-ignored), so Android Studio and
    gradlew sign with it.
  - Copies the keystore as base64 to the clipboard for the GitHub secret.

  Lose the keystore or its password and installed apps can no longer be updated: back both up
  (password manager + a copy of the .jks somewhere other than this PC).
#>
param(
    [string]$Keystore = (Join-Path $env:USERPROFILE ".android\glucoface-release.jks")
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot

# keytool: JAVA_HOME, Android Studio's bundled JDK, or PATH.
$candidates = @()
if ($env:JAVA_HOME) { $candidates += Join-Path $env:JAVA_HOME "bin\keytool.exe" }
$candidates += Join-Path $env:ProgramFiles "Android\Android Studio\jbr\bin\keytool.exe"
$candidates += Join-Path $env:LOCALAPPDATA "Programs\Android Studio\jbr\bin\keytool.exe"
$keytool = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $keytool) {
    $cmd = Get-Command keytool -ErrorAction SilentlyContinue
    if ($cmd) { $keytool = $cmd.Source } else { throw "keytool not found. Set JAVA_HOME or install Android Studio." }
}

if (Test-Path $Keystore) {
    throw "$Keystore already exists. Not overwriting it: apps signed with it could no longer be updated."
}

$secure = Read-Host "Choose a keystore password (at least 6 characters)" -AsSecureString
$password = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
if ($password.Length -lt 6) { throw "Password too short." }

New-Item -ItemType Directory -Force -Path (Split-Path $Keystore) | Out-Null
foreach ($key in @(@("glucoface", "CN=GlucoFace"), @("watchface", "CN=GlucoFace Watch Face"))) {
    & $keytool -genkeypair -noprompt -keystore $Keystore -storetype PKCS12 `
        -storepass $password -keypass $password -alias $key[0] `
        -keyalg RSA -keysize 4096 -validity 10000 -dname $key[1]
    if ($LASTEXITCODE -ne 0) { throw "keytool failed for $($key[0])" }
}

$props = @(
    "# GlucoFace release signing (git-ignored). See buildSrc/src/main/kotlin/ReleaseSigning.kt",
    "storeFile=$($Keystore -replace '\\', '/')",
    "storePassword=$password"
)
Set-Content -Path (Join-Path $root "keystore.properties") -Value $props -Encoding ASCII

[Convert]::ToBase64String([IO.File]::ReadAllBytes($Keystore)) | Set-Clipboard

Write-Host ""
Write-Host "Created $Keystore and keystore.properties." -ForegroundColor Green
Write-Host "The keystore is on the clipboard as base64. On GitHub open the repository:"
Write-Host "  Settings > Secrets and variables > Actions > New repository secret"
Write-Host "    GLUCOFACE_KEYSTORE_BASE64   = paste (Ctrl+V)"
Write-Host "    GLUCOFACE_KEYSTORE_PASSWORD = the password you just chose"
Write-Host ""
Write-Host "Back up the .jks file and the password now." -ForegroundColor Yellow
