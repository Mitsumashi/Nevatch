@echo off
rem Rebuilds Nevatch.exe from the code in ..\client. Everyone's Nevatch then updates itself through the VPN
rem when it next starts and connects, or within a day while it stays connected. The server doesn't need a restart.
rem (The Android app updates from client\dist\Nevatch-Android.apk, which building it in ..\android puts there.)
call "%~dp0..\client\build.cmd"
if errorlevel 1 (
  echo.
  echo Building failed, so nobody gets updated.
  pause
  exit /b 1
)
echo.
echo Done. Everyone's Nevatch updates itself when it next starts and connects,
echo or within a day while it stays connected.
pause
