package dev.elysia.client.gui.hud;

import dev.elysia.client.module.Module;
import dev.elysia.client.nvg.NanoVGQueue;
import net.minecraft.client.Minecraft;
import org.lwjgl.nanovg.NanoVG;

/**
 * Elysia 的 OneConfig HUD 基类（对应 Hazel-NextGen 的 ModuleHud）。
 *
 * <p>渲染管线走 OneConfig：{@code HudCore} 在 HudRenderEvent 里调用
 * {@link #drawAll}，位置 / 缩放 / 锁定 / Reset Position / Show in Chat·GUIs·Debug
 * 由 OneConfig 自动生成选项并持久化，"Edit HUD" 界面可直接拖动 / 缩放。
 *
 * <p>子类只需实现 {@link #measure()}、{@link #render(float, float)} 和
 * 默认位置两个方法；可选覆写 {@link #update()} 做每帧动画推进。
 *
 * <p>坐标系：OneConfig 的 {@link Position} 与 RenderUtil 一样是缩放后的逻辑坐标。
 * 缩放通过 NanoVG 变换实现，RenderUtil 的排队绘制指令会一起被缩放。
 */
public abstract class ModuleHud extends Hud {

    /** Elysia 各 HUD 的默认缩放；0.8 = 整体缩小 20%，仍可在 OneConfig 里继续调。 */
    public static final float DEFAULT_SCALE = 0.8f;

    protected static final Minecraft mc = Minecraft.getMinecraft();

    /** 所属模块（模块即 Config），HUD 开关跟随模块开关。 */
    protected final Module owner;

    /** 最近一次 {@link #measure()} 测出的逻辑尺寸（未乘 Scale）。 */
    protected float width = 0f;
    protected float height = 0f;

    /** 是否处于 Edit HUD 的示例渲染模式（供子类画假数据）。 */
    protected boolean example = false;

    /** 当前帧实际使用的缩放，供子类做 scissor / GL 对齐。 */
    protected float renderScale = DEFAULT_SCALE;

    /** 同一帧内 measure() 只跑一次（drawAll 会分别取宽和高）。 */
    private boolean measureValid;

    protected ModuleHud(Module owner, int anchor) {
        super(0f, 0f, anchor, DEFAULT_SCALE);
        this.owner = owner;

        // Hud 构造器会在子类字段就绪之前调用 getWidth/getHeight（通常是 0），
        // 这里用真实测量结果重设位置和尺寸；defaultPosition 一并同步，
        // 使 OneConfig 内置的 "Reset Position" 能回到正确位置。
        Position p = position.getValue();
        float w = getWidth(getScale(), true);
        float h = getHeight(getScale(), true);
        p.setSize(w, h);
        p.anchor = Position.getAnchor(anchor);
        p.setX(getDefaultX());
        p.setY(getDefaultY());
        if (defaultPosition != null) {
            defaultPosition.setSize(w, h);
            defaultPosition.anchor = p.anchor;
            defaultPosition.setX(getDefaultX());
            defaultPosition.setY(getDefaultY());
        }
    }

    /** 测量内容尺寸，写入 {@link #width}/{@link #height}；构造期间可能提前调用，注意判空。 */
    public abstract void measure();

    /** 在逻辑坐标 (x, y) 处绘制（RenderUtil 坐标系；Scale 缩放由基类负责）。 */
    public abstract void render(float x, float y);

    /** 每帧绘制前的更新钩子（动画推进、状态同步等）。 */
    protected void update() {}

    /** 默认位置左上角 X（当前屏幕逻辑坐标）。 */
    protected abstract float getDefaultX();

    /** 默认位置左上角 Y（当前屏幕逻辑坐标）。 */
    protected abstract float getDefaultY();

    /** HUD 开关跟随所属模块；构造期间 owner 未赋值，视为关闭。 */
    @Override
    public boolean isEnabled() {
        return owner != null && owner.isEnabled();
    }

    /** 与旧 HUD 行为一致：只在进世界后显示；其余交给 OneConfig 的 show-in-* 选项。 */
    @Override
    protected boolean shouldShow() {
        if (mc.thePlayer == null || mc.theWorld == null) return false;
        return super.shouldShow();
    }

    @Override
    protected void preRender(boolean example) {
        this.example = example;
        this.renderScale = getScale();
        this.measureValid = false;
        update();
    }

    private void ensureMeasured(boolean example) {
        if (measureValid) return;
        this.example = example;
        measure();
        this.measureValid = true;
    }

    @Override
    protected float getWidth(float scale, boolean example) {
        ensureMeasured(example);
        return width * scale;
    }

    @Override
    protected float getHeight(float scale, boolean example) {
        ensureMeasured(example);
        return height * scale;
    }

    @Override
    protected void draw(float x, float y, float scale, boolean example) {
        this.renderScale = scale;
        if (scale == 1f) {
            render(x, y);
            return;
        }

        // 把 RenderUtil 的绘制坐标系以 (x, y) 为中心缩放；文字、圆角、
        // NanoVG 头像（见 TargetHudUtil.drawFace）都会一起缩小。
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgSave(vg);
            NanoVG.nvgTranslate(vg, x, y);
            NanoVG.nvgScale(vg, scale, scale);
            NanoVG.nvgTranslate(vg, -x, -y);
        });
        render(x, y);
        NanoVGQueue.nvg(() -> NanoVG.nvgRestore(NanoVGQueue.vg()));
    }

    public Module getOwner() {
        return owner;
    }
}
