package dev.elysia.client.hud.impl;

import cc.polyfrost.oneconfig.libs.universal.UResolution;
import dev.elysia.client.hud.ModuleHud;
import dev.elysia.client.module.impl.combat.KillAura;
import dev.elysia.client.module.impl.render.TargetHud;
import dev.elysia.client.module.impl.render.targethud.*;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.entity.EntityLivingBase;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * TargetHUD 的 OneConfig HUD 实现（移植自 Hazel-NextGen / Southside 的多目标编排层）。
 *
 * <p>维护 目标 → 样式实例 的映射，按 Mode 分发绘制，处理入/出场滑动、
 * 多目标纵向排布、Southside 模式的主目标选择条和行裁剪。
 * 位置 / 缩放 / 锁定 / Edit HUD 由 OneConfig 统一管理。
 */
public final class TargetHudElement extends ModuleHud {

    private final TargetHud module;
    private final Map<UUID, TargetEntry> targets = new LinkedHashMap<>();

    private static final long STALE_MS = 100L;    // 目标失活后立刻开始滑出
    private static final long REMOVE_MS = 1400L;  // 滑出动画结束后移除

    public TargetHudElement(TargetHud module) {
        super(module, 4); // MIDDLE_CENTER
        this.module = module;
    }

    // ============================================================
    //  目标收集
    // ============================================================

    @Override
    protected void update() {
        long now = System.currentTimeMillis();

        if (mc.theWorld == null || mc.thePlayer == null) {
            targets.clear();
            return;
        }

        // Edit HUD 示例：没有目标时拿自己当模特
        if (example && targets.isEmpty() && mc.thePlayer instanceof AbstractClientPlayer) {
            updateEntity((AbstractClientPlayer) mc.thePlayer, now);
        }

        boolean hasTarget = false;
        if (module.multipleTargets.getValue() && KillAura.INSTANCE.targets != null) {
            for (EntityLivingBase en : KillAura.INSTANCE.targets) {
                if (en == null) continue;
                updateEntity(en, now);
                hasTarget = true;
            }
        }
        EntityLivingBase main = KillAura.INSTANCE.target;
        if (main != null) {
            updateEntity(main, now);
            hasTarget = true;
        }

        // 没有任何目标：立即清除（不做滑出动画）；仅 Edit HUD 示例模式保留假目标
        if (!hasTarget && !example) {
            targets.clear();
        } else {
            targets.values().removeIf(t -> now - t.lastUpdate > REMOVE_MS);
        }
    }

    private void updateEntity(EntityLivingBase entity, long now) {
        if (!(entity instanceof AbstractClientPlayer)) return;
        AbstractClientPlayer player = (AbstractClientPlayer) entity;
        TargetEntry entry = targets.computeIfAbsent(player.getUniqueID(), u -> new TargetEntry());
        entry.assign(player);
        entry.lastUpdate = now;
    }

    // ============================================================
    //  模式定义（尺寸与各样式类实际绘制尺寸一致）
    // ============================================================

    private enum Mode {
        VANILLA        (197.5f, 68f,   73f,  68f, true),
        RETRO          (197.5f, 62.5f, 67.5f, 50f, true),
        MODERN_VANILLA (160f,   40f,   50f,  50f, false),
        SOUTHSIDE      (120f,   42f,   50f,  50f, true),
        GLASS          (205f,   54f,   60f,  54f, false),
        EXHI           (125f,   45f,   50f,  50f, false),
        MYAU           (148f,   27f,   32f,  35f, false);

        final float width;
        final float height;
        final float rowSpacing;
        final float exitDistance;
        final boolean needsScissor;

        Mode(float width, float height, float rowSpacing, float exitDistance, boolean needsScissor) {
            this.width = width;
            this.height = height;
            this.rowSpacing = rowSpacing;
            this.exitDistance = exitDistance;
            this.needsScissor = needsScissor;
        }
    }

    private Mode mode() {
        Mode[] modes = Mode.values();
        // 构造期间 module 还没赋值，用默认样式占位，保证初始尺寸/位置正确
        int index = module == null ? 10 : module.mode.getValue();
        return modes[Math.max(0, Math.min(index, modes.length - 1))];
    }

    // ============================================================
    //  ModuleHud 实现
    // ============================================================

