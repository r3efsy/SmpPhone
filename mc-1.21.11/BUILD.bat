@echo off
title Building SMP Phone (1.21.11)
cd /d "%~dp0"
java -version >nul 2>&1 || (echo Java 21 is not installed. Get it from https://adoptium.net/ then run this again. & pause & exit /b 1)
call gradlew.bat build
if errorlevel 1 (echo. & echo BUILD FAILED - copy the error above and send it to Claude. & pause & exit /b 1)
if not exist output mkdir output
for %%f in (build\libs\*.jar) do echo %%f | findstr /v /i "sources" >nul && copy /y "%%f" output\ >nul
echo. & echo Done! Your mod is in the "output" folder.
explorer output
pause
