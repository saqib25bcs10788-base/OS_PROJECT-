param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]] $ProgramArgs
)

$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$ClassesDir = Join-Path $ProjectRoot "target\classes"

New-Item -ItemType Directory -Force -Path $ClassesDir | Out-Null

javac --release 25 -d $ClassesDir (Join-Path $ProjectRoot "src\main\java\Main.java")
java -cp $ClassesDir Main @ProgramArgs
