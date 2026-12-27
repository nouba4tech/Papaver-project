@echo off
rem Genere l'installateur Windows dist-build\installer\IddoPharm-<version>.exe
rem Prerequis : JDK 21+ (jpackage) et WiX Toolset 3.14 (candle.exe / light.exe).
rem Usage : package.bat [version]     (par defaut 1.0.0)
setlocal
cd /d "%~dp0"

set "VERSION=%~1"
if "%VERSION%"=="" set "VERSION=1.0.0"
if "%WIX_HOME%"=="" set "WIX_HOME=%USERPROFILE%\tools\wix314"
set "PATH=%WIX_HOME%;%PATH%"

where candle.exe >nul 2>&1 || (echo WiX introuvable. Definissez WIX_HOME vers le dossier de candle.exe. & exit /b 1)

set "M2=%USERPROFILE%\.m2\repository"
set "B=dist-build"
set "IN=%B%\input"

set "DEPS=%M2%\org\openjfx\javafx-base\23.0.2\javafx-base-23.0.2-win.jar"
set "DEPS=%DEPS%;%M2%\org\openjfx\javafx-graphics\23.0.2\javafx-graphics-23.0.2-win.jar"
set "DEPS=%DEPS%;%M2%\org\openjfx\javafx-controls\23.0.2\javafx-controls-23.0.2-win.jar"
set "DEPS=%DEPS%;%M2%\com\mysql\mysql-connector-j\8.3.0\mysql-connector-j-8.3.0.jar"
set "DEPS=%DEPS%;%M2%\com\zaxxer\HikariCP\5.0.1\HikariCP-5.0.1.jar"
set "DEPS=%DEPS%;%M2%\com\fasterxml\jackson\core\jackson-databind\2.15.4\jackson-databind-2.15.4.jar"
set "DEPS=%DEPS%;%M2%\com\fasterxml\jackson\core\jackson-core\2.15.4\jackson-core-2.15.4.jar"
set "DEPS=%DEPS%;%M2%\com\fasterxml\jackson\core\jackson-annotations\2.15.4\jackson-annotations-2.15.4.jar"
set "DEPS=%DEPS%;%M2%\com\fasterxml\jackson\datatype\jackson-datatype-jsr310\2.15.4\jackson-datatype-jsr310-2.15.4.jar"
set "DEPS=%DEPS%;%M2%\org\slf4j\slf4j-api\2.0.13\slf4j-api-2.0.13.jar"
set "DEPS=%DEPS%;%M2%\ch\qos\logback\logback-classic\1.4.14\logback-classic-1.4.14.jar"
set "DEPS=%DEPS%;%M2%\ch\qos\logback\logback-core\1.4.14\logback-core-1.4.14.jar"
set "DEPS=%DEPS%;%M2%\com\healthmarketscience\jackcess\jackcess\4.0.8\jackcess-4.0.8.jar"
set "DEPS=%DEPS%;%M2%\org\apache\commons\commons-lang3\3.20.0\commons-lang3-3.20.0.jar"
set "DEPS=%DEPS%;%M2%\commons-logging\commons-logging\1.2\commons-logging-1.2.jar"

echo [1/3] Compilation...
if exist target\classes rmdir /s /q target\classes
mkdir target\classes
rem Liste des sources entre guillemets, en barres obliques (chemins avec espaces)
setlocal enabledelayedexpansion
(for /r src\main\java %%F in (*.java) do (
  set "P=%%F"
  echo "!P:\=/!"
)) > "%TEMP%\papaver-sources.txt"
endlocal
javac -encoding UTF-8 --release 21 -d target\classes -cp "%DEPS%" @"%TEMP%\papaver-sources.txt" || exit /b 1
xcopy /e /i /q /y src\main\resources target\classes >nul

echo [2/3] Preparation des fichiers...
if exist "%B%\input" rmdir /s /q "%B%\input"
if exist "%B%\installer" rmdir /s /q "%B%\installer"
mkdir "%IN%"
rem L'outil admin des licences n'est pas livre aux clients
if exist target\classes\com\papaver\pharma\admin rmdir /s /q target\classes\com\papaver\pharma\admin
jar --create --file "%IN%\papaver-pharma.jar" --main-class com.papaver.pharma.Launcher -C target\classes . || exit /b 1
for %%J in ("%DEPS:;=" "%") do copy /y %%J "%IN%\" >nul || exit /b 1
rem MySQL livre avec l'application : copie locale si elle existe, sinon telechargement officiel
set "MYSQL_SRC=%ProgramFiles%\MySQL\MySQL Server 8.4"
if not exist "%MYSQL_SRC%\bin\mysqld.exe" set "MYSQL_SRC="
powershell -NoProfile -ExecutionPolicy Bypass -File packaging\prepare-mysql.ps1 -Destination "%IN%\mysql" -Source "%MYSQL_SRC%" || exit /b 1

echo [3/3] Installateur (jpackage + WiX)...
jpackage --type exe --name "IddoPharm" --app-version %VERSION% --vendor "IddoPharm" ^
  --description "Gestion d'officine et point de vente" ^
  --input "%IN%" --main-jar papaver-pharma.jar --main-class com.papaver.pharma.Launcher ^
  --icon packaging\iddopharm.ico ^
  --add-launcher "Papaver-Pharma=packaging\ancien-nom.properties" ^
  --java-options "--enable-native-access=ALL-UNNAMED" --java-options "-Dfile.encoding=UTF-8" --java-options "-Dpapaver.version=%VERSION%" --java-options "-Dpapaver.mysql.home=$APPDIR/mysql" ^
  --win-dir-chooser --win-menu --win-menu-group "IddoPharm" --win-shortcut --win-shortcut-prompt ^
  --win-per-user-install --win-upgrade-uuid 6f1c2b7e-3d4a-4e8b-9c5f-1a2b3c4d5e6f ^
  --dest "%B%\installer" || exit /b 1

echo.
echo Installateur genere : %B%\installer\IddoPharm-%VERSION%.exe
endlocal
