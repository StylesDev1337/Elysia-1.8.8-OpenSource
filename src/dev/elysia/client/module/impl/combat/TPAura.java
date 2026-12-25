package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.RenderWorldLastEvent;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.event.events.WorldEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.pathfinder.MainPathFinder;
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Vec3;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * TPAura —— 整体移植自 NightX-Reborn（net.aspw.client.features.module.impl.combat.TPAura）。
 *
 * <p>原理：每 tick 按 CPS 节拍锁定范围内的目标，先用 A* 寻路（{@link MainPathFinder}）算出
 * 一条从玩家到目标预测位置的折线，用免事件的 C04 位置包把服务端上的"玩家位置"瞬间挪到目标身边，
 * 再发 C02 攻击包（可多包），最后沿反向路径把位置包发回去，让服务端视角上玩家从没离开原地。
 *
 * <p>附带能力：
 * <ul>
 *   <li>目标预测（按目标速度 / 延迟补偿 / 反残影衰减推演落点）；</li>
 *   <li>Rotation 静默锁头（经 {@link RotationUtil} 的静默旋转通道）；</li>
 *   <li>AutoBlock：Default 只本地举剑，Vanilla 额外发 C08 / C07；</li>
 *   <li>预测落点可视化（白线 + 红色包围框 + 0.4 透明玩家残影）；</li>
 *   <li>Debug：500ms 内目标没受伤时输出 miss 原因（寻路失败 / 残影 / 预测错位 / 被反作弊吞包）。</li>
 * </ul>
 */
public class TPAura extends Module {

    public static final TPAura INSTANCE = new TPAura();

    // ---- 基础 ----
    public final Slider cps = new Slider("CPS", 20f, 1f, 20f, 1f);
    public final Slider multiPacket = new Slider("MultiPacket", 1f, 1f, 150f, 1f);
    public final Switch packetSpoofer = new Switch("PacketSpoofer", "", true);
    public final Slider maxTarget = new Slider("MaxTarget", 1f, 1f, 8f, 1f);
    public final Slider range = new Slider("Range", 30f, 10f, 70f, 1f);
    public final Slider fov = new Slider("Fov", 180f, 0f, 180f, 1f);

    // ---- 挥手 / 攻击 ----
    public final Dropdown swing = new Dropdown("Swing", "Normal", "Normal", "Packet", "None");
    public final Switch newAttack = new Switch("1.9+Attack", "", false);

    // ---- 旋转 / 自动格挡 ----
    public final Switch rotations = new Switch("Rotations", "", true);
    public final Switch autoBlock = new Switch("AutoBlock", "", true);
    public final Dropdown autoBlockMode = new Dropdown("AutoBlockMode", "Default", "Default", "Vanilla");

    // ---- 位置预测 ----
    public final Switch predict = new Switch("Predict", "", true);
    public final Slider predictTicks = new Slider("PredictTicks", 1.5f, 0.5f, 10.0f, 0.1f);
    public final Switch pingCompensation = new Switch("PingCompensation", "", true);
    public final Switch desyncFix = new Switch("Anti-DeSync", "", true);
    public final Switch criticalFix = new Switch("CriticalFix", "", true);
    public final Switch debug = new Switch("Debug", "", true);

    // ---- 运行时状态 ----
    private int tickCounter;
    private boolean isBlocking;
    private boolean blockingStatus;
    private boolean localBlock;
    private EntityLivingBase lastTarget;
    private final List<AttackRecord> attackRecords = new ArrayList<AttackRecord>();

    public TPAura() {
        super("TPAura", Category.COMBAT);
        initialize();
    }

    public boolean isBlocking() {
        return isBlocking;
    }

    public EntityLivingBase getLastTarget() {
        return lastTarget;
    }

    private boolean canBlock() {
        ItemStack held = mc.thePlayer == null ? null : mc.thePlayer.getHeldItem();
        return held != null && held.getItem() instanceof ItemSword;
    }

    @Override
    protected void onEnable() {
        tickCounter = 0;
        blockingStatus = false;
        isBlocking = false;
        attackRecords.clear();
    }

    @Override
    protected void onDisable() {
        unblockVanilla();
        isBlocking = false;
        tickCounter = 0;
        lastTarget = null;
        attackRecords.clear();
        clearLocalBlock();
    }

    // ============================================================
    //  事件
    // ============================================================

    @Event
    public void onWorld(WorldEvent event) {
        if (!isEnabled()) return;
        setEnabled(false);
        ChatUtil.info("TPAura was disabled due to world change");
    }

