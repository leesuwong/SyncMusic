@echo off
rem Keep an explicitly configured JDK; otherwise prefer a real installation over PATH shims.
if defined JAVA_HOME exit /b 0
for /d %%J in ("%ProgramFiles%\Eclipse Adoptium\jdk-17*") do if exist "%%~J\bin\java.exe" set "JAVA_HOME=%%~J"
if defined JAVA_HOME exit /b 0
for /d %%J in ("%ProgramFiles%\Java\jdk-17*") do if exist "%%~J\bin\java.exe" set "JAVA_HOME=%%~J"
if defined JAVA_HOME exit /b 0
for /d %%J in ("%ProgramFiles%\Java\jdk-*") do if exist "%%~J\bin\java.exe" set "JAVA_HOME=%%~J"
if defined JAVA_HOME exit /b 0
for /d %%J in ("%ProgramFiles%\Eclipse Adoptium\jdk-*") do if exist "%%~J\bin\java.exe" set "JAVA_HOME=%%~J"
exit /b 0
