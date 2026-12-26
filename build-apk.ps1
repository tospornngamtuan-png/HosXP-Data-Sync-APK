$ErrorActionPreference = 'Stop'

$sdkRoot = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$gradleRoot = Join-Path $env:LOCALAPPDATA 'Android\Gradle'
$downloadRoot = Join-Path $env:TEMP 'pathiu-hosxp-build'
New-Item -ItemType Directory -Force -Path $sdkRoot, $gradleRoot, $downloadRoot | Out-Null

$jdkRoots = @(
    (Join-Path $env:ProgramFiles 'Microsoft'),
    (Join-Path $env:LOCALAPPDATA 'Programs\Microsoft')
)
$jdk = $null
foreach ($root in $jdkRoots) {
    if (Test-Path $root) {
        $jdk = Get-ChildItem -Path $root -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue |
            Select-Object -First 1
        if ($jdk) { break }
    }
}
if (-not $jdk) { throw 'JDK 17 was not found. Install Microsoft OpenJDK 17 first.' }
$env:JAVA_HOME = $jdk.FullName
$env:PATH = (Join-Path $jdk.FullName 'bin') + ';' + $env:PATH

$sdkManager = Join-Path $sdkRoot 'cmdline-tools\latest\bin\sdkmanager.bat'
if (-not (Test-Path $sdkManager)) {
    $cliArchive = Join-Path $downloadRoot 'android-command-line-tools.zip'
    $cliUrl = 'https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip'
    Invoke-WebRequest -Uri $cliUrl -OutFile $cliArchive -UseBasicParsing
    $extractRoot = Join-Path $downloadRoot 'android-cli'
    Remove-Item -Path $extractRoot -Recurse -Force -ErrorAction SilentlyContinue
    Expand-Archive -Path $cliArchive -DestinationPath $extractRoot -Force
    $latestRoot = Join-Path $sdkRoot 'cmdline-tools\latest'
    New-Item -ItemType Directory -Force -Path $latestRoot | Out-Null
    Copy-Item -Path (Join-Path $extractRoot 'cmdline-tools\*') -Destination $latestRoot -Recurse -Force
}

$gradleHome = Join-Path $gradleRoot 'gradle-8.9'
$gradle = Join-Path $gradleHome 'bin\gradle.bat'
if (-not (Test-Path $gradle)) {
    $gradleArchive = Join-Path $downloadRoot 'gradle-8.9-bin.zip'
    Invoke-WebRequest -Uri 'https://services.gradle.org/distributions/gradle-8.9-bin.zip' `
        -OutFile $gradleArchive -UseBasicParsing
    Expand-Archive -Path $gradleArchive -DestinationPath $gradleRoot -Force
}

$env:ANDROID_HOME = $sdkRoot
$env:ANDROID_SDK_ROOT = $sdkRoot
1..20 | ForEach-Object { 'y' } | & $sdkManager --sdk_root=$sdkRoot --licenses | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not accept Android SDK licenses.' }
& $sdkManager --sdk_root=$sdkRoot 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0'
if ($LASTEXITCODE -ne 0) { throw 'Android SDK components could not be installed.' }

& $gradle --no-daemon assembleDebug
if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed.' }

$apk = Join-Path $PSScriptRoot 'build-output\app\outputs\apk\debug\app-debug.apk'
Write-Output "APK: $apk"