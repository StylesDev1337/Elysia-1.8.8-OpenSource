package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.events.*;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.movement.Scaffold;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * KillAura —— AutoBlock 按 Grim 方式实现。
 *
 * <p>Grim AutoBlock 核心（参考 NightX/其它 1.8.9 客户端实现）：
 * <ul>
 *   <li>每 tick 在 MotionEvent POST 调 {@code mc.playerController.sendUseItem(...)} 持续发 C08，
 *       让服务端一直认为玩家在格挡；</li>
 *   <li>攻击后若开启 ThePit Fix，立即再发一次 C08，防服务端在攻击瞬间丢弃格挡；</li>
 *   <li>停止格挡时不发 C07 RELEASE_USE_ITEM，只清本地 {@code itemInUse}，
 *       且仅在玩家未手动按右键时清；</li>
 *   <li>{@code canAttack()} 允许"手持剑 + isUsingItem"时仍可攻击。</li>
 * </ul>
 */
public class KillAura extends Module {

    public static final KillAura INSTANCE = new KillAura();

    // ---- 基础 ----
    public final Switch clickOnly = new Switch("Click-Only", "", false);
    public final Slider minCps = new Slider("MinCPS", 10f, 1f, 20f, 1f);
    public final Slider maxCps = new Slider("MaxCPS", 12f, 1f, 20f, 1f);
    public final Slider targetRange = new Slider("Target-Range", 4.5f, 0f, 9f, 0.01f);
    public final Slider attackRange = new Slider("Attack-Range", 3f, 0f, 6f, 0.01f);

    // ---- 旋转 ----
    public final Dropdown rotationMode = new Dropdown("RotationMode", "Standard", "Standard", "Zero", "None");
    public final Slider angleTick = new Slider("Angle-Tick", 1f, 1f, 100f, 1f);
    public final Slider resetDelay = new Slider("Reset-Delay", 0f, 0f, 40f, 1f);

    // ---- 其它行为 ----
    public final Switch noInventoryAttack = new Switch("NoInvAttack", "", false);
    public final Switch wallCheck = new Switch("WallCheck", "", false);
    public final Switch keepSprint = new Switch("Keep Sprint", "Keep sprinting while attacking", true);

    // ---- 多刀 / 包 ----
    public final Switch multiCombo = new Switch("MultiCombo", "", false);
    public final Slider multiPackets = new Slider("Multi-Packet", 5f, 0f, 150f, 1f);
    public final Switch packetSpoofer = new Switch("PacketSpoofer", "", true);

    // ---- 目标选择 ----
    public final Dropdown priority = new Dropdown("Priority", "Distance",
            "Distance", "Health", "Direction", "LivingTime", "Armor",
            "HurtResistance", "HurtTime", "HealthAbsorption", "RegenAmplifier");
    public final Dropdown targetMode = new Dropdown("TargetMode", "Single", "Single", "Switch", "Multi");
    public final Slider limitedMultiTargets = new Slider("LimitedMultiTargets", 6f, 1f, 20f, 1f);
    public final Slider fov = new Slider("Fov", 180f, 0f, 180f, 1f);

    // ---- 挥手 / 粒子 ----
    public final Dropdown swing = new Dropdown("Swing", "Full", "Full", "Smart", "Packet", "Client", "None");
    public final Dropdown particle = new Dropdown("Particle", "Vanilla", "Vanilla", "HitOnly", "EveryHit", "Always", "None");
    public final Switch sharpness = new Switch("Sharpness", "", true);
    public final Switch criticals = new Switch("Criticals", "", true);

    // ---- 自动格挡（Grim 模式，参考第二份代码）----
    /** Grim：每 tick 发 C08 持续格挡；Fake：只本地显示，不发包；OFF：关闭。 */
    public final Dropdown autoBlock = new Dropdown("AutoBlock", "Grim", "OFF", "Fake", "Grim");
    /** ThePit Fix：攻击后立即补发 C08，防止某些反作弊在攻击瞬间清掉格挡。 */
    public final Switch autoBlockTkFix = new Switch("ThePit Fix", "", false);

    public final Switch targetEsp = new Switch("TargetESP", "Draw rectangle.png on target chest", true);

    // ---- 状态（外部会读：TargetHUD / Speed / TargetStrafe 等）----
    public EntityLivingBase target;
    public EntityLivingBase currentTarget;
    public List<EntityLivingBase> targets = new ArrayList<>();

