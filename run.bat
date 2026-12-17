@echo off
cd /d "%~dp0"
if not exist out mkdir out
echo Compiling...
javac -encoding UTF-8 -d out *.java
if errorlevel 1 (
  echo.
  echo Compilation failed. Make sure a JDK 8 or newer is installed and "javac" is on your PATH.
  pause
  exit /b 1
)
echo Starting Nucleus Scheduler on http://localhost:8080 ...
java -cp out Main %*
pause
