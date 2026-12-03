@echo off
setlocal
cd /d "%~dp0"
if exist "..\infra\.env" (
  for /f "usebackq eol=# tokens=1,* delims==" %%A in ("..\infra\.env") do set "%%A=%%B"
)
if not defined SPRING_PROFILES_ACTIVE set "SPRING_PROFILES_ACTIVE=parking-local"
call mvnw.cmd spring-boot:run
exit /b %errorlevel%
