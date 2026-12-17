# Elysia 0.1.7

## 新增

- **配置预设系统**：新增 `.config load <fileName>`、`.config save`、`.config list`、`.config open` 指令（默认前缀 `.`，别名 `cfg`）。
  - `load` 读取 `Elysia/` 下的其它 JSON 配置（与 `modules.json` 同格式，可省略 `.json`，兼容旧版单模块文件）；只覆盖文件里出现的模块。
  - 加载预设后，自动保存、关服保存、设置界面保存和 `.config save` 都只写入当前加载的预设文件，不修改 `modules.json` 与 `hud.json`。
  - `.config list` 列出可加载的预设文件（自动排除 `modules.json`、`hud.json`、`account.json` 等系统文件）。
  - `.config open` 直接打开 `Elysia/` 配置文件夹。
  - `.config load modules.json` 切回主配置并恢复正常保存。
- 支持由 **Elysia Launcher** 通过 `--username` / `--uuid` / `--accessToken` 传入正版会话；`Start.java` 只在参数缺失时补默认值，不再用 `--accessToken 0` 覆盖启动器传入的会话。
- 启动器启动时可通过 `-Delysia.skipAccountRestore=true` 跳过旧的 `Elysia/account.json` 自动恢复。

## 优化

- **ThrowableAura 弹道求解重做**：
  - 目标未来 80 tick 的移动轨迹一次预测、全部 pitch 候选共用；
  - 弹道模拟改用原始类型变量直接计算，不再每个候选 new `FallingPlayer` / `MovingPlayer`；
  - pitch 搜索改为 4° 粗扫 + 逐级细化（4° → 1° → 0.25° → 0.0625° → 0.0156°），最坏评估次数从约 170 次降到约 77 次；
  - 多个可命中 pitch 中按“到目标碰撞箱中心的距离”选最居中的解，命中更稳、不再擦边；
  - 投掷物槽位优先从当前手持槽位查找，减少切槽包；`getTarget` 改为单次循环，去掉 stream 与重复距离计算。
- 删除 `dev.elysia.client.nvg` 下与 OneConfig 同名的旧渲染副本（字体/平台/universal/utils 等），统一到 `cc.polyfrost.oneconfig.*` 一套实现；CJK 回退字体逻辑已合并进统一字体加载器。

## 修复

- 修复通过启动器进入世界后 `NameTag` 渲染导致的 `IllegalAccessError` 崩溃：去掉对 JavaFX 内部包 `com.sun.javafx.geom.Vec2f` 的依赖，改用 `RenderUtil.ScreenPos`（`x`/`y` 两个 float）。
- 修复读取配置时 HUD 节点被写回模块 section、进而污染 `modules.json` 的问题。
- 修复旧版 `Start.java` 重复传入 `--accessToken` 时默认值覆盖启动器会话的问题。
- 配置读写统一走 `Elysia/modules.json` + `Elysia/hud.json`，写入均为原子写，损坏的 JSON 不再影响启动。

(0.15 , 0.16 两个版本仅是边角料更新，所以不再Release。)
