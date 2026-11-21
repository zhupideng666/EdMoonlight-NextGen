[CmdletBinding()]
param(
    [string]$InstanceDirectory = 'F:\moonlight\versions\EdMoonlight nextgen',
    [string]$SourceJar = (Join-Path $PSScriptRoot 'build\libs\edmoonlight-1.0.0.jar')
)

$ErrorActionPreference = 'Stop'
$taskInstance = [IO.Path]::GetFullPath($InstanceDirectory).TrimEnd('\', '/')
$taskSource = (Resolve-Path -LiteralPath $SourceJar).ProviderPath
$taskMods = Join-Path $taskInstance 'mods'
$taskTarget = Join-Path $taskMods 'edmoonlight-1.0.0.jar'
if (-not (Test-Path -LiteralPath $taskMods -PathType Container)) {
    throw "Instance mods directory does not exist: $taskMods"
}
if ($taskSource -eq $taskTarget) { throw 'The source jar must be a separate build artifact.' }

function Assert-InstanceStopped {
    $taskJavaProcesses = @(Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'javaw.exe'")
    foreach ($taskProcess in $taskJavaProcesses) {
        $taskCommand = $taskProcess.CommandLine
        if ([string]::IsNullOrWhiteSpace($taskCommand)) {
            throw "Cannot inspect Java process $($taskProcess.ProcessId); deployment cancelled."
        }
        $taskGameDir = [regex]::Match($taskCommand,
            '(?i)(?:^|\s)--gameDir(?:\s+|=)(?:"(?<quoted>[^"]+)"|(?<plain>\S+))')
        if ($taskGameDir.Success) {
            $taskDirectory = $taskGameDir.Groups['quoted'].Value
            if (-not $taskDirectory) { $taskDirectory = $taskGameDir.Groups['plain'].Value }
            $taskDirectory = [IO.Path]::GetFullPath($taskDirectory).TrimEnd('\', '/')
            if ($taskDirectory -eq $taskInstance) {
                throw "Instance is running (PID $($taskProcess.ProcessId)). Exit Minecraft before deploying."
            }
        }
        if ($taskCommand.IndexOf($taskTarget, [StringComparison]::OrdinalIgnoreCase) -ge 0) {
            throw "The target jar is in use by Java process $($taskProcess.ProcessId). Exit it before deploying."
        }
    }
}

function Assert-ValidModJar([string]$JarPath) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $taskArchive = [IO.Compression.ZipFile]::OpenRead($JarPath)
    try {
        $taskMetadata = $taskArchive.GetEntry('fabric.mod.json')
        if ($null -eq $taskMetadata) { throw 'Missing fabric.mod.json.' }
        $taskReader = [IO.StreamReader]::new($taskMetadata.Open())
        try { $taskMod = $taskReader.ReadToEnd() | ConvertFrom-Json }
        finally { $taskReader.Dispose() }
        if ($taskMod.id -ne 'edmoonlight') { throw 'The source is not an EdMoonlight mod jar.' }
        if ($null -eq $taskArchive.GetEntry('wtf/moonlight/gui/hud/BuiltinHuds.class')) {
            throw 'Missing BuiltinHuds.class.'
        }
        $taskBuffer = New-Object byte[] 65536
        foreach ($taskEntry in $taskArchive.Entries) {
            $taskStream = $taskEntry.Open()
            try {
                $taskBytes = [long]0
                while (($taskRead = $taskStream.Read($taskBuffer, 0, $taskBuffer.Length)) -gt 0) {
                    $taskBytes += $taskRead
                }
                if ($taskBytes -ne $taskEntry.Length) { throw "Truncated jar entry: $($taskEntry.FullName)" }
            }
            finally { $taskStream.Dispose() }
        }
    }
    finally { $taskArchive.Dispose() }
}

Assert-InstanceStopped
$taskStage = Join-Path $taskMods ('.edmoonlight-deploy-' + [guid]::NewGuid().ToString('N') + '.tmp')
try {
    $taskExpectedHash = (Get-FileHash -LiteralPath $taskSource -Algorithm SHA256).Hash
    Copy-Item -LiteralPath $taskSource -Destination $taskStage
    if ((Get-FileHash -LiteralPath $taskStage -Algorithm SHA256).Hash -ne $taskExpectedHash) {
        throw 'Build artifact changed during staging; run deployment again after the build finishes.'
    }
    Assert-ValidModJar $taskStage
    # Recheck after validation. Never fall back to overwriting the live file in place.
    Assert-InstanceStopped
    $taskBackup = $null
    if (Test-Path -LiteralPath $taskTarget) {
        $taskBackup = $taskTarget + '.before-deploy-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff') + '.bak'
        [IO.File]::Replace($taskStage, $taskTarget, $taskBackup)
    }
    else {
        [IO.File]::Move($taskStage, $taskTarget)
    }
    if ((Get-FileHash -LiteralPath $taskTarget -Algorithm SHA256).Hash -ne $taskExpectedHash) {
        throw "Deployment hash mismatch. Previous jar backup: $taskBackup"
    }
    [pscustomobject]@{ Jar = $taskTarget; Backup = $taskBackup; SHA256 = $taskExpectedHash }
}
finally {
    if (Test-Path -LiteralPath $taskStage) { Remove-Item -LiteralPath $taskStage }
}
