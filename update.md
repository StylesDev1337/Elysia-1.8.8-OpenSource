# Elysia b1.4.1

## 新增

- 自研配置系统 / ClickGui / HUD 编辑界面，移除 OneConfig 依赖
- HUD 模块新增 `Theme Mode`（Dark / Light），所有 HUD 与 ClickGui 支持动态切换与模糊
- 主背包药水投掷支持（AutoPot 借用空快捷栏槽位，不顶掉武器）
- 新建 `Elysia-Legacy-1.8.8` 手机版分支，剥离 NanoVG / LWJGL3，改用 GL11 + SDF 着色器渲染

## 优化

- `EventManager` 改用 `MethodHandle` 分发，热路径注入点加 `hasListeners` 前置判断
- `BlurRenderer` 改为每帧一次全屏快照 + 单次模糊链，各面板只画轻量遮罩 quad
- `TargetHudUtil` 皮肤图像缓存；`ArraylistHud` 排序脏标记与数组复用；`ModuleHud` 每帧只测一次尺寸
- `ShaderUtils` 缓存 uniform location；`BlurRenderer` 移除正式路径的 `glGetError` 同步探针
- CustomMainMenu / GuiAccounts / ModernMultiplayer 统一毛玻璃风格，去掉描边改用投影，背景改透

## 修复

- **TPAura**：修复 A* 寻路首轮中止导致的寻路失败与吞攻击包；落点改为目标侧方安全距离，发包预算与毫秒级节流
- **AutoPot**：修复主背包药水因服务端 `canCraft` 事务冲突导致的武器被顶掉 / 只切槽扔不出药水
- **KillEffect**：音效播放对齐 OpenXylitol，音量 1.0
- **AutoTool**：Smart 模式下不再误切剪刀
- **InvManager**：唯一最佳装备判定，不再残留重复盔甲与剑
- **GuiIngame**：修复聊天栏消失与 Legacy 血条乱码、字体过大
