@echo off
setlocal
pushd "%~dp0"
rem Keep MySQL and log volumes. Never use down -v for routine shutdown.
docker compose down
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%
