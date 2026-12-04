@echo off
setlocal
cd /d "%~dp0"

set "APK_UNSIGNED=%~dp0app\build\outputs\apk\release\app-release-unsigned.apk"
set "APK_SIGNED=%~dp0app\build\outputs\apk\release\app-release-unsigned-signed.apk"

echo ============================================
echo  ChesStars release build
echo ============================================
echo.

echo [1/2] gradlew assembleRelease
call "%~dp0gradlew.bat" assembleRelease --console=plain
if errorlevel 1 (
    echo.
    echo [FAILED] Gradle build failed.
    pause
    exit /b 1
)

if not exist "%APK_UNSIGNED%" (
    echo.
    echo [FAILED] Unsigned APK not found:
    echo          %APK_UNSIGNED%
    pause
    exit /b 1
)

echo.
echo [2/2] sign with lineage - enter the new keystore password when prompted
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\sign-release.ps1" -ApkPath "%APK_UNSIGNED%"
if errorlevel 1 (
    echo.
    echo [FAILED] Signing failed.
    pause
    exit /b 1
)

echo.
echo ============================================
echo  Done
echo ============================================
echo  APK    : %APK_SIGNED%
echo  Report : %~dp0build\signing-report.txt
echo.
powershell -NoProfile -Command "(Get-FileHash -Algorithm SHA256 -LiteralPath '%APK_SIGNED%').Hash"
echo.
pause
exit /b 0