    @Event
    public void onUpdate(UpdateEvent event) {
        if (mc.thePlayer == null || mc.theWorld == null) return;

        // 每 tick 静默把头锁向最后命中的目标（和 NightX 的 faceLook 一样带限速）
        if (lastTarget != null && rotations.isEnabled()) {
            faceLook(lastTarget, 80.0f, 120.0f);
        }

        // 攻击记录清理：目标受伤/死亡即视为命中；500ms 仍未受伤按 Debug 开关提示 miss 原因
        long now = System.currentTimeMillis();
        Iterator<AttackRecord> it = attackRecords.iterator();
        while (it.hasNext()) {
            AttackRecord record = it.next();
            if (record.target.hurtTime > 0 || record.target.isDead) {
                it.remove();
                continue;
            }
            if (now - record.time <= 500L) continue;
            if (debug.isEnabled()) {
                double currentDist = record.target.getDistance(
                        record.predictedPos.xCoord, record.predictedPos.yCoord, record.predictedPos.zCoord);
                String reason = record.pathSize <= 1
                        ? "Wrong Calculation (寻路算法失败，原地挥刀)"
                        : (record.targetSpeedAtHit > 1.5
                        ? "Desync (目标速度过快/Ping导致严重残影)"
                        : (currentDist > 4.0
                        ? "Wrong Prediction (目标变向或瞬移导致预测错位)"
                        : "Packet Error (攻击包被服务器反作弊吞掉)"));
                ChatUtil.info("Miss Hits due to §c§l" + reason);
            }
            it.remove();
        }

        // CPS 节拍：20/CPS 个 tick 出一次手
        tickCounter++;
        int cpsValue = Math.max(1, Math.min(20, cps.getValue().intValue()));
        double ticksPerAttack = 20.0 / (double) cpsValue;
        if ((double) tickCounter >= ticksPerAttack) {
            runAttack();
            tickCounter = 0;
        }
    }

    /**
     * NightX 的 Rotations.faceLook：朝目标中心算一个目标旋转，再用 limitAngleChange 以
     * 80~120 度/tick 的速度靠近（等于快速甩头，但仍是 RotationUtil 的静默旋转）。
     */
    private void faceLook(EntityLivingBase target, float minTurnSpeed, float maxTurnSpeed) {
        Rotation aim = new Rotation(mc.thePlayer.getPositionEyes(1.0f),
                RotationUtil.getCenter(target.getEntityBoundingBox()));
        Rotation base = RotationUtil.serverRotation != null
                ? RotationUtil.serverRotation
                : new Rotation(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch);
        float speed = minTurnSpeed + (float) (Math.random() * (maxTurnSpeed - minTurnSpeed));
        RotationUtil.setTargetRotation(RotationUtil.limitAngleChange(base, aim, speed), 1);
    }

    // ============================================================
    //  出刀
    // ============================================================

    private void runAttack() {
        if (mc.thePlayer == null || mc.theWorld == null) return;

        List<EntityLivingBase> targets = new ArrayList<EntityLivingBase>();
        int entityCount = 0;
        float rangeValue = range.getValue();
        float fovValue = fov.getValue();
        int maxTargets = maxTarget.getValue().intValue();

        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (!(entity instanceof EntityLivingBase)) continue;
            if (entity == mc.thePlayer) continue;
            if (!Target.isTarget(entity)) continue;
            if (mc.thePlayer.getDistanceToEntity(entity) > rangeValue) continue;
            if (fovValue < 180.0f && RotationUtil.getRotationDifference(entity) > (double) fovValue) continue;
            if (entityCount >= maxTargets) break;
            if (autoBlock.isEnabled()) {
                isBlocking = true;
            }
            targets.add((EntityLivingBase) entity);
            ++entityCount;
        }

        if (targets.isEmpty()) {
            lastTarget = null;
            isBlocking = false;
            unblockVanilla();
            clearLocalBlock();
            return;
        }

        // 血量升序：优先打残血
        if (targets.size() > 1) {
            targets.sort(new Comparator<EntityLivingBase>() {
                @Override
                public int compare(EntityLivingBase a, EntityLivingBase b) {
                    return Float.compare(a.getHealth(), b.getHealth());
                }
            });
        }

        // CriticalFix 开启 -> 位置包 onGround=false，让服务端判定为下落中的暴击
        boolean groundState = !criticalFix.isEnabled();

