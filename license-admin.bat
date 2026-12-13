@echo off
rem Generateur de codes d'activation Papaver-Pharma (reserve a l'editeur).
rem Necessite la cle privee %USERPROFILE%\.papaver-admin\licence-privee.key
setlocal
cd /d "%~dp0"

set "M2=%USERPROFILE%\.m2\repository"
set "FX_PATH=%M2%\org\openjfx\javafx-base\23.0.2\javafx-base-23.0.2-win.jar;%M2%\org\openjfx\javafx-graphics\23.0.2\javafx-graphics-23.0.2-win.jar;%M2%\org\openjfx\javafx-controls\23.0.2\javafx-controls-23.0.2-win.jar"
set "OUT=%TEMP%\papaver-license-admin"

if exist "%OUT%" rmdir /s /q "%OUT%"
mkdir "%OUT%"
javac -encoding UTF-8 --release 21 -d "%OUT%" --module-path "%FX_PATH%" --add-modules javafx.controls ^
  src\main\java\com\papaver\pharma\license\LicenseCodec.java ^
  src\main\java\com\papaver\pharma\admin\LicenseAdminApp.java || (pause & exit /b 1)

java --module-path "%FX_PATH%" --add-modules javafx.controls,javafx.graphics --enable-native-access=javafx.graphics ^
  -cp "%OUT%" com.papaver.pharma.admin.LicenseAdminApp
if %errorlevel% neq 0 pause
endlocal
