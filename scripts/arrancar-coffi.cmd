@echo off
rem Arranca el Anuario al iniciar sesión, sin ventana. Lo llama la carpeta Inicio.
"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File "%~dp0arrancar-coffi.ps1"
