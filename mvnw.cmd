@echo off
setlocal
call "%~dp0.mvn\find-java.cmd"
pushd "%~dp0"
if exist ".tools\apache-maven-3.9.9\bin\mvn.cmd" goto ready
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0.mvn\bootstrap.ps1"
if errorlevel 1 (
  popd
  exit /b 1
)
:ready
call ".tools\apache-maven-3.9.9\bin\mvn.cmd" %*
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%
