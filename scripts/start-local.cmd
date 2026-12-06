@echo off
cd /d "%~dp0\.."
call mvnw.cmd -q -DskipTests package
if errorlevel 1 exit /b %errorlevel%
java -Dfile.encoding=UTF-8 -jar target\goutte-enquete-1.0.0.jar %*
