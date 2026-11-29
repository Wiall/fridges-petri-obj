# Збирання та запуск без Maven (потрібен лише JDK 21+). Запуск з кореня проєкту:
#   .\run.ps1                 - верифікація моделі (fridges.VerificationMain)
#   .\run.ps1 VerificationMain - окремий етап
param([string]$Main = "VerificationMain")
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$cp = "lib\petri-math-2.6.0.jar;lib\slf4j-api-2.0.17.jar"
if (Test-Path "target\classes") { Remove-Item -Recurse -Force "target\classes" }
New-Item -ItemType Directory -Force "target\classes" | Out-Null
$src = Get-ChildItem -Recurse "src\main\java" -Filter *.java | ForEach-Object { Resolve-Path -Relative $_.FullName }
javac -encoding UTF-8 --release 21 -d "target\classes" -cp $cp $src
if ($LASTEXITCODE -ne 0) { exit 1 }
Copy-Item -Recurse "src\main\resources\*" "target\classes\"
java "-Djava.awt.headless=true" -Xmx6g -cp "target\classes;$cp" "fridges.$Main"
