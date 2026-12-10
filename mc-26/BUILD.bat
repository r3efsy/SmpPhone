@echo off
title Building SMP Phone (26.2 + 26.3)
cd /d "%~dp0"
java -version >nul 2>&1 || (echo Java 25 is not installed. Get it from https://adoptium.net/ then run this again. & pause & exit /b 1)
if not exist output mkdir output
for %%v in (26.2 26.3) do (
  echo ===== Building for Minecraft %%v =====
  call gradlew.bat clean build -Pmc=%%v
  if errorlevel 1 (echo. & echo BUILD FAILED for %%v - copy the error above and send it to Claude. & pause & exit /b 1)
  for %%f in (build\libs\*.jar) do echo %%f | findstr /v /i "sources" >nul && copy /y "%%f" output\ >nul
)
echo. & echo Done! Both jars are in the "output" folder.
explorer output
pause
