$ErrorActionPreference = "Stop"

# Ejecutar desde la carpeta raíz del proyecto Android.
$assets = Join-Path (Get-Location) "app/src/main/assets"
New-Item -ItemType Directory -Force -Path $assets | Out-Null

$url = "https://raw.githubusercontent.com/olea/lemarios/master/verbos-espanol-conjugaciones.txt"
$out = Join-Path $assets "verbos_conjugados.txt"

Invoke-WebRequest -Uri $url -OutFile $out
Write-Host "Diccionario descargado en: $out"
Write-Host "No se ha filtrado todavía según el diccionario oficial de Scrabble."
