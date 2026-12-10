
@echo off
chcp 65001 >nul
:: skrypt lezy w scripts/ - pracuj w katalogu glownym repozytorium
cd /d "%~dp0.."
title SUMMIT - GitHub Update

echo ==========================================
echo       SUMMIT: Beyond Limits
echo          GITHUB UPDATE
echo ==========================================
echo.

if not exist ".git" (
    echo [BLAD] Brak repozytorium Git!
    pause
    exit /b 1
)

:: Opis aktualizacji
set /p "MESSAGE=Podaj opis aktualizacji: "
if "%MESSAGE%"=="" set "MESSAGE=Aktualizacja SUMMIT"

echo.
echo [1/3] Dodawanie wszystkich plikow...
git add -A
if errorlevel 1 goto error

echo.
echo [2/3] Tworzenie nowego commita...
git commit --allow-empty -m "%MESSAGE%"
if errorlevel 1 goto error

echo.
echo [3/3] Wysylanie na GitHub...
git push origin main
if errorlevel 1 goto error

echo.
echo ==========================================
echo       SUMMIT - AKTUALIZACJA ZAKONCZONA!
echo ==========================================
pause
exit /b 0

:error
echo.
echo [BLAD] Wystapil problem!
pause
exit /b 1
