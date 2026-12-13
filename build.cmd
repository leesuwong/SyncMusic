@echo off
setlocal
call "%~dp0mvnw.cmd" -B -ntp clean verify %*
exit /b %ERRORLEVEL%
