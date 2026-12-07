$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

if (-not $env:ANDROID_HOME) {
  if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT }
  else { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
}
if (-not (Test-Path (Join-Path $env:ANDROID_HOME 'platforms\android-35\android.jar'))) {
  throw "Falta Android SDK Platform 35 en $env:ANDROID_HOME."
}

$portable = Get-ChildItem (Join-Path $env:LOCALAPPDATA 'MultiAPK\Java17') -Directory -ErrorAction SilentlyContinue | Where-Object { Test-Path (Join-Path $_.FullName 'bin\javac.exe') } | Select-Object -First 1
if ($portable) { $env:JAVA_HOME = $portable.FullName }
if (-not $env:JAVA_HOME) { throw 'Configura JAVA_HOME con un JDK 17 o 21.' }
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
if (-not (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) { throw 'JAVA_HOME no contiene un JDK.' }
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
& $java -version
if ($LASTEXITCODE -ne 0) { throw 'Java no disponible.' }

$version = '8.9'
$boot = Join-Path $PSScriptRoot '.gradle-bootstrap'
$gradle = Join-Path $boot "gradle-$version\bin\gradle.bat"
if (-not (Test-Path $gradle)) {
  $cached = Get-ChildItem (Join-Path $HOME ".gradle\wrapper\dists\gradle-$version-bin") -Filter gradle.bat -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($cached) { $gradle = $cached.FullName }
}
if (-not (Test-Path $gradle)) {
  New-Item -ItemType Directory -Force $boot | Out-Null
  $url = "https://services.gradle.org/distributions/gradle-$version-bin.zip"
  $zip = Join-Path $boot "gradle-$version-bin.zip"
  $response = (Invoke-WebRequest -UseBasicParsing "$url.sha256").Content
  if ($response -is [byte[]]) { $response = [System.Text.Encoding]::UTF8.GetString($response) }
  $expected = ([string]$response).Trim()
  if ($expected.Length -ne 64 -or $expected -match '[^0-9a-fA-F]') { throw 'Checksum de Gradle invalido.' }
  if (-not (Test-Path $zip)) { Invoke-WebRequest -UseBasicParsing $url -OutFile $zip }
  if ((Get-FileHash $zip -Algorithm SHA256).Hash -ne $expected) { throw 'SHA256 de Gradle no coincide. Elimina el ZIP y vuelve a ejecutar.' }
  Expand-Archive $zip -DestinationPath $boot -Force
  Remove-Item $zip
}

& $gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
if ($LASTEXITCODE -ne 0) { throw 'Compilacion o pruebas fallidas. Comparte el error completo.' }
$apk = Join-Path $PSScriptRoot 'app\build\outputs\apk\debug\app-debug.apk'
if (-not (Test-Path $apk)) { throw 'APK no encontrada.' }
Write-Host "APK: $apk"
