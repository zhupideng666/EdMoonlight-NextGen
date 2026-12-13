# NextGen 部署补充规则

2026-11-20 的 `BuiltinHuds` 崩溃由运行期间覆盖模组 jar 引起：旧进程保留 ZIP 目录偏移，读取新文件时抛出 `ZipFile invalid LOC header (bad signature)`。不要修改 HUD 渲染代码来掩盖此异常。

- 构建完成后使用项目根目录的 `deploy.ps1` 部署，替代手工 `Copy-Item -Force` 覆盖实例 jar。
- 脚本检查目标实例进程，校验暂存 jar 的所有条目，原子替换并保留带时间戳的备份，最后检查 SHA-256。
- 目标实例运行时不得原地覆盖 jar，也不得绕过进程检查；可以继续修改源码、构建和检查产物，部署须等游戏正常退出。
- 不要强制关闭用户正在运行的游戏；如果游戏仍在运行，保留构建产物并如实说明尚未部署。

在 Java 25 环境中执行：

```powershell
python test-scripts/check-mode-naming.py
.\gradlew.bat compileClientJava jar --no-daemon
.\deploy.ps1
```

## 模式命名

- 模块下拉框（`ListValue`）的选择器和模式名统一遵循 `docs/MODE-NAMING.md`；
  规范名与旧名迁移表在 `wtf.moonlight.module.values.ModeNames`。
- 新增模式先查 `ModeNames`，再跑 `python test-scripts/check-mode-naming.py`，0 问题再构建。
- 旧名字只允许写在 `ModeNames` 的迁移表里；配置和脚本靠这张表继续兼容。

## 设置分组
- 设置项多的模块（`InvManager`、`ChestStealer` 已统一）用 `LabelValue(title, true)` 声明分组，ClickGUI 会渲染成可折叠卡片；声明顺序就是卡片顺序和卡片内顺序，分组只影响显示。
- 分组标题不算设置项，不参与配置保存；设置的可见性只写真实功能依赖（例如数量滑块依赖对应开关），不要再加一个 `Page` 下拉做分页。
- 设置项改名同样在 `ModeNames.selector` 里登记旧键，旧配置继续读回新设置。
- 每个设置在构造时记下默认值，ClickGUI 右键设置行据此还原；新增 `Value` 类型要覆盖 `isDefault()` / `reset()`，否则不能还原。
