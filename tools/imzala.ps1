# GeoNote yayın paketi: ilk çalıştırmada yükleme anahtarını oluşturur, sonra imzalı AAB üretir.
# Şifreyi yalnız sen bilirsin; keystore.properties ve release-key.jks git'e girmez.
$ErrorActionPreference = 'Stop'
$kok = Split-Path $PSScriptRoot -Parent
Set-Location $kok
if (-not (Test-Path "$env:JAVA_HOME\bin\keytool.exe")) {
    $jdk = @("$HOME\.jdks\jbr-21.0.11", "$env:ProgramFiles\Android\Android Studio\jbr") |
        Where-Object { Test-Path "$_\bin\keytool.exe" } | Select-Object -First 1
    if (-not $jdk) { throw 'JDK bulunamadı. JAVA_HOME ayarla.' }
    $env:JAVA_HOME = $jdk
}
$jks = Join-Path $kok 'release-key.jks'
$ayar = Join-Path $kok 'keystore.properties'

function Read-Password([string]$soru) {
    $gizli = Read-Host $soru -AsSecureString
    (New-Object System.Net.NetworkCredential('', $gizli)).Password
}

if ((Test-Path $jks) -and -not (Test-Path $ayar)) { throw 'release-key.jks var ama keystore.properties yok. Eski ayar dosyanı geri koy.' }
if (-not (Test-Path $jks)) {
    $s1 = Read-Password 'Yeni imza şifresi (en az 8; yalnız İngilizce harf ve rakam)'
    if ($s1 -notmatch '^[A-Za-z0-9]{8,}$') { throw 'Şifre en az 8 karakter olmalı, yalnız İngilizce harf ve rakam içermeli.' }
    if ($s1 -cne (Read-Password 'Şifre (tekrar)')) { throw 'Şifreler aynı değil.' }
    $env:GEONOTE_SIFRE = $s1
    try {
        & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore $jks -storetype PKCS12 -alias geonote `
            -keyalg RSA -keysize 4096 -validity 10000 -dname 'CN=GeoNote' -storepass:env GEONOTE_SIFRE
        if ($LASTEXITCODE -ne 0) { throw 'Anahtar oluşturulamadı.' }
    } finally { Remove-Item Env:GEONOTE_SIFRE }
    $satirlar = "storeFile=release-key.jks", "storePassword=$s1", "keyAlias=geonote", "keyPassword=$s1"
    [IO.File]::WriteAllLines($ayar, $satirlar)
    Write-Host 'Anahtar hazır. release-key.jks dosyasını ve şifreyi güvenli bir yere YEDEKLE.' -ForegroundColor Yellow
}
& "$kok\gradlew.bat" ':app:bundleRelease' '--console=plain'
if ($LASTEXITCODE -ne 0) { throw 'Derleme başarısız.' }
Write-Host "Hazır: $kok\app\build\outputs\bundle\release\app-release.aab" -ForegroundColor Green
