$ErrorActionPreference = "Stop"

if ($env:JAVA_HOME) {
  $javaInBin = Join-Path $env:JAVA_HOME "bin\java.exe"
  $javaHere = Join-Path $env:JAVA_HOME "java.exe"
  if (-not (Test-Path $javaInBin) -and (Test-Path $javaHere)) {
    $env:JAVA_HOME = Split-Path $env:JAVA_HOME -Parent
  }
}

$mvnw = Join-Path (Split-Path $PSScriptRoot -Parent) "mvnw.cmd"
& $mvnw @args
exit $LASTEXITCODE
