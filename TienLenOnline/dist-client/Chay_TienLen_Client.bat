@echo off
chcp 65001 >nul
title Tien Len Online - RMI & TCP Client
cd /d "%~dp0"

where java >nul 2>nul
if errorlevel 1 (
    echo [LOI] May nay chua cai Java 21!
    echo Vui long cai JDK 21 ^(Eclipse Temurin 21^) roi chay lai file nay.
    pause
    exit /b 1
)

echo Dang khoi dong Tien Len Online Client ^(Java RMI / TCP Socket^)...
java -Dfile.encoding=UTF-8 --module-path "%~dp0libs" --add-modules javafx.controls,javafx.graphics,javafx.base -cp "%~dp0libs\*" com.example.tienlen.client.ClientLauncher

if errorlevel 1 (
    echo.
    echo [LOI] Khong khoi dong duoc Client. Vui long kiem tra phien ban Java ^(can Java 21^):
    java -version
    pause
)
