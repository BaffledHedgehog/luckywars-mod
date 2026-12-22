@echo off
setlocal
cd /d "%~dp0"
where python >nul 2>nul
if errorlevel 1 (
  echo Python 3.11 or newer is required.
  pause
  exit /b 1
)
python -c "import paramiko" >nul 2>nul
if errorlevel 1 (
  python -m pip install --user paramiko==3.5.1
  if errorlevel 1 (
    echo Could not install Paramiko.
    pause
    exit /b 1
  )
)
python "%~dp0.github\publish_resourcepack_ru.py" --pack "%~dp0." %*
set "publish_result=%errorlevel%"
echo.
if not "%publish_result%"=="0" echo Publication failed. Check the message above.
pause
exit /b %publish_result%