        for (EntityLivingBase target : targets) {
            double[] predicted = calculatePredictedPos(target, 1.0f);
            double finalX = predicted[0];
            double finalY = predicted[1];
            double finalZ = predicted[2];

            double motX = target.posX - target.lastTickPosX;
            double motY = target.posY - target.lastTickPosY;
            double motZ = target.posZ - target.lastTickPosZ;
            double currentSpeed = Math.sqrt(motX * motX + motY * motY + motZ * motZ);

            ArrayList<dev.elysia.client.util.pathfinder.Vec3> path = MainPathFinder.computePath(
                    new dev.elysia.client.util.pathfinder.Vec3(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ),
                    new dev.elysia.client.util.pathfinder.Vec3(finalX, finalY, finalZ));

            // 1) 去程：把服务端上的玩家位置沿路径挪到目标身边
            for (dev.elysia.client.util.pathfinder.Vec3 vec : path) {
                sendPacketNoEvent(new C03PacketPlayer.C04PacketPlayerPosition(vec.getX(), vec.getY(), vec.getZ(), groundState));
            }

            lastTarget = target;

            // 2) 攻击
            int multiplier = multiPacket.getValue().intValue();
            if (packetSpoofer.isEnabled() && multiplier > 1) {
                sendPacketNoEvent(new C0APacketAnimation());
                for (int i = 0; i < multiplier; i++) {
                    sendPacketNoEvent(new C02PacketUseEntity(target, C02PacketUseEntity.Action.ATTACK));
                }
            } else {
                String swingMode = swing.getMode() == null ? "normal" : swing.getMode().toLowerCase(Locale.ROOT);
                for (int i = 0; i < multiplier; i++) {
                    if (newAttack.isEnabled()) {
                        sendPacket(new C02PacketUseEntity(target, C02PacketUseEntity.Action.ATTACK));
                    }
                    if ("normal".equals(swingMode)) {
                        mc.thePlayer.swingItem();
                    } else if ("packet".equals(swingMode)) {
                        sendPacketNoEvent(new C0APacketAnimation());
                    }
                    if (!newAttack.isEnabled()) {
                        sendPacket(new C02PacketUseEntity(target, C02PacketUseEntity.Action.ATTACK));
                    }
                }
            }

            // 3) 自动格挡：Vanilla 额外发 C08 真正举盾态；Default 只做本地举剑动画
            if (autoBlock.isEnabled() && canBlock()) {
                if ("Vanilla".equalsIgnoreCase(autoBlockMode.getMode())) {
                    sendPacketNoEvent(new C08PacketPlayerBlockPlacement(mc.thePlayer.inventory.getCurrentItem()));
                    blockingStatus = true;
                }
                syncLocalBlock();
            }

            attackRecords.add(new AttackRecord(target, new Vec3(finalX, finalY, finalZ),
                    System.currentTimeMillis(), path.size(), currentSpeed));

            // 4) 回程：沿反向路径把位置包发回原点
            for (int i = path.size() - 1; i >= 0; i--) {
                dev.elysia.client.util.pathfinder.Vec3 vec = path.get(i);
                sendPacketNoEvent(new C03PacketPlayer.C04PacketPlayerPosition(vec.getX(), vec.getY(), vec.getZ(), groundState));
            }
        }
    }

    private void unblockVanilla() {
        if (blockingStatus) {
            if (canBlock()) {
                sendPacketNoEvent(new C07PacketPlayerDigging(
                        C07PacketPlayerDigging.Action.RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN));
            }
            blockingStatus = false;
        }
    }

    // ============================================================
    //  落点预测（NightX 原样：速度推演 + 延迟补偿 + 反残影 + 最大偏移 6 格）
    // ============================================================

    private double[] calculatePredictedPos(EntityLivingBase target, float partialTicks) {
        double targetX = target.lastTickPosX + (target.posX - target.lastTickPosX) * (double) partialTicks;
        double targetY = target.lastTickPosY + (target.posY - target.lastTickPosY) * (double) partialTicks;
        double targetZ = target.lastTickPosZ + (target.posZ - target.lastTickPosZ) * (double) partialTicks;
        double baseTargetX = targetX;
        double baseTargetY = targetY;
        double baseTargetZ = targetZ;

        if (predict.isEnabled()) {
            double motX = clamp(target.posX - target.lastTickPosX, -2.5, 2.5);
            double motY = clamp(target.posY - target.lastTickPosY, -2.5, 2.5);
            double motZ = clamp(target.posZ - target.lastTickPosZ, -2.5, 2.5);

            int latencyTicks = 0;
            if (pingCompensation.isEnabled()) {
                NetworkPlayerInfo info = mc.getNetHandler() == null
                        ? null : mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
                int ping = info != null ? info.getResponseTime() : 50;
                latencyTicks = Math.max(0, Math.min(5, (int) ((double) ping / 50.0)));
            }

            int totalTicks = (int) (predictTicks.getValue().floatValue() + (float) latencyTicks);
            double currentSpeed = Math.sqrt(motX * motX + motY * motY + motZ * motZ);
            if (desyncFix.isEnabled() && currentSpeed > 0.8) {
                totalTicks = Math.max(1, (int) ((double) totalTicks / (currentSpeed * 1.5)));
            }

            for (int i = 1; i <= totalTicks; i++) {
                targetX += motX;
                targetY += motY;
                targetZ += motZ;
                if (desyncFix.isEnabled()) {
                    if (!target.onGround) {
                        motY -= 0.04;
                    }
                    motX *= 0.91;
                    motZ *= 0.91;
                }
            }

            if (desyncFix.isEnabled()) {
                double maxDeviation = 6.0;
                double dx = targetX - baseTargetX;
                double dy = targetY - baseTargetY;
                double dz = targetZ - baseTargetZ;
                double deviation = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (deviation > maxDeviation) {
                    double ratio = maxDeviation / deviation;
                    targetX = baseTargetX + dx * ratio;
                    targetY = baseTargetY + dy * ratio;
                    targetZ = baseTargetZ + dz * ratio;
                }
            }
        }

        // 落点往玩家方向偏 0.5 格（贴在目标侧面而不是站在目标身体里）
        double distanceOffset = 0.5;
        double angle = Math.atan2(mc.thePlayer.posZ - targetZ, mc.thePlayer.posX - targetX);
        double finalX = targetX + Math.cos(angle) * distanceOffset;
        double finalY = targetY + (double) target.height / 2.0;
        double finalZ = targetZ + Math.sin(angle) * distanceOffset;
        return new double[]{finalX, finalY, finalZ};
    }

    // ============================================================
    //  预测落点可视化（白线 + 红框 + 残影）
    // ============================================================

    @Event
    public void onRenderWorld(RenderWorldLastEvent event) {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        if (!predict.isEnabled() || lastTarget == null || lastTarget.isDead || lastTarget.getHealth() <= 0.0f) return;

        float partial = event.getPartialTicks();
        double[] pos = calculatePredictedPos(lastTarget, partial);
        double finalX = pos[0];
        double finalY = pos[1];
        double finalZ = pos[2];

        double playerX = mc.thePlayer.lastTickPosX + (mc.thePlayer.posX - mc.thePlayer.lastTickPosX) * (double) partial;
        double playerY = mc.thePlayer.lastTickPosY + (mc.thePlayer.posY - mc.thePlayer.lastTickPosY) * (double) partial;
        double playerZ = mc.thePlayer.lastTickPosZ + (mc.thePlayer.posZ - mc.thePlayer.lastTickPosZ) * (double) partial;

        double camX = mc.getRenderManager().viewerPosX;
        double camY = mc.getRenderManager().viewerPosY;
        double camZ = mc.getRenderManager().viewerPosZ;

        double halfW = (double) lastTarget.width / 2.0;
        double targetH = (double) lastTarget.height;
        double minX = finalX - halfW - camX;
        double maxX = finalX + halfW - camX;
        double minY = finalY - targetH / 2.0 - camY;
        double maxY = finalY + targetH / 2.0 - camY;
        double minZ = finalZ - halfW - camZ;
        double maxZ = finalZ + halfW - camZ;

        GlStateManager.pushMatrix();
        GlStateManager.disableTexture2D();
        GlStateManager.disableDepth();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.depthMask(false);
        GL11.glLineWidth(2.0f);

        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(1, DefaultVertexFormats.POSITION_COLOR);
        // 玩家 -> 预测落点（白色半透明）
        wr.pos(playerX - camX, playerY - camY, playerZ - camZ).color(255, 255, 255, 120).endVertex();
        wr.pos(finalX - camX, finalY - camY, finalZ - camZ).color(255, 255, 255, 120).endVertex();
        // 预测位置包围框（12 条棱，红色半透明）
        double[] xs = {minX, maxX};
        double[] ys = {minY, maxY};
        double[] zs = {minZ, maxZ};
        // 底面 4 条 + 顶面 4 条
        for (int yi = 0; yi < 2; yi++) {
            wr.pos(minX, ys[yi], minZ).color(255, 0, 0, 60).endVertex();
            wr.pos(maxX, ys[yi], minZ).color(255, 0, 0, 60).endVertex();
            wr.pos(maxX, ys[yi], minZ).color(255, 0, 0, 60).endVertex();
            wr.pos(maxX, ys[yi], maxZ).color(255, 0, 0, 60).endVertex();
            wr.pos(maxX, ys[yi], maxZ).color(255, 0, 0, 60).endVertex();
            wr.pos(minX, ys[yi], maxZ).color(255, 0, 0, 60).endVertex();
            wr.pos(minX, ys[yi], maxZ).color(255, 0, 0, 60).endVertex();
            wr.pos(minX, ys[yi], minZ).color(255, 0, 0, 60).endVertex();
        }
        // 4 条竖棱
        for (int xi = 0; xi < 2; xi++) {
            for (int zi = 0; zi < 2; zi++) {
                wr.pos(xs[xi], minY, zs[zi]).color(255, 0, 0, 60).endVertex();
                wr.pos(xs[xi], maxY, zs[zi]).color(255, 0, 0, 60).endVertex();
            }
        }
        tess.draw();
        GL11.glLineWidth(1.0f);

        // 残影：在当前玩家模型位置渲染一个 40% 透明、朝向预测落点的自己
        try {
            RenderHelper.enableStandardItemLighting();
            GlStateManager.enableBlend();
            GlStateManager.color(1.0f, 1.0f, 1.0f, 0.4f);
            GlStateManager.depthMask(false);
            float ghostYaw = (float) (Math.toDegrees(Math.atan2(lastTarget.posZ - finalZ, lastTarget.posX - finalX)) - 90.0);
            mc.getRenderManager().renderEntityWithPosYaw(mc.thePlayer,
                    finalX - camX, finalY - targetH / 2.0 - camY, finalZ - camZ, ghostYaw, partial);
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            GlStateManager.depthMask(true);
            RenderHelper.disableStandardItemLighting();
        } catch (Throwable ignored) {
        }

        GlStateManager.enableCull();
        GlStateManager.disableBlend();
        GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
        GlStateManager.popMatrix();
    }

    // ============================================================
    //  本地格挡动画 / 发包
    // ============================================================

    private void syncLocalBlock() {
        if (mc.thePlayer == null) return;
        ItemStack held = mc.thePlayer.getHeldItem();
        if (held == null || !(held.getItem() instanceof ItemSword)) return;
        if (mc.thePlayer.getItemInUse() != held || mc.thePlayer.getItemInUseCount() <= 1) {
            mc.thePlayer.setItemInUse(held, held.getMaxItemUseDuration());
        }
        localBlock = true;
    }

    private void clearLocalBlock() {
        if (!localBlock) return;
        localBlock = false;
        if (mc.thePlayer == null) return;
        ItemStack using = mc.thePlayer.getItemInUse();
        if (using != null && using.getItem() instanceof ItemSword) {
            mc.thePlayer.clearItemInUse();
        }
    }

    /** 走事件总线的普通发包（攻击包等，与 NightX 的 addToSendQueue 行为一致）。 */
    private void sendPacket(Packet<?> packet) {
        if (mc.getNetHandler() != null) {
            mc.getNetHandler().addToSendQueue(packet);
        }
    }

    /** 免事件直发（位置包 / 挥手 / 格挡包，对应 NightX 的 PacketUtils.sendPacketNoEvent）。 */
    private void sendPacketNoEvent(Packet<?> packet) {
        if (mc.getNetHandler() != null && mc.getNetHandler().getNetworkManager() != null) {
            mc.getNetHandler().getNetworkManager().sendPacketNoEvent(packet);
        }
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    /** 一次出手的留存记录：用于命中判定与 Debug 的 miss 归因。 */
    private static final class AttackRecord {
        final EntityLivingBase target;
        final Vec3 predictedPos;
        final long time;
        final int pathSize;
        final double targetSpeedAtHit;

        AttackRecord(EntityLivingBase target, Vec3 predictedPos, long time, int pathSize, double targetSpeedAtHit) {
            this.target = target;
            this.predictedPos = predictedPos;
            this.time = time;
            this.pathSize = pathSize;
            this.targetSpeedAtHit = targetSpeedAtHit;
        }
    }
}
