@echo off
rem Rebuilds Nevatch.exe from the code in ..\client. Everyone's Nevatch then offers it the next time it starts and
rem connects (or when they click Check for updates), and installs it when they click Install. No server restart needed.
rem (The Android app updates from client\dist\Nevatch-Android.apk, which building it in ..\android puts there.)
call "%~dp0..\client\build.cmd"
if errorlevel 1 (
  echo.
  echo Building failed, so nobody gets updated.
  pause
  exit /b 1
)
echo.
echo Done. Everyone's Nevatch offers the update the next time it starts and connects,
echo or when they click Check for updates.
pause
