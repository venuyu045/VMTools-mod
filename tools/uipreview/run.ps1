param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$PreviewArgs
)

$ErrorActionPreference = "Stop"
$ModDir = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$DefaultJdk25 = "C:\Program Files\Eclipse Adoptium\jdk-25.0.3.9-hotspot"
$JavaHome = if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\javac.exe")) -and ($env:JAVA_HOME -like "*25*")) {
    $env:JAVA_HOME
} elseif (Test-Path (Join-Path $DefaultJdk25 "bin\javac.exe")) {
    $DefaultJdk25
} elseif ($env:JAVA_HOME) {
    $env:JAVA_HOME
} else {
    throw "未找到 JDK 25，请先设置 JAVA_HOME。"
}

$env:JAVA_HOME = $JavaHome
$env:PATH = "$(Join-Path $JavaHome 'bin');$env:PATH"
$AdapterClass = if ($env:UIPREVIEW_ADAPTER) { $env:UIPREVIEW_ADAPTER } else { "com.venus.tools.uipreview.ToolsAdapter" }

Push-Location $ModDir
try {
    $env:JAVA_TOOL_OPTIONS = "-Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=7897 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7897"
    $cpOutput = & .\gradlew.bat -q -I tools/uipreview/print-classpath.gradle printClientCp --offline
    $cpLine = ($cpOutput | Where-Object { $_ -like "CLIENT_CP=*" } | Select-Object -First 1)
    if (-not $cpLine) {
        throw "Failed to resolve CLIENT_CP from Gradle."
    }
    $CP = $cpLine.Substring("CLIENT_CP=".Length)

    $Out = Join-Path $ModDir "build\uipreview\classes"
    if (Test-Path $Out) {
        Remove-Item -Path $Out -Recurse -Force
    }
    New-Item -ItemType Directory -Path $Out -Force | Out-Null

    $AppSources = Get-ChildItem -Path "tools\uipreview\app" -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
    $SourcePath = "tools\uipreview\stubs;tools\uipreview\fake;tools\uipreview\app;src\client\java;tools\uipreview\harness"

    $javacExe = Join-Path $JavaHome "bin\javac.exe"
    $javaExe = Join-Path $JavaHome "bin\java.exe"

    & $javacExe -encoding UTF-8 -nowarn -d $Out -cp $CP -sourcepath $SourcePath "tools\uipreview\harness\uipreview\UiPreview.java" @AppSources
    if ($LASTEXITCODE -ne 0) {
        throw "javac failed with exit code $LASTEXITCODE"
    }

    $env:JAVA_TOOL_OPTIONS = $null
    & $javaExe "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" `
        "-Djava.awt.headless=true" "-Dvmf.modDir=$ModDir" "-Duipreview.adapter=$AdapterClass" `
        -cp "$Out;$CP" uipreview.UiPreview @PreviewArgs
    if ($LASTEXITCODE -ne 0) {
        throw "UiPreview exited with code $LASTEXITCODE"
    }
}
finally {
    Pop-Location
}
