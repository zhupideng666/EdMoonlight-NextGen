@echo off
setlocal
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0github-upload.ps1" %*
set "uploadExitCode=%ERRORLEVEL%"
echo.
pause
exit /b %uploadExitCode%
