@echo off
rem EMS local MySQL init script: execute docs/design/schema.sql and verify 19 tables.
rem Usage: set DB_PASSWORD=your_password then scripts\init-db.bat
setlocal enabledelayedexpansion

set "SCRIPT_DIR=%~dp0"
set "SCHEMA_FILE=%SCRIPT_DIR%..\docs\design\schema.sql"
if "%DB_HOST%"=="" set "DB_HOST=127.0.0.1"
if "%DB_PORT%"=="" set "DB_PORT=3306"
if "%DB_USER%"=="" set "DB_USER=root"
if "%DB_PASSWORD%"=="" set "DB_PASSWORD=123456"
if "%DB_NAME%"=="" set "DB_NAME=ems"

echo [INFO] Importing %SCHEMA_FILE% to %DB_HOST%:%DB_PORT% ...
mysql -h %DB_HOST% -P %DB_PORT% -u %DB_USER% -p%DB_PASSWORD% --default-character-set=utf8mb4 < "%SCHEMA_FILE%"
if errorlevel 1 exit /b 1

for /f "usebackq" %%i in (`mysql -h %DB_HOST% -P %DB_PORT% -u %DB_USER% -p%DB_PASSWORD% -N -B -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='%DB_NAME%';"`) do set "TABLE_COUNT=%%i"
echo [INFO] Table count: %TABLE_COUNT%
if not "%TABLE_COUNT%"=="19" (
  echo [ERROR] Expected 19 tables, got %TABLE_COUNT%
  exit /b 1
)
echo [OK] %DB_NAME% initialized with %TABLE_COUNT% tables
endlocal
