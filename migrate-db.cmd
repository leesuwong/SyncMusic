@echo off
setlocal
call "%~dp0.mvn\find-java.cmd"
pushd "%~dp0"
set "JAVA_EXE=java"
if defined JAVA_HOME set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
"%JAVA_EXE%" -cp "syncmusic-server\target\syncmusic-server-2.0.0.jar;syncmusic-server\target\lib\*" syncmusic.bootstrap.MigrateMain %*
set "RESULT=%ERRORLEVEL%"
popd
exit /b %RESULT%
