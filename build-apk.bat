@echo off
REM Builds the signed Tempo release APK.
REM Kept as a .bat so it works regardless of the PowerShell execution policy.
setlocal

set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
set "ANDROID_SDK_ROOT=%LOCALAPPDATA%\Android\Sdk"
set "PATH=%JAVA_HOME%\bin;%PATH%"

cd /d "%~dp0"

call gradlew.bat %* --console=plain
set "RC=%ERRORLEVEL%"

echo BUILD_EXIT_CODE=%RC%
exit /b %RC%
