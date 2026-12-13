@echo off
setlocal
set "SYNCMUSIC_TRANSPORT=plain"
call "%~dp0client.cmd" localhost 5555
exit /b %ERRORLEVEL%
