# NextGen 部署补充规则

2026-11-20 的 `BuiltinHuds` 崩溃由运行期间覆盖模组 jar 引起：旧进程保留 ZIP 目录偏移，读取新文件时抛出 `ZipFile invalid LOC header (bad signature)`。不要修改 HUD 渲染代码来掩盖此异常。

- 构建完成后使用项目根目录的 `deploy.ps1` 部署，替代手工 `Copy-Item -Force` 覆盖实例 jar。
- 脚本检查目标实例进程，校验暂存 jar 的所有条目，原子替换并保留带时间戳的备份，最后检查 SHA-256。
- 目标实例运行时不得原地覆盖 jar，也不得绕过进程检查；可以继续修改源码、构建和检查产物，部署须等游戏正常退出。
- 不要强制关闭用户正在运行的游戏；如果游戏仍在运行，保留构建产物并如实说明尚未部署。

在 Java 25 环境中执行：

```powershell
.\gradlew.bat compileClientJava jar --no-daemon
.\deploy.ps1
```
