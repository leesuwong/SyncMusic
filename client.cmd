@echo off
setlocal
call "%~dp0.mvn\find-java.cmd"
pushd "%~dp0"
if not exist "syncmusic-client\target\syncmusic-client-2.0.0.jar" (
  echo Run build.cmd first.
  popd
  exit /b 1
)
set "JAVA_EXE=java"
if defined JAVA_HOME set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
"%JAVA_EXE%" "-Djavafx.cachedir=%~dp0.syncmusic-cache" -cp "syncmusic-client\target\syncmusic-client-2.0.0.jar;syncmusic-client\target\lib\*" syncmusic.ClientMain %*
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%

