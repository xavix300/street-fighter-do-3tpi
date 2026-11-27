@echo off
setlocal
cd /d "%~dp0"

where mvn >nul 2>nul
if errorlevel 1 (
    echo Erro: Maven nao encontrado no PATH.
    echo Instale o Maven e o JDK 21 e tente novamente.
    pause
    exit /b 1
)

call mvn clean compile exec:java
if errorlevel 1 (
    echo.
    echo O jogo terminou com erro. Verifique a mensagem acima.
) else (
    echo.
    echo O jogo foi fechado.
)

pause