    @Override
    public void measure() {
        Mode m = mode();
        // super() 构造期间本类字段（含 targets）还没初始化，先给默认尺寸，
        // 避免 Hud.<init> -> getWidth -> measure 空指针导致启动崩溃。
        if (targets == null) {
            this.width = m.width;
            this.height = m.height;
            return;
        }
        long now = System.currentTimeMillis();
        int visible = 0;
        float maxW = m.width;
        for (TargetEntry t : targets.values()) {
            if (now - t.lastUpdate < STALE_MS) {
                visible++;
                // Exhi / Myau 卡片宽度随名字自适应（Exhi 含两侧 2.5 PAD）
                if (m == Mode.EXHI) {
                    maxW = Math.max(maxW, t.exhi.cardWidth() + 5f);
                } else if (m == Mode.MYAU) {
                    maxW = Math.max(maxW, t.myau.cardWidth());
                }
            }
        }
        this.width = maxW;
        this.height = m.height + Math.max(0, visible - 1) * m.rowSpacing;
    }

    @Override
    protected float getDefaultX() {
        // 保持原来的“屏幕中心偏右 100”视觉位置，HUD 本体再按 Scale 缩小
        return (UResolution.getScaledWidth() - width * getScale()) / 2f + 100f;
    }

    @Override
    protected float getDefaultY() {
        return UResolution.getScaledHeight() / 2f - height * getScale() / 2f;
    }

    @Override
    public void render(float x, float y) {
        Mode m = mode();
        if (targets.isEmpty()) return;

        if (m.needsScissor) {
            // scissor 在 nvg 变换之后入队，NanoVG 会自动把矩形按 Scale 变换
            RenderUtil.enableScissor(x - 5f, y,
                    UResolution.getScaledWidth(), UResolution.getScaledHeight());
        }
        try {
            long now = System.currentTimeMillis();
            float offsetY = 0f;
            float mainOffset = -50f;

            for (TargetEntry t : targets.values()) {
                TargetHudStyle style = t.style(m.ordinal());
                boolean main = t.player == KillAura.INSTANCE.target;
                boolean stale = now - t.lastUpdate > STALE_MS;
                if (stale) {
                    style.offsetAnimation.update(-m.exitDistance);
                } else {
                    style.offsetAnimation.update(offsetY);
                    offsetY += m.rowSpacing;
                }
                if (main) mainOffset = style.offsetAnimation.get();
                style.originX = x;
                style.originY = y;
                style.hudScale = renderScale;
                style.draw(x, y, main);
            }

            // Southside 模式：主目标左侧选择条
            if (m == Mode.SOUTHSIDE && mainOffset > -50f) {
                RenderUtil.drawRoundedRect(x - 5f, y + mainOffset + 4f,
                        2f, Math.max(6f, 34f), 1f, -1);
            }
        } finally {
            if (m.needsScissor) {
                RenderUtil.disableScissor();
            }
        }
    }

    // ============================================================
    //  每个目标一行，持有全部 9 种样式实例（切换模式无需重建动画）
    // ============================================================

    private static final class TargetEntry {
        AbstractClientPlayer player;
        long lastUpdate;

        final TargetHudVanilla vanilla = new TargetHudVanilla();
        final TargetHudRetro retro = new TargetHudRetro();
        final TargetHudModernVanilla modernVanilla = new TargetHudModernVanilla();
        final TargetHudSouthside southside = new TargetHudSouthside();
        final TargetHudExhi exhi = new TargetHudExhi();
        final TargetHudMyau myau = new TargetHudMyau();
        final TargetHudGlass glass = new TargetHudGlass();

        void assign(AbstractClientPlayer player) {
            this.player = player;
            vanilla.player = player;
            retro.player = player;
            modernVanilla.player = player;
            southside.player = player;
            exhi.player = player;
            myau.player = player;
            glass.player = player;
        }

        TargetHudStyle style(int modeOrdinal) {
            switch (modeOrdinal) {
                case 0: return vanilla;
                case 1: return retro;
                case 2: return modernVanilla;
                case 3: return southside;
                case 4: return glass;
                case 5: return exhi;
                case 6: return myau;
                default: return modernVanilla;
            }
        }
    }
}
