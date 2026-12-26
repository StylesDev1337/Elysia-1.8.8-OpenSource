package dev.elysia.client.module.impl.render;

import dev.elysia.client.config.option.HudOption;
import dev.elysia.client.gui.hud.impl.TargetHudElement;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Switch;

/**
 * TargetHUD 设置模块（模块即 OneConfig.Config）。
 *
 * <p>绘制已迁移到 {@link TargetHudElement}（继承 OneConfig 的 Hud），
 * 通过这里的 {@link #hud} 选项注册：位置 / 缩放 / 锁定 / Show in Chat·GUIs·Debug
 * 由 OneConfig 生成并持久化，"Edit HUD" 界面可直接拖动缩放。
 * 默认缩放 0.8，即整体比原来小 20%。
 */
public final class TargetHud extends Module {

    public static final TargetHud INSTANCE = new TargetHud();

    /** 选项顺序必须与 TargetHudElement.Mode 枚举顺序一致。 */
    public final Dropdown mode = new Dropdown("Mode", "Glass",
            "Vanilla", "Retro", "ModernVanilla", "Southside", "Glass", "Exhi", "Myau");
    public final Switch multipleTargets = new Switch("Multiple Targets", "", false);
    /** 毛玻璃背景：对卡片区域做高斯模糊（FBO 不可用时自动回退纯色）。 */
    public final Switch blur = new Switch("Blur Background", "毛玻璃模糊背景", true);

    /**
     * HUD 对象（继承 OneConfig 的 Hud）。必须声明在 initialize() 之前，
     * 这样 OneConfig 才能扫描到它并注册进 HudCore。
     */
    public final HudOption hud = new HudOption("Target HUD", new TargetHudElement(this));

    private TargetHud() {
        super("TargetHUD", Category.RENDER);
        initialize();
    }

    @Override
    public String getSuffix() {
        return mode.getSelected().toString();
    }
}
