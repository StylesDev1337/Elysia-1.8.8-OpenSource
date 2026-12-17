@echo off
setlocal
rem Elysia release publisher wrapper. Set GITHUB_TOKEN (or GH_TOKEN) before running.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0release.ps1" %*
endlocal


pause