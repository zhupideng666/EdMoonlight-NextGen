#requires -Version 5.1
<#
.SYNOPSIS
Select, preview, commit and push EdMoonlight NextGen changes.
.EXAMPLE
.\github-upload.ps1 -Preview
.EXAMPLE
.\github-upload.ps1 -Message 'Fix HUD rendering' -Yes
.EXAMPLE
.\github-upload.ps1 -IncludeTests -NoPush -Message 'Update tests' -Yes
#>
[CmdletBinding()]
param(
    [string]$Message,
    [switch]$Preview,
    [switch]$IncludeTests,
    [switch]$IncludeScreenshots,
    [switch]$IncludeReferences,
    [string[]]$Exclude = @(),
    [string]$ConfigFile,
    [ValidatePattern('^[A-Za-z0-9][A-Za-z0-9._-]*$')]
    [string]$Remote = 'origin',
    [string]$RepositoryUrl,
    [switch]$NoPush,
    [switch]$Yes
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 2.0
$taskRoot = [IO.Path]::GetFullPath($PSScriptRoot).TrimEnd('\', '/')
if ([string]::IsNullOrWhiteSpace($ConfigFile)) {
    $ConfigFile = Join-Path $taskRoot 'github-upload.config.json'
}
$taskTempDirectory = $null
$taskStagedByScript = $false
$taskCommitted = $false
$taskExitCode = 0
$taskUtf8 = New-Object System.Text.UTF8Encoding($false)

function ConvertTo-NativeArgument([string]$Argument) {
    # Windows PowerShell 5.1 has no ProcessStartInfo.ArgumentList.
    $quoted = [regex]::Replace($Argument, '(\\*)"', {
        param($m)
        ($m.Groups[1].Value * 2) + '\"'
    })
    $quoted = [regex]::Replace($quoted, '(\\+)$', '$1$1')
    return '"' + $quoted + '"'
}

function Invoke-TaskGit {
    param(
        [string[]]$GitArgs,
        [string]$IndexFile,
        [switch]$AllowFailure,
        [switch]$ShowOutput,
        [switch]$LiveOutput
    )
    $start = New-Object System.Diagnostics.ProcessStartInfo
    $start.FileName = $script:taskGit
    $start.WorkingDirectory = $script:taskRoot
    $allArgs = @('-c', 'core.quotepath=false', '-c', 'color.ui=false', '-C', $script:taskRoot) + $GitArgs
    $start.Arguments = ($allArgs | ForEach-Object { ConvertTo-NativeArgument $_ }) -join ' '
    $start.UseShellExecute = $false
    $start.CreateNoWindow = -not $LiveOutput
    $start.RedirectStandardOutput = -not $LiveOutput
    $start.RedirectStandardError = -not $LiveOutput
    if (-not $LiveOutput) {
        $start.StandardOutputEncoding = $script:taskUtf8
        $start.StandardErrorEncoding = $script:taskUtf8
    }
    foreach ($name in @('GIT_DIR', 'GIT_COMMON_DIR', 'GIT_WORK_TREE', 'GIT_INDEX_FILE',
            'GIT_LITERAL_PATHSPECS', 'GIT_GLOB_PATHSPECS', 'GIT_NOGLOB_PATHSPECS', 'GIT_ICASE_PATHSPECS')) {
        $start.EnvironmentVariables.Remove($name)
    }
    $start.EnvironmentVariables['GIT_OPTIONAL_LOCKS'] = '0'
    if ($IndexFile) { $start.EnvironmentVariables['GIT_INDEX_FILE'] = $IndexFile }
    $process = New-Object System.Diagnostics.Process
    $process.StartInfo = $start
    try {
        [void]$process.Start()
        if ($LiveOutput) {
            # Inherit the console so SSH/Git credential and signing prompts are visible.
            $process.WaitForExit()
            $result = [pscustomobject]@{ ExitCode = $process.ExitCode; Out = ''; Err = '' }
        }
        else {
            $stdout = $process.StandardOutput.ReadToEndAsync()
            $stderr = $process.StandardError.ReadToEndAsync()
            $process.WaitForExit()
            $result = [pscustomobject]@{
                ExitCode = $process.ExitCode
                Out = $stdout.Result
                Err = $stderr.Result
            }
        }
    }
    finally { $process.Dispose() }
    if ($ShowOutput) {
        if ($result.Out) { Write-Host $result.Out.TrimEnd() }
        if ($result.Err) { Write-Host $result.Err.TrimEnd() }
    }
    if ($result.ExitCode -ne 0 -and -not $AllowFailure) {
        throw "Git 操作失败 (exit $($result.ExitCode)): $($GitArgs[0])`n$($result.Err)$($result.Out)"
    }
    return $result
}

function Read-TaskChoice([string]$Prompt) {
    return (Read-Host "$Prompt [y/N]") -match '^(?i:y|yes|是)$'
}

function Assert-TaskIndexClean {
    $staged = Invoke-TaskGit -GitArgs @('diff', '--cached', '--name-only', '-z', '--no-renames')
    if ($staged.Out.Length -gt 0) {
        throw '已有暂存文件。请先处理现有暂存，再运行提交；可以用 -Preview 查看筛选结果。脚本不会清空或混入你的暂存。'
    }
}

function Assert-TaskNoOperation {
    foreach ($marker in @('MERGE_HEAD', 'CHERRY_PICK_HEAD', 'REVERT_HEAD', 'rebase-merge', 'rebase-apply', 'sequencer')) {
        $location = (Invoke-TaskGit -GitArgs @('rev-parse', '--git-path', $marker)).Out.Trim()
        if (-not [IO.Path]::IsPathRooted($location)) { $location = Join-Path $script:taskRoot $location }
        if (Test-Path -LiteralPath $location) {
            throw "仓库有未完成的 Git 操作 ($marker)，请先完成或取消该操作。"
        }
    }
}

function Write-TaskPathspecFile([string]$FilePath, [string[]]$Paths) {
    $literalPaths = @($Paths | ForEach-Object { ':(top,literal)' + $_ })
    [IO.File]::WriteAllText($FilePath, (($literalPaths -join [char]0) + [char]0), $script:taskUtf8)
}

try {
    $taskGit = (Get-Command git.exe -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
    if (-not (Test-Path -LiteralPath (Join-Path $taskRoot '.git'))) {
        throw '脚本所在目录没有自己的 .git；为避免操作父仓库，已停止。请将脚本放在 NextGen 仓库根目录。'
    }
    $actualRoot = (Invoke-TaskGit -GitArgs @('rev-parse', '--show-toplevel')).Out.Trim()
    if ([IO.Path]::GetFullPath($actualRoot).TrimEnd('\', '/') -ne $taskRoot) {
        throw "Git 根目录不是 NextGen 工程目录，已停止：$actualRoot"
    }
    $branchResult = Invoke-TaskGit -GitArgs @('symbolic-ref', '--quiet', '--short', 'HEAD') -AllowFailure
    if ($branchResult.ExitCode -ne 0) { throw '当前处于 detached HEAD，请先切换到要提交的分支。' }
    $taskBranch = $branchResult.Out.Trim()
    Assert-TaskNoOperation
    if (-not $Preview) { Assert-TaskIndexClean }

    $config = Get-Content -LiteralPath $ConfigFile -Raw -Encoding UTF8 | ConvertFrom-Json
    foreach ($category in @('alwaysExclude', 'tests', 'screenshots', 'references')) {
        if ($null -eq $config.PSObject.Properties[$category] -or $config.$category -isnot [Array]) {
            throw "配置中的 $category 必须是 glob 字符串数组：$ConfigFile"
        }
    }
    if (-not $Preview -and -not $Yes) {
        if (-not $IncludeTests) { $IncludeTests = Read-TaskChoice '本次包含测试代码和测试脚本吗？' }
        if (-not $IncludeScreenshots) { $IncludeScreenshots = Read-TaskChoice '本次包含游戏截图和录屏吗？' }
        if (-not $IncludeReferences) { $IncludeReferences = Read-TaskChoice '本次包含 port / _port 移植参考资料吗？' }
    }

    $patterns = @($config.alwaysExclude)
    if (-not $IncludeTests) { $patterns += @($config.tests) }
    if (-not $IncludeScreenshots) { $patterns += @($config.screenshots) }
    if (-not $IncludeReferences) { $patterns += @($config.references) }
    $patterns += $Exclude
    $pathspecs = @('.')
    foreach ($pattern in $patterns) {
        if ($pattern -isnot [string] -or [string]::IsNullOrWhiteSpace($pattern) -or
                $pattern.StartsWith('/') -or $pattern.Contains('\') -or $pattern -match '(^|/)\.\.(/|$)|:') {
            throw "无效排除规则：$pattern。请用仓库根相对路径和 /，例如 docs/**。"
        }
        $pathspecs += ':(top,glob,exclude)' + $pattern
    }

    # Seed a separate index from HEAD. Existing staged content never enters the preview.
    $headResult = Invoke-TaskGit -GitArgs @('rev-parse', '--verify', 'HEAD') -AllowFailure
    $taskOriginalHead = $null
    if ($headResult.ExitCode -eq 0) { $taskOriginalHead = $headResult.Out.Trim() }
    $taskTempDirectory = Join-Path ([IO.Path]::GetTempPath()) ('edmoonlight-github-' + [guid]::NewGuid().ToString('N'))
    [void][IO.Directory]::CreateDirectory($taskTempDirectory)
    $taskTempIndex = Join-Path $taskTempDirectory 'index'
    if ($taskOriginalHead) {
        $null = Invoke-TaskGit -GitArgs @('read-tree', $taskOriginalHead) -IndexFile $taskTempIndex
    }
    else { $null = Invoke-TaskGit -GitArgs @('read-tree', '--empty') -IndexFile $taskTempIndex }
    # Enumerate files first: passing negative directory globs straight to `git add`
    # can make Git treat ignored directory entries as explicit additions.
    $candidateText = (Invoke-TaskGit -GitArgs (@('ls-files', '--others', '--exclude-standard', '-z', '--') + $pathspecs)).Out
    if ($taskOriginalHead) {
        $candidateText += (Invoke-TaskGit -GitArgs (@('diff', '--name-only', '--no-renames', '-z', $taskOriginalHead, '--') + $pathspecs)).Out
    }
    else {
        $candidateText += (Invoke-TaskGit -GitArgs (@('ls-files', '--cached', '-z', '--') + $pathspecs)).Out
    }
    $candidates = @($candidateText.Split([char]0) | Where-Object { $_.Length -gt 0 } | Select-Object -Unique)
    if ($candidates.Count -gt 0) {
        $candidateFile = Join-Path $taskTempDirectory 'candidates'
        Write-TaskPathspecFile $candidateFile $candidates
        $null = Invoke-TaskGit -GitArgs @('add', '-A', "--pathspec-from-file=$candidateFile", '--pathspec-file-nul') -IndexFile $taskTempIndex
    }
    $taskPathsText = (Invoke-TaskGit -GitArgs @('diff', '--cached', '--name-only', '--no-renames', '-z') -IndexFile $taskTempIndex).Out
    $taskPaths = @($taskPathsText.Split([char]0) | Where-Object { $_.Length -gt 0 })

    Write-Host "`nEdMoonlight NextGen -> $Remote / $taskBranch"
    Write-Host "目录：$taskRoot"
    Write-Host "包含测试：$([bool]$IncludeTests)；截图：$([bool]$IncludeScreenshots)；移植参考：$([bool]$IncludeReferences)"
    Write-Host "选中 $($taskPaths.Count) 个变更文件（A 新增 / M 修改 / D 删除）："
    if ($taskPaths.Count -gt 0) {
        $null = Invoke-TaskGit -GitArgs @('diff', '--cached', '--name-status', '--no-renames') -IndexFile $taskTempIndex -ShowOutput
        $null = Invoke-TaskGit -GitArgs @('diff', '--cached', '--stat') -IndexFile $taskTempIndex -ShowOutput
    }
    Write-Host '排除只影响本次新提交；已在历史中的文件及历史提交仍会随分支推送。'
    if ($Preview) {
        Write-Host '预览完成：没有修改工作文件、真实暂存区、提交或远程配置。'
    }
    else {
        # Resolve the destination before making a commit. Never silently replace an existing remote.
        $taskAddRemote = $false
        if (-not $NoPush) {
            $remoteResult = Invoke-TaskGit -GitArgs @('remote', 'get-url', '--push', '--all', $Remote) -AllowFailure
            $remoteUrls = @($remoteResult.Out -split '\r?\n' | Where-Object { $_ })
            if ($remoteResult.ExitCode -ne 0) {
                if (-not $RepositoryUrl -and -not $Yes) {
                    $RepositoryUrl = Read-Host '首次使用：输入 GitHub 仓库地址（HTTPS 或 SSH）'
                }
                if ([string]::IsNullOrWhiteSpace($RepositoryUrl)) {
                    throw '尚未配置远程仓库。请使用 -RepositoryUrl https://github.com/用户名/仓库.git。'
                }
                if ($RepositoryUrl.StartsWith('-') -or $RepositoryUrl -match '[\r\n]') { throw '无效仓库地址。' }
                $taskAddRemote = $true
                $taskDestination = $RepositoryUrl
            }
            else {
                if ($remoteUrls.Count -ne 1) { throw '该 remote 配置了多个推送地址，请先整理为一个地址。' }
                $taskDestination = $remoteUrls[0]
                if ($RepositoryUrl -and $RepositoryUrl -ne $taskDestination) {
                    throw "已有远程地址 $taskDestination；脚本不会自动更换。请先检查 git remote -v。"
                }
            }
            Write-Host "推送目标：$taskDestination (refs/heads/$taskBranch)"
        }

        if ($taskPaths.Count -gt 0) {
            if ([string]::IsNullOrWhiteSpace($Message)) {
                if (-not $Yes) { $Message = Read-Host '输入提交说明（回车使用时间戳）' }
                if ([string]::IsNullOrWhiteSpace($Message)) {
                    $Message = 'Update EdMoonlight NextGen ' + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')
                }
            }
            Write-Host "提交说明：$Message"
        }
        if (-not $Yes -and -not (Read-TaskChoice $(if ($NoPush) { '按以上清单创建本地提交？' } else { '按以上清单提交并推送？' }))) {
            Write-Host '已取消，真实暂存区和提交未改变。'
        }
        else {
            Assert-TaskNoOperation
            Assert-TaskIndexClean
            $currentHead = Invoke-TaskGit -GitArgs @('rev-parse', '--verify', 'HEAD') -AllowFailure
            $currentHeadText = $null
            if ($currentHead.ExitCode -eq 0) { $currentHeadText = $currentHead.Out.Trim() }
            $currentBranch = (Invoke-TaskGit -GitArgs @('symbolic-ref', '--quiet', '--short', 'HEAD')).Out.Trim()
            if ($currentHeadText -ne $taskOriginalHead -or $currentBranch -ne $taskBranch) {
                throw '预览后分支或 HEAD 已发生变化，请重新运行。'
            }
            if ($taskPaths.Count -gt 0) {
                # Literal NUL pathspecs support Unicode, whitespace and names containing glob characters.
                $pathspecFile = Join-Path $taskTempDirectory 'paths'
                Write-TaskPathspecFile $pathspecFile $taskPaths
                $taskStagedByScript = $true
                $null = Invoke-TaskGit -GitArgs @('add', '-A', "--pathspec-from-file=$pathspecFile", '--pathspec-file-nul')
                $expectedTree = (Invoke-TaskGit -GitArgs @('write-tree') -IndexFile $taskTempIndex).Out.Trim()
                $actualTree = (Invoke-TaskGit -GitArgs @('write-tree')).Out.Trim()
                if ($expectedTree -ne $actualTree) { throw '预览后文件发生变化，请检查暂存内容后重新提交。' }
                $messageFile = Join-Path $taskTempDirectory 'message'
                [IO.File]::WriteAllText($messageFile, $Message + "`n", $taskUtf8)
                $null = Invoke-TaskGit -GitArgs @('commit', '--file', $messageFile) -LiveOutput
                $taskCommitted = $true
                Write-Host '本地提交完成。'
            }
            else { Write-Host '没有新的选中改动。' }

            if (-not $NoPush) {
                if ($taskAddRemote) {
                    $null = Invoke-TaskGit -GitArgs @('remote', 'add', $Remote, $RepositoryUrl)
                }
                $hasCommit = Invoke-TaskGit -GitArgs @('rev-parse', '--verify', 'HEAD') -AllowFailure
                if ($hasCommit.ExitCode -ne 0) { throw '分支还没有提交，无法推送。' }
                Write-Host '正在推送当前分支（包括之前未推送的提交）...'
                $push = Invoke-TaskGit -GitArgs @('push', '--no-follow-tags', '--recurse-submodules=no', '--set-upstream', $Remote, "refs/heads/${taskBranch}:refs/heads/$taskBranch") -AllowFailure -LiveOutput
                if ($push.ExitCode -ne 0) {
                    throw "推送失败，本地提交已保留。解决登录/网络/远程分支冲突后，可用同样参数重跑脚本；没有新改动时也会重试推送。脚本不会自动 pull 或强推。"
                }
                Write-Host '推送完成。'
            }
        }
    }
}
catch {
    $taskExitCode = 1
    Write-Host "`n失败：$($_.Exception.Message)" -ForegroundColor Red
    if ($taskStagedByScript -and -not $taskCommitted) {
        Write-Host '提交未完成，已暂存的选中文件保留，工作文件未删除。请用 git diff --cached 检查。'
    }
}
finally {
    if ($taskTempDirectory -and [IO.Directory]::Exists($taskTempDirectory)) {
        # This is the unique directory created above, never a caller-supplied path.
        [IO.Directory]::Delete($taskTempDirectory, $true)
    }
}
exit $taskExitCode
