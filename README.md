# Elysia Launcher

用 JavaFX 21 写的 Elysia（Minecraft 1.8.8）桌面启动器：**启动游戏、检测/自动更新、Microsoft 账号管理**。

## 直接运行（Windows）

Release 提供自包含压缩包 `ElysiaLauncher-<版本>-windows-x64.zip`（内置 Java 21 运行时与 JavaFX）：
解压后双击 `ElysiaLauncher\ElysiaLauncher.exe` 即可运行，不需要另装 JDK。

从源码打包同样的版本：

```powershell
powershell -ExecutionPolicy Bypass -File .\package-release.ps1
```

会生成 `build\ElysiaLauncher-<版本>-windows-x64.zip`（使用 JDK 自带的 `jpackage --type app-image`，
无需 WiX；`-SkipBuild` 可跳过 `gradlew installDist`）。

![首页](docs/screenshots/home.png)
![账号管理](docs/screenshots/accounts.png)
![设置](docs/screenshots/settings.png)

## 功能

### 启动游戏
- 按设置组装 `java` 命令：`-Xmx`、JVM 参数、游戏参数、账号会话参数；
- 工作目录固定为「游戏运行目录」（相当于原客户端的 `jars/`），标准输出写入
  `%APPDATA%\ElysiaLauncher\logs\game-时间.log`；
- 启动前如当前账号的 Minecraft token 已过期，会先用 refresh token 自动刷新；
- 未登录账号时以离线参数（`--accessToken 0`）启动。

### 检测 / 自动更新
- 默认更新源是 GitHub 仓库 `StylesDev1337/Elysia-1.8.8-OpenSource` 的 Releases：
  读取 `releases` API，跳过 draft / prerelease / 非数字 tag，优先取附件 `Elysia.jar`，
  使用 GitHub 提供的 `sha256` digest；
- 也支持任意 **manifest.json**（HTTP(S) URL 或本地文件），格式见
  [update/manifest.example.json](update/manifest.example.json)；
- 下载到临时文件 → 校验大小与 SHA-256 → 原子替换到
  `%APPDATA%\ElysiaLauncher\game\Elysia.jar`，并写入 `game/installed.json`；
- 「启动时自动检查更新」「检测到新版本时自动下载并安装」均可在设置里开关；
- 本地开发构建（`build/libs/Elysia*.jar`）只会被直接引用，不会被覆盖；版本号从文件名读取
  （如 `Elysia0.1.1.jar` → `0.1.1`）。如果它比远端版本旧，更新会下载到托管目录并切换过去。

### 账号管理
- 添加 Microsoft 账号：设备码登录（`login.live.com`，客户端 ID `00000000402b5328`），
  流程为 Microsoft OAuth → Xbox Live → XSTS → Minecraft services → 游戏所有权检查 → 档案；
- 账号列表：切换当前账号、手动刷新会话、删除账号、显示 token 有效期；
- 会话数据保存在 `%APPDATA%\ElysiaLauncher\accounts.json`（仅本机；设备码登录不会接触密码）。

## 运行

需要 JDK 21（首次构建需要联网下载 JavaFX 21.0.2 与 Gson 依赖）。

```bat
cd D:\ModDeveloper\ElysiaLauncher
gradlew.bat run
```

首次启动会自动查找：

- 游戏运行目录：`..\Elysia-1.8.8\jars`（存在 `versions/` 时）；
- 游戏 JAR：`..\Elysia-1.8.8\build\libs\` 下最新的 `Elysia*.jar`；
- Java：启动器当前的 JDK。

找不到就会使用 `%APPDATA%\ElysiaLauncher\game` 与其中的托管 JAR。以上路径都能在「设置」里改。

打包成可分发目录：

```bat
gradlew.bat installDist
build\install\ElysiaLauncher\bin\ElysiaLauncher.bat
```

运行测试：

```bat
gradlew.bat test
```

## 更新源说明

设置里的「更新源」支持三种写法：

| 写法 | 说明 |
| --- | --- |
| `owner/repo` | GitHub 仓库。取最新正式 Release 的 `Elysia.jar`；`owner/repo` 也可写成 `https://github.com/owner/repo` |
| `https://.../manifest.json` | 远程更新清单（`url` 可相对清单地址） |
| `D:\...\manifest.json` 或 `file:` URL | 本地更新清单（`url` 可相对清单所在目录） |

manifest 字段：

```json
{
  "version": "0.2.0",
  "url": "https://example.com/elysia/Elysia-0.2.0.jar",
  "sha256": "64 位十六进制 SHA-256，可省略但不建议",
  "size": 127084673,
  "notes": "更新日志（Markdown 会原样显示在首页，`**` 等符号会被去掉）"
}
```

托管安装文件位置：`%APPDATA%\ElysiaLauncher\game\Elysia.jar`，
版本/哈希/日志在 `game/installed.json`。

