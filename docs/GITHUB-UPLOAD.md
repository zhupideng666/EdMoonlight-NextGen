# 快速提交 NextGen 到 GitHub

在 NextGen 工程根目录双击 `github-upload.cmd`。脚本会依次询问是否包含测试、截图/录屏和移植参考资料，列出待提交文件，再询问提交说明并确认提交、推送。三类文件默认都不包含。

第一次使用时输入你自己的 GitHub 仓库地址，例如 `https://github.com/你的用户名/仓库名.git`。请提前在 GitHub 建好仓库；首次上传建议使用空仓库，不勾选初始化 README、License 或 .gitignore。脚本沿用本机 Git 的登录方式，GitHub 登录窗口出现时正常登录即可。

## 命令行用法

以下命令均在 `EdMoonlight nextgen` 目录执行。Windows PowerShell 5.1 和 PowerShell 7 均可用；需要已安装 Git。

只预览，不提示输入，不提交、不推送：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\github-upload.ps1 -Preview
```

首次上传，明确设置仓库地址并跳过交互：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\github-upload.ps1 -RepositoryUrl 'https://github.com/你的用户名/仓库名.git' -Message '更新 NextGen' -Yes
```

之后快速提交并推送，默认排除测试、截图和参考资料：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\github-upload.ps1 -Message '修复 HUD 显示' -Yes
```

按需选入或临时排除：

```powershell
# 本次包含测试；仍然排除截图和移植参考
.\github-upload.ps1 -IncludeTests -Message '修复并更新测试' -Yes

# 先预览包含截图的清单
.\github-upload.ps1 -Preview -IncludeScreenshots

# 本次额外排除文档和某个文件，只创建本地提交
.\github-upload.ps1 -Exclude 'docs/**', 'src/client/java/example/LocalProbe.java' -NoPush -Message '更新客户端' -Yes
```

若系统阻止直接执行 `.ps1`，使用前面的 `powershell.exe -ExecutionPolicy Bypass -File ...` 写法，或双击 `.cmd`。

| 参数 | 作用 |
| --- | --- |
| `-Preview` | 预览按当前工作文件生成的提交清单；可与其他筛选参数组合 |
| `-Message '说明'` | 提交说明；留空时交互输入，或使用时间戳 |
| `-Yes` | 不提问，按参数及默认筛选直接执行 |
| `-IncludeTests` | 包含 `test-scripts/`、`core/test/` 等配置中的测试路径 |
| `-IncludeScreenshots` | 包含截图/录屏目录与根目录的图片、视频 |
| `-IncludeReferences` | 包含 `port/` 和 `_port/` |
| `-Exclude '目录/**', '文件'` | 本次额外排除的仓库根相对 Git glob，可指定多项 |
| `-NoPush` | 只创建本地提交，无需配置远程仓库 |
| `-RepositoryUrl '地址'` | 未配置 remote 时添加地址；不会覆盖已有地址 |
| `-Remote 'origin'` | 远程名称，默认 `origin`；推送当前分支到远程同名分支 |
| `-ConfigFile '路径'` | 使用另一份筛选 JSON 配置 |

## 调整默认筛选

编辑根目录的 `github-upload.config.json`。`alwaysExclude` 始终排除，其余三组分别由对应的 `-Include...` 参数控制。规则使用 `/` 和仓库根相对 Git glob，例如 `docs/screenshots/**`。`**` 表示多层目录；末尾目录请写成 `/**`。不支持 `.gitignore` 的 `!` 反选语法。

默认排除构建产物、Gradle/IDE 缓存、`_tmp*` 临时目录、开发运行目录、日志、崩溃报告、性能录制及备份。模组 `resources` 内的纹理、图片、音频，以及 `gradle-wrapper.jar` 都会保留。其他位置的截图可以补充到 `screenshots` 配置组。

新增的 `.gitignore` 规则用于让本地产物不进入 Git 候选列表。`-Include...` 不会强制添加已被 `.gitignore` 忽略的文件；配置中的 `alwaysExclude` 也始终生效。

## 提交和失败处理

- 筛选同时作用于已跟踪文件和新文件。排除只是跳过本次改动；不会删除远程已有文件，也不会清理历史。首次推送和后续推送都会包含该分支之前尚未推送的提交。
- 测试代码已经有一部分在仓库历史中，并且客户端会引用测试入口。若功能改动依赖新的测试类或方法，需要一起选入，确保提交后的代码能够构建；脚本不会自动编译或重写源码。
- 文件移动按“旧路径删除、新路径新增”筛选。若两端分属不同类别，可能只选中一端，请检查预览清单。
- 预览使用临时暂存区，已有暂存内容不会混入预览。实际提交要求真实暂存区为空；如果已有暂存，请先自行处理，脚本不会清空它。
- 提交前会比较预览与实际暂存的 Git 树；若预览后文件又发生变化，会停止。提交失败时保留暂存和工作文件，可用 `git diff --cached` 检查。
- 推送失败时保留本地提交。解决登录、网络或远程分支冲突后，使用同样的命令重跑；即使没有新改动也会重试推送。脚本不会自动合并、强推或重置分支。
- 如果 Git 提示缺少身份，先配置 `git config user.name '你的名字'` 和 `git config user.email '你的邮箱'`。
- 脚本只操作自身所在的 NextGen 仓库，不构建、不部署模组，也不会操作游戏实例或父目录中的旧客户端。
