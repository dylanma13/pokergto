@echo off
setlocal
cd /d "%~dp0"
set "JAVA_CMD=java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
"%JAVA_CMD%" -version
if errorlevel 1 (
  echo Install JDK 21 and add Java to PATH, or run NoLimit.java from VS Code.
  pause
  exit /b 1
)
set "APP_JAR=run\NoLimit-7.jar"
if not defined SERVER_PORT set "SERVER_PORT=8090"
echo.
echo When the console says Started NoLimit, open http://127.0.0.1:%SERVER_PORT/
echo Keep this window open while training. Press Ctrl+C to stop.
echo.
if exist "%APP_JAR%" (
  "%JAVA_CMD%" -jar "%APP_JAR%"
) else (
  call mvnw.cmd clean spring-boot:run
)
if errorlevel 1 (
  echo Check that Java is version 21 and another copy is not already running.
  pause
)
