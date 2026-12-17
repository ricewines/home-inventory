@echo off
rem ================================================================
rem Start Eureka 3-node peer cluster: peer1=8761, peer2=8762, peer3=8763
rem Usage: scripts\start-cluster.cmd
rem Each peer runs in its own minimized window (close window to stop it).
rem ================================================================
setlocal enabledelayedexpansion
chcp 65001 >nul

cd /d "%~dp0.."
set "MODULE_DIR=%CD%"
set "LOG_DIR=%MODULE_DIR%\logs"
if not exist "%LOG_DIR%" mkdir "%LOG_DIR%"

rem ---------- locate JDK 21+ ----------
set "JAVA_BIN="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_BIN=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_BIN if exist "%USERPROFILE%\.jdks\ms-21.0.13.1\bin\java.exe" set "JAVA_BIN=%USERPROFILE%\.jdks\ms-21.0.13.1\bin\java.exe"
if not defined JAVA_BIN for /d %%D in ("%USERPROFILE%\.jdks\ms-21*") do if exist "%%D\bin\java.exe" set "JAVA_BIN=%%D\bin\java.exe"
if not defined JAVA_BIN for /f "delims=" %%J in ('where java 2^>nul') do if not defined JAVA_BIN set "JAVA_BIN=%%J"
if not defined JAVA_BIN (
  echo [ERROR] JDK 21+ not found. Set JAVA_HOME to a JDK 21 installation.
  exit /b 1
)
echo [INFO] Java: %JAVA_BIN%

rem ---------- locate jar, build if missing ----------
call :find_jar
if not defined JAR (
  echo [INFO] jar not found, building inventory-eureka-server ...
  call mvn -q -pl inventory-eureka-server -am -DskipTests package
  call :find_jar
)
if not defined JAR (
  echo [ERROR] Build failed or jar not found under target\
  exit /b 1
)
echo [INFO] Jar: %JAR%

rem ---------- start 3 peers (chixuehuidocker cluster profile + localhost overrides) ----------
call :start_peer peer1 8761
call :start_peer peer2 8762
call :start_peer peer3 8763

echo [INFO] Waiting for 3 peers to be ready ...
call :wait_port 8761
call :wait_port 8762
call :wait_port 8763

echo.
echo [OK] Eureka cluster started ^(3-node peer replication^)
echo      Console: http://localhost:8761/ ^| http://localhost:8762/ ^| http://localhost:8763/
echo      Logs   : %LOG_DIR%
echo      Stop   : close the 3 minimized "eureka-peerN" windows
exit /b 0

:find_jar
set "JAR="
for %%F in ("%MODULE_DIR%\target\inventory-eureka-server-*.jar") do (
  echo %%~nxF | findstr /i /v "\-sources\.jar \-plain\.jar" >nul && if not defined JAR set "JAR=%%~fF"
)
exit /b 0

:start_peer
set "PROFILE=%~1"
set "PORT=%~2"
if "%PROFILE%"=="peer1" (
  set "EUREKA_DEFAULT_ZONE=http://localhost:8762/eureka/,http://localhost:8763/eureka/"
) else if "%PROFILE%"=="peer2" (
  set "EUREKA_DEFAULT_ZONE=http://localhost:8761/eureka/,http://localhost:8763/eureka/"
) else (
  set "EUREKA_DEFAULT_ZONE=http://localhost:8761/eureka/,http://localhost:8762/eureka/"
)
set "EUREKA_PORT=%PORT%"
set "EUREKA_HOST=localhost"
set "EUREKA_MY_URL=http://localhost:%PORT%/eureka/"
echo [INFO] Starting %PROFILE% on port %PORT% ...
start "eureka-%PROFILE%" /min cmd /c ""%JAVA_BIN%" -jar "%JAR%" --spring.profiles.active=chixuehuidocker,%PROFILE% 1>"%LOG_DIR%\%PROFILE%.log" 2>&1"
exit /b 0

:wait_port
set "PORT=%~1"
set "READY="
for /l %%I in (1,1,60) do (
  if not defined READY (
    curl -s --max-time 2 "http://localhost:%PORT%/actuator/health" 2>nul | findstr /c:"\"status\":\"UP\"" >nul && set "READY=1"
    rem ping is used instead of timeout because Git's timeout.exe would shadow Windows timeout.exe
    if not defined READY ping -n 2 127.0.0.1 >nul
  )
)
if defined READY (
  echo   [UP]   http://localhost:%PORT%
) else (
  echo   [DOWN] http://localhost:%PORT%  - check %LOG_DIR%\*.log
)
exit /b 0