    private boolean hitable;
    private final List<Integer> prevTargetEntities = new ArrayList<>();
    private final TimerUtil attackTimer = new TimerUtil();
    private long attackDelay = 0;
    private int clicks;
    // ---- TargetESP 动画 ----
    /** 目标切换时用：当前显示的目标 UUID，用于触发入场动画。 */
    private java.util.UUID espAnimTarget = null;
    private long espAnimStart = 0L;
    /** 呼吸脉冲用的系统时间基准。 */
    private static final float ESP_IN_SCALE = 0.6f;   // 入场初始缩放
    private static final long ESP_IN_MS = 220L;       // 入场时长
    private static final float ESP_PULSE_AMP = 0.04f; // 呼吸振幅（±4%）
    private static final long ESP_PULSE_PERIOD = 1400L; // 呼吸周期

    /** 服务端是否认为我们在格挡（Grim 模式每 tick 发 C08，此标志仅作状态追踪）。 */
    private boolean blockingStatus;
    /** Fake 模式：只本地，不发包。 */
    private boolean fakeBlock;
    /** 是否处于格挡状态（供外部查询）。 */
    public boolean blocking = false;
    /** 本地 itemInUse 是否由本模块设置（清除时只动剑）。 */
    private boolean localBlock;
    private boolean shouldBlock;

    public KillAura() {
        super("KillAura", Category.COMBAT);

        maxCps.onChange(v -> {
            if (minCps.getValue().intValue() > v.intValue()) {
                maxCps.setValue(minCps.getValue());
            }
            attackDelay = randomClickDelay(minCps.getValue().intValue(), maxCps.getValue().intValue());
        });
        minCps.onChange(v -> {
            if (maxCps.getValue().intValue() < v.intValue()) {
                minCps.setValue(maxCps.getValue());
            }
            attackDelay = randomClickDelay(minCps.getValue().intValue(), maxCps.getValue().intValue());
        });

        targetRange.onChange(v -> {
            if (attackRange.getValue().floatValue() > v.floatValue()) {
                targetRange.setValue(attackRange.getValue());
            }
        });
        attackRange.onChange(v -> {
            if (targetRange.getValue().floatValue() < v.floatValue()) {
                attackRange.setValue(targetRange.getValue());
            }
        });

        initialize();
    }

    public float getMaxRange() {
        return Math.max(targetRange.getValue().floatValue(), attackRange.getValue().floatValue());
    }

    public String getSwing() {
        return rotationMode.getSelected().toString();
    }

    // ============================================================
    //  生命周期
    // ============================================================

    @Override
    protected void onEnable() {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        updateTarget();
    }

    @Override
    protected void onDisable() {
        target = null;
        currentTarget = null;
        hitable = false;
        prevTargetEntities.clear();
        attackTimer.reset();
        clicks = 0;
        stopBlocking();
        clearLocalBlock();
    }

    @Event
    public void onWorld(WorldEvent event) {
        if (!isEnabled()) return;
        setEnabled(false);
        ChatUtil.info("KillAura was disabled");
    }

    // ============================================================
    //  事件
    // ============================================================

    @Event
    public void onUpdate(UpdateEvent event) {
        updateKA();

        // === 照 Hazel-NextGen：本地格挡动画只由「格挡范围内是否有目标」决定 ===
        // 与发包状态机（C09 切物品 / ThePit Fix 补发）完全解耦，
        // 避免动画闪烁 / 空开常驻。有目标才举剑，没目标立刻收起。
        shouldBlock = isEnabled()
                && mc.thePlayer != null && mc.theWorld != null
                && !getCancelRun()
                && target != null
                && canBlock();
        updateLocalBlock();
        blocking = shouldBlock;
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (event.getState() != EventState.POST) return;
        // ★ 每 tick 维护 Grim 格挡：持续发 C08（等价于原 preBlock 的 sendUseItem）
        updateAutoBlock();
        if (target == null || currentTarget == null) return;
        updateHitable();
    }

    @Event
    public void onPacket(PacketEvent event) {
        // 切换物品槽位 → 服务端会清 itemInUse，本地同步清状态，下 tick 会重新发 C08
        if (event.getPacket() instanceof C09PacketHeldItemChange) {
            if (blockingStatus) {
                // 只重置发包层标志；本地举剑动画由 onUpdate 的 updateLocalBlock 按目标统一驱动，
                // 不在这里清，否则玩家一切物品动画就闪一下。
                blockingStatus = false;
                blocking = false;
            }
        }
    }

