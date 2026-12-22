@echo off
setlocal EnableExtensions
cd /d "%~dp0"

where pyinstaller >nul 2>&1
if errorlevel 1 (
  echo Instalando PyInstaller e dependencias...
  pip install --disable-pip-version-check pyinstaller -q
  if errorlevel 1 (
    echo Erro ao instalar PyInstaller.
    pause
    exit /b 1
  )
  pip install --disable-pip-version-check -r requirements.txt -q
) else (
  if /I "%~1"=="--reinstall" (
    echo Reinstalando dependencias...
    pip install --disable-pip-version-check -r requirements.txt -q
  )
)

echo Fechando instancias abertas do BeatSync (se houver)...
taskkill /IM BeatSync.exe /F >nul 2>&1
taskkill /IM spotdl-gui.exe /F >nul 2>&1
timeout /t 1 /nobreak >nul

echo.
echo Gerando pacote portatil completo do BeatSync (FFmpeg + Deno + yt-dlp embutidos)...
echo Dica: nao abra dist\BeatSync\BeatSync.exe durante o build.
echo.

if exist "dist\spotdl-gui.exe" del /f /q "dist\spotdl-gui.exe" >nul 2>&1

pyinstaller --noconfirm spotdl-gui.spec
set BUILD_EXIT=%ERRORLEVEL%

echo.
if %BUILD_EXIT% NEQ 0 (
  echo ========================================
  echo  BUILD FALHOU ^(codigo %BUILD_EXIT%^)
  echo ========================================
  echo.
  echo Tente:
  echo   1. Fechar BeatSync.exe e python app.py
  echo   2. Apagar a pasta build manualmente
  echo   3. Rodar build.bat de novo
  echo.
  pause
  exit /b %BUILD_EXIT%
)

if exist "dist\BeatSync\BeatSync.exe" (
  echo ========================================
  echo  Pronto: dist\BeatSync\BeatSync.exe
  echo ========================================
  echo.
  echo Pacote 100%% portatil (FFmpeg + Deno + yt-dlp embutidos).
  echo Voce pode copiar a pasta dist\BeatSync\ para qualquer PC Windows.
) else (
  echo Build terminou mas dist\BeatSync\BeatSync.exe nao foi encontrado.
  pause
  exit /b 1
)

pause
exit /b 0