## 和游戏端的会话衔接（重要）

启动器给游戏传的是标准 Minecraft 参数：

```
--username <name> --uuid <uuid> --accessToken <mcAccessToken> --userType mojang
```

并附带 `-Delysia.skipAccountRestore=true`。

Elysia 游戏仓库里已经做了两处小改动来配合：

- `src/Start.java`：默认参数只在命令行里**没有**对应项时才补，避免原先的 `--accessToken 0` 盖掉启动器传入的正版会话；
- `src/dev/elysia/client/account/MicrosoftLoginManager.java`：`restoreSession()` 看到上述系统属性时直接跳过，不再用旧的 `Elysia/account.json` 刷新并覆盖启动器选择的账号。

注意：**早于这些改动的旧 JAR（例如仓库里 0.1.1 的旧 Release）没有这个衔接**，仍然可以启动，但可能使用离线会话。发布新版本时请用包含上述改动的构建；本机的 `build/libs/Elysia0.1.7.jar` 已重新构建过（启动器配置也已指向它）。

## 常见问题

### 检测更新连不上 GitHub（PKIX path building failed / SSLHandshakeException）

典型原因是机器上装了 **Steam++ / Watt Toolkit** 之类的加速器：它把 `github.com`、`api.github.com` 写进 hosts 指向 `127.0.0.1` 的本地反代，并用自己的 CA 证书。JDK 默认只信任 `cacerts`，不信任 Windows 证书存储，于是 TLS 握手失败。

启动器在启动时会执行 `Tls.installSystemTrust()`：把 JDK 默认信任库与 Windows 根证书存储（`Windows-ROOT`）合并为同一个信任管理器，再做正常的证书链与主机名校验。这样加速器开着也能检测更新 / 下载 Release。如果仍失败，更新状态卡片会直接显示具体错误信息（不再只显示「检查更新失败」）。

### 通过启动器进入世界后崩溃（IllegalAccessError: com.sun.javafx.geom.Vec2f）

这是 Java 21 模块系统不导出 JavaFX 内部包 `com.sun.javafx.geom` 导致的；在 IDE 里可能恰好带了 `--add-exports` 所以没暴露。游戏源码已去掉这处内部 API 依赖：`RenderUtil.entityScreenPos` 改为返回自己的 `RenderUtil.ScreenPos`（`x`/`y` 两个 float），`NameTag` 与 `ThrowableAura` 同步更新，不再引用任何 `com.sun.javafx.*`。使用包含该修复的 `Elysia0.1.7.jar` 即可。

## 数据文件

默认数据目录 `%APPDATA%\ElysiaLauncher`（可用 `-Delysia.launcher.home=...` 覆盖）：

```
config.json            启动器设置（游戏目录、JAR、Java、内存、更新源……）
accounts.json          Microsoft 账号与令牌（敏感！不要提交/分享）
game/Elysia.jar        启动器下载安装的客户端
game/installed.json    已安装版本、SHA-256、更新日志、来源
cache/skins/           账号头像缓存
logs/game-*.log        每次启动游戏的标准输出
```

`config.json` 里的 `gameDir`、`gameJar`、`javaPath` 是绝对路径。

## 目录结构

```
src/main/java/dev/elysia/launcher/
  LauncherApp.java             JavaFX 入口
  core/                        AppPaths、LauncherConfig/ConfigStore、InstalledState、
                               GameLauncher、LauncherState、Version
  auth/                        Account、AccountStore、MicrosoftAuth
  update/                      ReleaseInfo、UpdateChecker、UpdateInstaller
  ui/                          MainWindow、HomeView、AccountsView、SettingsView、
                               LoginDialog、Avatars、Icons、Ui
src/main/resources/dev/elysia/launcher/ui/style.css
src/test/java/                 Version / 参数拆分 / manifest 更新 / 伪造游戏 JAR 启动测试
docs/screenshots/              README 用的界面截图
update/manifest.example.json   更新清单示例
```

## 开发调试

- `gradlew.bat run` 会读取/写入 `%APPDATA%\ElysiaLauncher`；临时目录用
  `-Delysia.launcher.home=D:\some\dir`。
- 截图模式（开发用）：`gradlew.bat -Delysia.launcher.home=... -Delysia.launcher.page=accounts -Delysia.launcher.screenshot=out.png run`，
  页面可为 `home` / `accounts` / `settings`；渲染完成后保存窗口截图并退出。可加
  `-Delysia.launcher.screenshot.delay=9000` 延长等待（例如等 GitHub 更新检测完成后再截图）。
- 修改 `src/Start.java` 后需要重新 `gradlew.bat jar`（在 Elysia 仓库根目录），启动器默认会自动选到最新的 `build/libs/Elysia*.jar`。
