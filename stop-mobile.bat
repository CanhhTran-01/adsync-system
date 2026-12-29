@echo off
setlocal
title AdSync - Stop Mobile
powershell.exe -NoLogo -NoProfile -File "%~dp0scripts\adsync-mobile.ps1" Stop
if errorlevel 1 (
    pause
    exit /b 1
)
exit /b 0
