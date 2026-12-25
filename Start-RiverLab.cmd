@echo off
setlocal
cd /d "%~dp0"
set "JAVA_CMD=java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
"%JAVA_CMD%" -version
if errorlevel 1 (
  echo Install JDK 21 and add Java to PATH, or run RiverLab.java from IntelliJ IDEA.
  pause
  exit /b 1
)
set "APP_JAR=run\RiverLab.jar"
if not exist "%APP_JAR%" (
  echo Missing bundled JAR. Open the project in IntelliJ or build with mvnw.cmd package.
  pause
  exit /b 1
)
if not defined SERVER_PORT set "SERVER_PORT=8090"
echo.
echo When the console says Started RiverLab, open http://127.0.0.1:%SERVER_PORT/
echo Keep this window open while training. Press Ctrl+C to stop.
echo.
"%JAVA_CMD%" -jar "%APP_JAR%"
if errorlevel 1 (
  echo Check that Java is version 21 and another copy is not already running.
  pause
)
