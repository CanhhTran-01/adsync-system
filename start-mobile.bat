@echo off
setlocal
title AdSync - Mobile - Expo Go
powershell.exe -NoLogo -NoProfile -File "%~dp0scripts\adsync-mobile.ps1" Start
if errorlevel 1 (
    pause
    exit /b 1
)
exit /b 0
