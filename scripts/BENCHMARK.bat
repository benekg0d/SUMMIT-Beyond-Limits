@echo off
chcp 65001 >nul
:: skrypt lezy w scripts/ - pracuj w katalogu glownym repozytorium
cd /d "%~dp0.."
title SUMMIT - Benchmark

echo ==========================================
echo       SUMMIT: Beyond Limits
echo          POMIAR WYDAJNOSCI
echo ==========================================
echo.
echo 1) Pomiar CPU (bez okna): generowanie swiata, siatki, symulacja
call gradlew.bat cpuBenchmark
if errorlevel 1 (
    echo [BLAD] Pomiar CPU nie powiodl sie.
    pause
    exit /b 1
)
echo.
echo 2) Pomiar w grze (GPU): 3 fazy po 20 s, VSync wylaczony. Nie ruszaj myszy; Esc przerywa.
call gradlew.bat run --args="--benchmark"
echo.
echo Wyniki: %APPDATA%\StiffSocksStudio\SUMMIT\logs\benchmark.txt (+ benchmark_DATA.csv)
echo         build\cpu-benchmark-home\logs\cpu_benchmark.txt
start "" "%APPDATA%\StiffSocksStudio\SUMMIT\logs"
pause
