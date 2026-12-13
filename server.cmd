@echo off
setlocal
call "%~dp0.mvn\find-java.cmd"
pushd "%~dp0"
if not exist "syncmusic-server\target\syncmusic-server-2.0.0.jar" (
  echo Run build.cmd first.
  popd
  exit /b 1
)
set "JAVA_EXE=java"
if defined JAVA_HOME set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
"%JAVA_EXE%" -jar "syncmusic-server\target\syncmusic-server-2.0.0.jar" %*
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%