    @Event
    public void onStrafe(StrafeEvent event) {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        update();
        if (target == null) return;

        String particleMode = particle.getMode().toLowerCase(Locale.ROOT);
        if ("hitonly".equals(particleMode)) {
            if (target.hurtTime > 9) {
                spawnCritParticles(target);
            }
        } else if ("always".equals(particleMode)) {
            spawnCritParticles(target);
        }
    }

    @Event
    public void onRender3D(Render3DEvent event) {
        if (getCancelRun()) return;
        if (target == null) return;
        if (currentTarget != null && attackTimer.hasReached(attackDelay)) {
            if (currentTarget.hurtTime <= 10) {
                clicks++;
                attackTimer.reset();
                attackDelay = randomClickDelay(minCps.getValue().intValue(), maxCps.getValue().intValue());
            }
        }
    }

    @Event
    public void onRenderWorld(RenderWorldLastEvent event) {
        if (!isEnabled() || !targetEsp.isEnabled()) return;
        if (mc.theWorld == null || mc.thePlayer == null) return;

        EntityLivingBase t = target != null ? target : currentTarget;
        if (t == null || !t.isEntityAlive()) {
            espAnimTarget = null;
            return;
        }

        ResourceLocation tex = targetEspTexture();
        if (tex == null) return;

        float partial = event.getPartialTicks();
        RenderUtil.ScreenPos pos = RenderUtil.entityScreenPos(t, partial);
        if (pos == null) return;

        long now = System.currentTimeMillis();

        // 目标切换 → 重新触发入场动画
        if (espAnimTarget == null || !espAnimTarget.equals(t.getUniqueID())) {
            espAnimTarget = t.getUniqueID();
            espAnimStart = now;
        }

        // 逻辑屏幕宽高
        net.minecraft.client.gui.ScaledResolution sr =
                new net.minecraft.client.gui.ScaledResolution(mc);
        float screenW = sr.getScaledWidth();
        float screenH = sr.getScaledHeight();
        if (pos.x < -screenW || pos.x > screenW * 2f
                || pos.y < -screenH || pos.y > screenH * 2f) {
            return;
        }

        // ---- 入场动画（0→1，easeOutBack 轻微回弹）----
        float inT = Math.min(1f, (now - espAnimStart) / (float) ESP_IN_MS);
        float inEase = easeOutBack(inT);
        float inScale = ESP_IN_SCALE + (1f - ESP_IN_SCALE) * inEase;
        float inAlpha = Math.min(1f, inT * 2f);   // 前一半淡入

        // ---- 呼吸脉冲（±4%）----
        float pulse = 1f + ESP_PULSE_AMP
                * (float) Math.sin((now % ESP_PULSE_PERIOD) / (double) ESP_PULSE_PERIOD * Math.PI * 2.0);

        // ---- 尺寸：按真实图片比例 + 距离缩放 ----
        double dist = mc.thePlayer.getDistanceToEntity(t);
        float distScale = Math.max(0.25f, Math.min(1.5f, 1f / (float) Math.max(1.0, dist * 0.35)));

        // 以「图片宽度」为基准，高度按真实宽高比
        float baseW = 48f;
        float aspect = (float) rectTexH / (float) rectTexW;
        float w = baseW * distScale * inScale * pulse;
        float h = w * aspect;

        // 贴胸口：pos 是包围盒中心，往下挪一点到胸口
        // 偏移按实体高度比例（越小越往上，越大越往下）
        float chestOffset = (float) (t.height * 0.15f * 10f * distScale);
        float x = pos.x - w / 2f;
        float y = pos.y - h / 2f + chestOffset;

        // ---- 淡入 + 呼吸透明度 ----
        float pulseAlpha = 0.85f + 0.15f
                * (float) Math.sin((now % ESP_PULSE_PERIOD) / (double) ESP_PULSE_PERIOD * Math.PI * 2.0);
        int alpha = (int) (255 * inAlpha * pulseAlpha);
        int color = (alpha << 24) | 0xFFFFFF;

        RenderUtil.drawImage(tex, x, y, w, h, color);
    }

