@echo off
setlocal
cd /d "%~dp0"

set "M2=%USERPROFILE%\.m2\repository"
set "FX_PATH=%M2%\org\openjfx\javafx-base\23.0.2\javafx-base-23.0.2-win.jar;%M2%\org\openjfx\javafx-graphics\23.0.2\javafx-graphics-23.0.2-win.jar;%M2%\org\openjfx\javafx-controls\23.0.2\javafx-controls-23.0.2-win.jar"
set "CP=target\classes"
set "CP=%CP%;%M2%\com\mysql\mysql-connector-j\8.3.0\mysql-connector-j-8.3.0.jar"
set "CP=%CP%;%M2%\com\zaxxer\HikariCP\5.0.1\HikariCP-5.0.1.jar"
set "CP=%CP%;%M2%\com\fasterxml\jackson\core\jackson-databind\2.15.4\jackson-databind-2.15.4.jar"
set "CP=%CP%;%M2%\com\fasterxml\jackson\core\jackson-core\2.15.4\jackson-core-2.15.4.jar"
set "CP=%CP%;%M2%\com\fasterxml\jackson\core\jackson-annotations\2.15.4\jackson-annotations-2.15.4.jar"
set "CP=%CP%;%M2%\com\fasterxml\jackson\datatype\jackson-datatype-jsr310\2.15.4\jackson-datatype-jsr310-2.15.4.jar"
set "CP=%CP%;%M2%\org\slf4j\slf4j-api\2.0.13\slf4j-api-2.0.13.jar"
set "CP=%CP%;%M2%\ch\qos\logback\logback-classic\1.4.14\logback-classic-1.4.14.jar"
set "CP=%CP%;%M2%\ch\qos\logback\logback-core\1.4.14\logback-core-1.4.14.jar"
set "CP=%CP%;%M2%\com\healthmarketscience\jackcess\jackcess\4.0.8\jackcess-4.0.8.jar"
set "CP=%CP%;%M2%\org\apache\commons\commons-lang3\3.20.0\commons-lang3-3.20.0.jar"
set "CP=%CP%;%M2%\commons-logging\commons-logging\1.2\commons-logging-1.2.jar"

java --module-path "%FX_PATH%" --add-modules javafx.controls,javafx.graphics --enable-native-access=javafx.graphics -cp "%CP%" com.papaver.pharma.Launcher
if %errorlevel% neq 0 pause
endlocal
