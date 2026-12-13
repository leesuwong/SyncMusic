@echo off
setlocal
set "SYNCMUSIC_TRANSPORT=plain"
call "%~dp0server.cmd" 5555 127.0.0.1
exit /b %ERRORLEVEL%
