@echo off
setlocal
set "packDir=%APPDATA%\FreesmLauncher\instances\26.3(1)\minecraft\resourcepacks\all_in_one_1.21.8"
set "packPython=%LOCALAPPDATA%\LuckyWars\tools\development\.venv\Scripts\python.exe"
if not exist "%packPython%" set "packPython=python"
"%packPython%" -B "%~dp0sync_name_frame_parts.py" --pack "%packDir%" --server-metrics
if errorlevel 1 goto failed
"%packPython%" -B "%~dp0sync_new_drop_grid.py" --pack "%packDir%"
if errorlevel 1 goto failed
echo Done. Press F3+T in Minecraft to reload the pack.
if /I not "%~1"=="--quiet" pause
exit /b 0
:failed
echo Could not update font metrics. See the error above.
if /I not "%~1"=="--quiet" pause
exit /b 1
