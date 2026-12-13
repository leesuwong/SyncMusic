@echo off
setlocal
call "%~dp0mvnw.cmd" -B -ntp test %*
exit /b %ERRORLEVEL%
