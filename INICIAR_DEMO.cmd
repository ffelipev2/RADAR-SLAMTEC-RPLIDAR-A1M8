@echo off
setlocal
cd /d "%~dp0"
set "LIDAR_PYTHON=%LOCALAPPDATA%\Programs\Python\Python310\python.exe"
if not exist "%LIDAR_PYTHON%" (
    echo No se encontro Python 3.10. Consulta LEEME.txt para usar otra version.
    pause
    exit /b 1
)
"%LIDAR_PYTHON%" -c "import serial; from PIL import Image; import tkinter" >nul 2>&1
if errorlevel 1 (
    echo Faltan dependencias. Ejecuta con ese Python: -m pip install -r requirements.txt
    pause
    exit /b 1
)
"%LIDAR_PYTHON%" "%~dp0lidar_demo.py" --port COM17 --connect
if errorlevel 1 (
    echo Hubo un error. Consulta lidar_demo.log o el mensaje anterior.
    pause
)
