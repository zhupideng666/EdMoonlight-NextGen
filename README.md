# EdMoonlight NextGen

**全AI作品。**

**base on moonlightv2**

**据不完全统计，这个客户端打滑了：**

- EdNaven
- Liquidbounce
- Moonlight new
- NightX
- OpenB4
- OpenMyau
- OpenNilore
- OpenRise
- OpenZen
- OpenSlinky
- Sigma-CN
- Southside
- Southside NextGen
- Southside NextGen Reborn
- Superbounce
- Moonlight
- Moonlightv2

## 如何使用

### 环境要求

- **Java 25**（项目已声明 Java 25 toolchain）
- 推荐 IntelliJ IDEA（Fabric Loom 构建）

### 构建

PowerShell：

```powershell
$env:JAVA_HOME = 'D:\01-DevTools\Java\jdk-25\jdk-25.0.3+9'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat compileClientJava jar --no-daemon
```

产物：`build/libs/edmoonlight-1.0.0.jar`

### 部署到游戏实例

先确保游戏已正常退出，再运行：

```powershell
.\deploy.ps1
```

脚本会检查游戏进程、校验 jar 条目、保留带时间戳的备份并原子替换，最后校验 SHA-256。

> ⚠️ 游戏运行期间不要用 `Copy-Item -Force` 原地覆盖 jar，否则会触发 `ZipFile invalid LOC header` 崩溃。

### 开发运行

```powershell
.\gradlew.bat runClient --no-daemon
```

生产验证建议使用 `F:\moonlight\versions\EdMoonlight nextgen\` 实例（含用户配置和外部 Fabric 模组）。

## License

[CC0 1.0 Universal](LICENSE)