    /** easeOutBack：轻微超过 1 再回弹（入场弹性感）。 */
    private static float easeOutBack(float t) {
        final float c1 = 1.70158f;
        final float c3 = c1 + 1f;
        float inv = t - 1f;
        return 1f + c3 * inv * inv * inv + c1 * inv * inv;
    }

    @Event
    public void onEntityMove(EntityMovementEvent event) {
        if (target == null || event.getEntity() != currentTarget) return;
        updateHitable();
    }

    // ============================================================
    //  目标刷新 / 攻击节拍
    // ============================================================

    private void update() {
        if (getCancelRun()) return;
        updateTarget();
        if (target == null) return;
        currentTarget = target;
        if (!"switch".equals(targetMode.getMode().toLowerCase(Locale.ROOT)) && isEnemy(currentTarget)) {
            target = currentTarget;
        }
    }

    private void updateKA() {
        if (getCancelRun()) {
            target = null;
            currentTarget = null;
            hitable = false;
            return;
        }
        if (target != null && currentTarget != null) {
            while (clicks > 0) {
                runAttack();
                clicks--;
            }
        }
    }

    private void updateHitable() {
        if (target != null) {
            currentTarget = target;
            hitable = true;
        }
    }

    private void updateTarget() {
        if (mc.theWorld == null || mc.thePlayer == null) return;

        float fovValue = fov.getValue();
        boolean switchMode = "switch".equals(targetMode.getMode().toLowerCase(Locale.ROOT));
        List<EntityLivingBase> candidates = new ArrayList<>();

        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (!(entity instanceof EntityLivingBase)) continue;
            EntityLivingBase living = (EntityLivingBase) entity;
            if (!isEnemy(living)) continue;
            if (switchMode && prevTargetEntities.contains(living.getEntityId())) continue;

            double distance = getDistanceToEntityBox(mc.thePlayer, living);
            double entityFov = RotationUtil.getRotationDifference(living);
            if (distance > getMaxRange()) continue;
            if (fovValue != 180f && entityFov > fovValue) continue;
            if (living.hurtTime > 10) continue;

            candidates.add(living);
        }

        sortTargets(candidates);
        targets = candidates;

        boolean found = false;
        for (EntityLivingBase candidate : candidates) {
            if (!updateRotations(candidate)) continue;
            target = candidate;
            found = true;
            break;
        }
        if (found) return;

