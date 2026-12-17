# Elysia 1.8.8

Minecraft 1.8.8 客户端源码（含反编译并修补过的 Minecraft / OptiFine / OneConfig）。

<<<<<<< HEAD
=======
## 使用方法

1. 下载第一个 Release 发布的 JSON 文件
2. 将任意版本的 jar 改名为 `Elysia.jar`
3. 创建文件夹 `Elysia`，将这两个文件放入其中
4. 把 `Elysia` 文件夹放到游戏目录的 `versions` 文件夹下，即可启动

>>>>>>> de49ac70f331a0f8142aa307fed195ac7b8f3800
## 目录结构

| 路径 | 说明 |
| --- | --- |
| `src/dev/elysia/client/` | Elysia 客户端本体：`module`（模块）、`hud`、`gui`、`config`、`event`、`music`、`command` 等 |
| `src/cc/polyfrost/oneconfig/` | 内置 OneConfig：配置框架、设置界面、渲染器与通用工具 |
| `src/net/minecraft/` | 反编译的 Minecraft 源码（带 Elysia / OneConfig 注入点） |
| `src/optifine/`、`src/shadersmod/` | OptiFine 与 ShadersMod 源码 |
| `src/org/lwjgl/opengl/GL.java` | LWJGL 2 → NanoVG(LWJGL 3) 的 GL 函数桥 |
| `resources/` | 字体、图标、SVG 等资源（类路径根） |
| `librarins/` | 编译/运行依赖 jar（沿用原目录名；Gradle 会收集其中所有 `*.jar`） |
| `jars/` | 游戏运行目录（启动参数里的工作目录），运行时配置、存档、日志都在这里 |
| `build/`、`.gradle/` | Gradle 构建产物（可随时重建） |

## 渲染层约定

- Elysia 自己的 NanoVG 绘制入口在 `dev.elysia.client.nvg`：
  `NanoVGQueue`（延迟提交 + 每帧 flush）、`Lwjgl3Natives`、`RenderUtil`、`BlurRenderer`、`ShaderUtils`。
- OneConfig 的渲染器（`cc.polyfrost.oneconfig.renderer` / `platform` / `internal.renderer` /
  `libs.universal` / `utils`）是唯一的一套，NanoVG 上下文、字体、平台、工具类都复用这里。
  原先 `dev.elysia.client.nvg` 下与 OneConfig 同名的旧副本（字体、平台、universal、utils 等）
  已合并删除，不要再复制回来。

## 配置文件

配置统一放在游戏运行目录的 `Elysia/` 下：

- `modules.json`：所有模块设置（`_global` 里放命令前缀等全局项）；
- `hud.json`：HUD 位置/缩放/显示，不随预设文件加载而改变。

在游戏聊天栏输入（默认前缀 `.`）：

| 指令 | 作用 |
| --- | --- |
| `.config load <fileName>` | 读取并应用 `Elysia/` 下的另一个 JSON 配置（与 `modules.json` 同格式，可省略 `.json`）；只覆盖文件里出现的模块。加载本身不写任何文件，**之后该文件成为保存目标**（自动保存 / 关服保存 / `.config save` 都只写进它，不写 `modules.json`） |
| `.config save` | 立即保存当前配置到当前保存目标：已加载预设时写该预设文件，否则写 `modules.json` |
| `.config list` | 列出 `Elysia/` 下可加载的预设配置（`*.json`，排除 `modules.json` / `hud.json` / `account.json` 等系统文件） |
| `.config open` | 打开配置文件夹 `Elysia/` |

也兼容旧版单模块文件（顶层直接是设置项，如 `killaura.json`）：文件名能对上模块名时会整份应用到该模块。
把别人的 `modules.json` 改个名放进来即可当作预设使用。

加载预设后，`modules.json` 与 `hud.json` 保持原样，定时保存、关服保存、设置界面保存等模块保存全部改写到
**当前加载的预设文件**（预设文件里的模块段会包含 HUD 设置；加载时若预设段里没有 HUD 则继续用 `hud.json`）。
想切回主配置、让保存重新写 `modules.json`，执行 `.config load modules.json` 即可。
保存目标只在本次运行内生效，重启游戏后仍以 `modules.json` 为主配置。

## 发布 Release

根目录提供了一键发布脚本（PowerShell + Git + GitHub REST API，不需要 gh CLI）：

```bat
set GITHUB_TOKEN=ghp_你的Token
release.bat
```

脚本会依次：

1. 从 `build.gradle` 读取版本号并校验 `ElysiaClient.VERSION` 一致；
2. 执行 `gradlew jar` 并选取 `build/libs` 里**最新的 `Elysia*.jar`** 作为唯一 Asset；
3. 读取根目录 `update.md` 作为 Release 正文；
4. 提交工作区里的所有改动（`git add -A`，默认；`-NoCommit` 要求工作区干净）；
5. 推送当前分支、创建并推送 **tag = 版本号**（如 `0.1.7`）；
6. 创建 GitHub Release，标题为 `v<版本号> dev released`，上传 JAR。

Token 也可以直接通过 `-Token` 参数传入，或使用 `GH_TOKEN` 环境变量；classic token 需要 `repo` 权限，fine-grained token 需要 Contents 读写权限。

```powershell
.\release.ps1 -DryRun              # 只做本地检查和展示 update.md/即将发布的 jar，不提交/不调 API
.\release.ps1 -SkipBuild           # 不重新构建，直接用 build/libs 下最新的 jar
.\release.ps1 -NoCommit            # 有未提交改动时直接报错，不自动提交
```

如果 GitHub 上已经存在同 tag 的 Release，脚本会报错退出，请先升级 `build.gradle` 的版本号。

## 构建 / 运行

```bat
gradlew.bat compileJava
gradlew.bat run
```

- 源码以 Java 8 字节码为目标，用 JDK 21 编译（带 Lombok 注解处理）。
- `run` 任务的工作目录是 `jars/`，运行时的 `Elysia/`、`OneConfig/` 等相对路径都落在这里。
- IntelliJ 运行配置与 `run` 等价（主类 `Start`，工作目录 `jars/`）。
