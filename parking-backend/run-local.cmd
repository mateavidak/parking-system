@echo off
cd /d "%~dp0"
if exist "..\infra\.env" (
  for /f "usebackq eol=# tokens=1,* delims==" %%A in ("..\infra\.env") do set "%%A=%%B"
)
call mvnw.cmd spring-boot:run