        target = null;
        if (!prevTargetEntities.isEmpty()) {
            prevTargetEntities.clear();
            updateTarget();
        }
    }

    private void sortTargets(List<EntityLivingBase> list) {
        if (list.size() <= 1) return;
        String mode = priority.getMode().toLowerCase(Locale.ROOT);
        Comparator<EntityLivingBase> comparator;
        switch (mode) {
            case "health":
                comparator = Comparator.comparingDouble(EntityLivingBase::getHealth);
                break;
            case "direction":
                comparator = Comparator.comparingDouble(RotationUtil::getRotationDifference);
                break;
            case "livingtime":
                comparator = Comparator.comparingInt(e -> -e.ticksExisted);
                break;
            case "armor":
                comparator = Comparator.comparingInt(EntityLivingBase::getTotalArmorValue);
                break;
            case "hurtresistance":
                comparator = Comparator.comparingInt(e -> e.hurtResistantTime);
                break;
            case "hurttime":
                comparator = Comparator.comparingInt(e -> e.hurtTime);
                break;
            case "healthabsorption":
                comparator = Comparator.comparingDouble(e -> e.getHealth() + e.getAbsorptionAmount());
                break;
            case "regenamplifier":
                comparator = Comparator.comparingInt(e -> {
                    PotionEffect effect = e.getActivePotionEffect(Potion.regeneration);
                    return effect == null ? -1 : effect.getAmplifier();
                });
                break;
            case "distance":
            default:
                comparator = Comparator.comparingDouble(e -> getDistanceToEntityBox(mc.thePlayer, e));
                break;
        }
        list.sort(comparator);
    }

    private boolean isEnemy(Entity entity) {
        if (!(entity instanceof EntityLivingBase)) return false;
        if (entity == mc.thePlayer) return false;
        return Target.isTarget(entity);
    }

    // ============================================================
    //  旋转
    // ============================================================

    private boolean updateRotations(Entity entity) {
        if ("none".equals(rotationMode.getMode().toLowerCase(Locale.ROOT))) {
            return true;
        }
        Rotation rotation = getTargetRotation(entity);
        if (rotation == null) return false;

        Rotation server = RotationUtil.serverRotation;
        if (server == null || rotation.yaw != server.yaw || rotation.pitch != server.pitch) {
            int step = Math.max(1, angleTick.getValue().intValue());
            rotation.yaw = Math.round(rotation.yaw / (float) step) * step;
        }
        RotationUtil.setTargetRotation(rotation, resetDelay.getValue().intValue());
        return true;
    }

    private Rotation getTargetRotation(Entity entity) {
        String mode = rotationMode.getMode().toLowerCase(Locale.ROOT);
        if ("standard".equals(mode) || "zero".equals(mode)) {
            AxisAlignedBB box = entity.getEntityBoundingBox();
            Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
            return new Rotation(eyes, nearestPointBB(eyes, box));
        }
        return RotationUtil.serverRotation;
    }

    // ============================================================
    //  出刀
    // ============================================================

    private void runAttack() {
        if (target == null || currentTarget == null) return;
        // ★ Grim 模式下 isUsingItem 常为 true，但手持剑时允许攻击
        if (!canAttack()) return;

        boolean multi = "multi".equals(targetMode.getMode().toLowerCase(Locale.ROOT));
        if (!hitable) return;

        if (!multi) {
            attackEntity(currentTarget);
        } else {
            int attacked = 0;
            int limit = limitedMultiTargets.getValue().intValue();
            for (Entity entity : new ArrayList<>(mc.theWorld.loadedEntityList)) {
                if (!(entity instanceof EntityLivingBase)) continue;
                EntityLivingBase living = (EntityLivingBase) entity;
                if (!isEnemy(living)) continue;
                if (getDistanceToEntityBox(mc.thePlayer, living) > getMaxRange() + 1.0) continue;
                attackEntity(living);
                attacked++;
                if (limit == 0 || attacked >= limit) break;
            }
        }

        prevTargetEntities.add(currentTarget.getEntityId());
        if (target == currentTarget) {
            target = null;
        }
    }

    private void attackEntity(EntityLivingBase entity) {
        if (entity == null || mc.thePlayer == null) return;
        if (getDistanceToEntityBox(mc.thePlayer, entity) > getMaxRange() + 1.0) return;
        if (wallCheck.isEnabled() && !mc.thePlayer.canEntityBeSeen(currentTarget)) return;

        // 挥手
        String swingMode = swing.getMode().toLowerCase(Locale.ROOT);
        switch (swingMode) {
            case "full":
                mc.thePlayer.swingItem();
                break;
            case "smart":
            case "packet":
            case "client":
                sendPacket(new C0APacketAnimation());
                break;
            case "none":
            default:
                break;
        }

        // 主攻击
        mc.playerController.attackEntity(mc.thePlayer, entity);

        // ★ Grim ThePit Fix：攻击后立即补发一次 C08，
        //   防止某些服务端反作弊在攻击瞬间清掉格挡状态。
        if ("grim".equals(autoBlock.getMode().toLowerCase(Locale.ROOT))
                && autoBlockTkFix.isEnabled()) {
            sendPacket(new C08PacketPlayerBlockPlacement(mc.thePlayer.getHeldItem()));
        }

        // MultiCombo
        if (multiCombo.isEnabled()) {
            int amount = multiPackets.getValue().intValue();
            if (packetSpoofer.isEnabled()) {
                if (!"client".equals(swingMode) && !"none".equals(swingMode)) {
                    sendPacket(new C0APacketAnimation());
                }
                for (int i = 0; i < amount; i++) {
                    sendPacket(new C02PacketUseEntity(entity, C02PacketUseEntity.Action.ATTACK));
                }
            } else {
                for (int i = 0; i < amount; i++) {
                    sendPacket(new C0APacketAnimation());
                    sendPacket(new C02PacketUseEntity(entity, C02PacketUseEntity.Action.ATTACK));
                }
            }
        }

        // 粒子
        if ("everyhit".equals(particle.getMode().toLowerCase(Locale.ROOT))) {
            spawnCritParticles(entity);
        }
    }

    private void spawnCritParticles(EntityLivingBase entity) {
        if (sharpness.isEnabled()) {
            mc.effectRenderer.emitParticleAtEntity(entity, EnumParticleTypes.CRIT_MAGIC);
        }
        if (criticals.isEnabled()) {
            mc.effectRenderer.emitParticleAtEntity(entity, EnumParticleTypes.CRIT);
        }
    }

    // ============================================================
    //  Grim 自动格挡
    // ============================================================

    /**
     * 每 tick 维护 Grim 格挡（参考第二份代码的 preBlock / postBlock / stopBlock）：
     * <ul>
     *   <li>OFF → 停止格挡；</li>
     *   <li>Fake → 只本地 {@code itemInUse}，不发包；</li>
     *   <li>Grim → 每 tick 调 {@code mc.playerController.sendUseItem(...)} 发 C08，
     *       服务端收到 C08 后会 {@code setItemInUse} → 真正进入格挡状态；</li>
     *   <li>任何模式下都不发 C07 RELEASE_USE_ITEM（Grim 需要保持格挡）。</li>
     * </ul>
     */
    private void updateAutoBlock() {
        if (mc.thePlayer == null || mc.theWorld == null) return;

        String blockMode = autoBlock.getMode().toLowerCase(Locale.ROOT);

        // OFF：停止
        if ("off".equals(blockMode)) {
            if (blockingStatus || fakeBlock || blocking) {
                stopBlocking();
            }
            return;
        }

        // 条件不满足（在 scaffold / 死亡 / 无剑 / 无目标 / 客户端禁用等）→ 停止
        // 照 Hazel：发包与动画统一以「有目标」为前提，避免无目标时仍发包/举剑。
        boolean canBlockNow = !getCancelRun() && canBlock() && target != null;
        if (!canBlockNow) {
            if (blockingStatus || fakeBlock || blocking) {
                stopBlocking();
            }
            return;
        }

        // Fake：只本地显示
        if ("fake".equals(blockMode)) {
            fakeBlock = true;
            blockingStatus = false;
            blocking = true;
            syncLocalBlock();
            return;
        }

        // Grim：每 tick 发 C08，让服务端持续认为在格挡
        if ("grim".equals(blockMode)) {
            ItemStack held = mc.thePlayer.getHeldItem();
            if (held != null) {
                // 等价于 preBlock 里的 sendUseItem：内部发 C08（placedBlockDirection=255）
                mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, held);
            }
            blockingStatus = true;
            blocking = true;
            fakeBlock = false;
            syncLocalBlock();
        }
    }

    /**
     * 停止格挡（参考第二份代码的 stopBlock）：
     * <ul>
     *   <li><b>不发 C07 RELEASE_USE_ITEM</b>——Grim 模式下服务端会自然超时清；
     *       下次进入格挡时 updateAutoBlock 会立即重发 C08 恢复格挡。</li>
     *   <li>只在玩家<b>没有手动按住右键</b>时清本地 itemInUse，
     *       避免打断玩家自己的手动格挡 / 吃东西 / 拉弓。</li>
     * </ul>
     */
    private void stopBlocking() {
        blockingStatus = false;
        blocking = false;
        fakeBlock = false;
        currentTarget = null;

        // 照 Hazel：stopBlock 只清发包层的状态标志，不在这里动本地 itemInUse。
        // 本地举剑动画统一由 onUpdate → updateLocalBlock() 按 shouldBlock 收起，
        // 避免目标切换 / C09 补发时动画闪烁，也不打断玩家自己的手动右键格挡。
    }

    // ============================================================
    //  工具
    // ============================================================

    private boolean getCancelRun() {
        if (mc.thePlayer == null || mc.theWorld == null) return true;
        if (mc.thePlayer.isSpectator()) return true;
        if (!isAlive(mc.thePlayer)) return true;
        if (Scaffold.INSTANCE.isEnabled()) return true;
        if (clickOnly.isEnabled() && !mc.gameSettings.keyBindAttack.isKeyDown()) return true;
        if (mc.thePlayer.isRiding()) return true;
        if (noInventoryAttack.isEnabled() && mc.currentScreen instanceof GuiContainer) return true;
        return false;
    }

    private boolean isAlive(EntityLivingBase entity) {
        return entity.isEntityAlive() && entity.getHealth() > 0.0F;
    }

    /**
     * 与第二份代码的 canAttack 一致：
     * 未在使用物品，或者手持剑（Grim 格挡时 isUsingItem 常为 true）→ 允许攻击。
     */
    private boolean canAttack() {
        ItemStack held = mc.thePlayer.getHeldItem();
        return !mc.thePlayer.isUsingItem()
                || (held != null && held.getItem() instanceof ItemSword);
    }

    private boolean canBlock() {
        ItemStack held = mc.thePlayer == null ? null : mc.thePlayer.getHeldItem();
        return held != null
                && held.getItem() instanceof ItemSword
                && !"off".equals(autoBlock.getMode().toLowerCase(Locale.ROOT));
    }

    /**
     * 本地举剑动画的唯一驱动（照 Hazel-NextGen 的 shouldBlock 语义）：
     * 每 tick 由 onUpdate 根据「是否有目标」算出 {@link #shouldBlock}，这里据此套上/收起。
     * <p>这样 Animations 的格挡姿势只在真正有目标在打时显示；没目标立刻收起，
     * 不会因为发包状态机（C09 切物品 / ThePit 补发）而闪烁，也不会空开常驻。
     */
    private void updateLocalBlock() {
        if (shouldBlock) {
            syncLocalBlock();
        } else {
            clearLocalBlock();
        }
    }

    /** 本地套上格挡姿态（让第一/第三人称举剑动画生效，只改本地状态，不发包）。 */
    private void syncLocalBlock() {
        if (mc.thePlayer == null) return;
        ItemStack held = mc.thePlayer.getHeldItem();
        if (held == null || !(held.getItem() instanceof ItemSword)) {
            clearLocalBlock();
            return;
        }
        if (mc.thePlayer.getItemInUse() != held || mc.thePlayer.getItemInUseCount() <= 1) {
            mc.thePlayer.setItemInUse(held, held.getMaxItemUseDuration());
        }
        localBlock = true;
    }

    /** 清除本地格挡姿态（只动剑，不动玩家正在吃/拉弓的物品）。 */
    private void clearLocalBlock() {
        if (!localBlock) return;
        localBlock = false;
        if (mc.thePlayer == null) return;
        ItemStack using = mc.thePlayer.getItemInUse();
        if (using != null && using.getItem() instanceof ItemSword) {
            mc.thePlayer.clearItemInUse();
        }
    }

    private void sendPacket(Packet<?> packet) {
        if (mc.getNetHandler() != null) {
            mc.getNetHandler().addToSendQueue(packet);
        }
    }

    public static long randomClickDelay(int minCPS, int maxCPS) {
        minCPS = Math.max(1, minCPS);
        maxCPS = Math.max(minCPS, maxCPS);
        return (long) (Math.random() * (double) (1000 / minCPS - 1000 / maxCPS + 1) + (double) (1000 / maxCPS));
    }

    public static double getDistanceToEntityBox(Entity from, Entity to) {
        Vec3 eyes = from.getPositionEyes(1.0F);
        Vec3 nearest = nearestPointBB(eyes, to.getEntityBoundingBox());
        return eyes.distanceTo(nearest);
    }

    private static Vec3 nearestPointBB(Vec3 eye, AxisAlignedBB box) {
        double x = Math.max(box.minX, Math.min(eye.xCoord, box.maxX));
        double y = Math.max(box.minY, Math.min(eye.yCoord, box.maxY));
        double z = Math.max(box.minZ, Math.min(eye.zCoord, box.maxZ));
        return new Vec3(x, y, z);
    }

    private static DynamicTexture rectTex;
    private static ResourceLocation rectTexLoc;
    private static int rectTexW = 1, rectTexH = 1;

    private static ResourceLocation targetEspTexture() {
        if (rectTexLoc != null) return rectTexLoc;
        if (mc == null || mc.getTextureManager() == null) return null;
        try (java.io.InputStream in = KillAura.class.getResourceAsStream("/client/image/rectangle.png")) {
            if (in == null) return null;
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(in);
            if (img == null) return null;
            rectTexW = Math.max(1, img.getWidth());
            rectTexH = Math.max(1, img.getHeight());
            rectTex = new DynamicTexture(img);
            rectTexLoc = mc.getTextureManager()
                    .getDynamicTextureLocation("elysia_targetesp", rectTex);
        } catch (Throwable ignored) {
        }
        return rectTexLoc;
    }

    public boolean isBlockingStatus() {
        return blockingStatus;
    }

    /** 静态查询：是否处于格挡状态（供外部模块读，语义同第二份代码）。 */
    public static boolean getBlocking() {
        return INSTANCE.isEnabled() && INSTANCE.blocking;
    }
}