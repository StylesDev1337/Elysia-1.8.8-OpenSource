package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.PacketEvent;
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
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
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
    /** 对齐 FDPClient 的 5~8 CPS 节奏，避免机械高频出刀。 */
    public final Slider cps = new Slider("CPS", 6f, 1f, 20f, 1f);
    /** 1.8 服务端攻击冷却由客户端节奏决定，连发只会多送包，默认 1。 */
    public final Slider multiPacket = new Slider("MultiPacket", 1f, 1f, 3f, 1f);
    public final Switch packetSpoofer = new Switch("PacketSpoofer", "", true);
    public final Slider maxTarget = new Slider("MaxTarget", 1f, 1f, 8f, 1f);
    /** 选目标距离；实际落点永远停在目标 SAFE_DISTANCE 格外。 */
    public final Slider range = new Slider("Range", 12f, 4f, 25f, 1f);
    public final Slider fov = new Slider("Fov", 180f, 0f, 180f, 1f);

    // ---- 发包安全预算（对齐 FDPClient InfiniteAura）----
    /**
     * NetHandlerPlayServer.processUseEntity 的 C02 判定是 6 格（36.0），视线遮挡 3 格（9.0），
     * 而玩家近战互打只有 3 格。落在 4~5 格 = 能打到对方、对方打不到你。
     */
    private static final double SAFE_DISTANCE = 4.2;
    private static final double MAX_STEP_DISTANCE = 5.0;
    private static final int MAX_PACKETS_PER_ATTACK = 20;
    private static final int MAX_PACKETS_PER_TICK = 28;
    private static final int MAX_PATH_POINTS = 10;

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
    private long lastAttackTime;
    private int packetsUsedThisTick;
    private long lastFailTime;
    private String lastFailReason;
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
        lastAttackTime = 0L;
        packetsUsedThisTick = 0;
        lastFailTime = 0L;
        lastFailReason = null;
        blockingStatus = false;
        isBlocking = false;
        attackRecords.clear();
    }

    @Override
    protected void onDisable() {
        unblockVanilla();
        isBlocking = false;
        lastAttackTime = 0L;
        packetsUsedThisTick = 0;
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
        packetsUsedThisTick = 0;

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

        // 按毫秒节流而非 tick 计数，CPS 更接近真实点击（FDP 5~8 CPS）
        int cpsValue = Math.max(1, Math.min(20, cps.getValue().intValue()));
        long interval = 1000L / cpsValue;
        if (now - lastAttackTime >= interval) {
            if (runAttack()) lastAttackTime = now;
        }
    }

    /** 服务端拉回玩家（S08）时短暂停手，避免在错误的服务端位置上继续发包。 */
    @Event
    public void onPacket(PacketEvent event) {
        if (event.getType() != PacketType.RECEIVE) return;
        if (event.getPacket() instanceof S08PacketPlayerPosLook) {
            lastAttackTime = System.currentTimeMillis() + 200L;
            lastTarget = null;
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

    private boolean runAttack() {
        if (mc.thePlayer == null || mc.theWorld == null) return false;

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
            // 刚挨打的目标处于无敌帧，强行出刀只会被吞包
            if (((EntityLivingBase) entity).hurtTime > 8) continue;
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
            return false;
        }

        // 距离升序：优先打近的，和 FDP 的 Priority=Distance 一致
        if (targets.size() > 1) {
            targets.sort(new Comparator<EntityLivingBase>() {
                @Override
                public int compare(EntityLivingBase a, EntityLivingBase b) {
                    return Float.compare(mc.thePlayer.getDistanceToEntity(a), mc.thePlayer.getDistanceToEntity(b));
                }
            });
        }

        boolean hitAny = false;
        boolean ground = mc.thePlayer.onGround;

        for (EntityLivingBase target : targets) {
            double[] predicted = calculatePredictedPos(target, 1.0f);
            double finalX = predicted[0];
            double finalY = predicted[1];
            double finalZ = predicted[2];

            double motX = target.posX - target.lastTickPosX;
            double motY = target.posY - target.lastTickPosY;
            double motZ = target.posZ - target.lastTickPosZ;
            double currentSpeed = Math.sqrt(motX * motX + motY * motY + motZ * motZ);

            ArrayList<dev.elysia.client.util.pathfinder.Vec3> rawPath = MainPathFinder.computePath(
                    new dev.elysia.client.util.pathfinder.Vec3(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ),
                    new dev.elysia.client.util.pathfinder.Vec3(finalX, finalY, finalZ));
            if (rawPath.isEmpty()) {
                reportFail("Path not found (寻路失败，已跳过攻击)");
                continue;
            }
            dev.elysia.client.util.pathfinder.Vec3 endNode = rawPath.get(rawPath.size() - 1);
            double endDist = Math.sqrt(endNode.squareDistanceTo(
                    new dev.elysia.client.util.pathfinder.Vec3(finalX, finalY, finalZ)));
            if (endDist > 1.5) {
                reportFail("Path missed target (寻路终点偏离，已跳过攻击)");
                continue;
            }

            ArrayList<Vec3> path = expandPath(rawPath, MAX_STEP_DISTANCE,
                    mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, finalX, finalY, finalZ);
            if (path == null || path.size() > MAX_PATH_POINTS) {
                reportFail("Path too long (路径过长，已跳过攻击)");
                continue;
            }

            int multiplier = Math.max(1, Math.min(3, multiPacket.getValue().intValue()));
            boolean spoofer = packetSpoofer.isEnabled() && multiplier > 1;
            int attackPackets = spoofer ? multiplier + 1 : multiplier * 2 + 2;
            int totalPackets = path.size() * 2 + attackPackets + 2;
            if (totalPackets > MAX_PACKETS_PER_ATTACK
                    || packetsUsedThisTick + totalPackets > MAX_PACKETS_PER_TICK) {
                reportFail("Packet budget exceeded (发包过多，已跳过攻击)");
                continue;
            }
            packetsUsedThisTick += totalPackets;

            // 1) 去程：走正常发包队列（与 FDP 的 addToSendQueue 一致），onGround 保持真实值
            for (Vec3 vec : path) {
                sendPacket(new C03PacketPlayer.C04PacketPlayerPosition(vec.xCoord, vec.yCoord, vec.zCoord, ground));
            }

            lastTarget = target;

            // 2) 攻击：必须免事件直发！否则 Crits 监听 C02 会插入「本地坐标」C04，
            //    把服务端玩家从目标身边瞬间拉回原地，C02 因距离超过 6 格直接被服务端吞掉。
            if (spoofer) {
                sendPacketNoEvent(new C0APacketAnimation());
                for (int i = 0; i < multiplier; i++) {
                    sendPacketNoEvent(new C02PacketUseEntity(target, C02PacketUseEntity.Action.ATTACK));
                }
            } else {
                String swingMode = swing.getMode() == null ? "normal" : swing.getMode().toLowerCase(Locale.ROOT);
                for (int i = 0; i < multiplier; i++) {
                    if (newAttack.isEnabled()) {
                        sendPacketNoEvent(new C02PacketUseEntity(target, C02PacketUseEntity.Action.ATTACK));
                    }
                    if ("normal".equals(swingMode)) {
                        mc.thePlayer.swingItem();
                    } else if ("packet".equals(swingMode)) {
                        sendPacketNoEvent(new C0APacketAnimation());
                    }
                    if (!newAttack.isEnabled()) {
                        sendPacketNoEvent(new C02PacketUseEntity(target, C02PacketUseEntity.Action.ATTACK));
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

            // 4) 回程：沿反向路径把位置包发回本地真实坐标
            for (int i = path.size() - 1; i >= 0; i--) {
                Vec3 vec = path.get(i);
                sendPacket(new C03PacketPlayer.C04PacketPlayerPosition(vec.xCoord, vec.yCoord, vec.zCoord, ground));
            }
            hitAny = true;
        }
        return hitAny;
    }

    /** 把折线压缩结果拆成每步不超过 maxStep 的安全位置序列，首尾对齐真实起点与预测落点。 */
    private static ArrayList<Vec3> expandPath(ArrayList<dev.elysia.client.util.pathfinder.Vec3> compact,
                                              double maxStep, double startX, double startY, double startZ,
                                              double endX, double endY, double endZ) {
        ArrayList<Vec3> out = new ArrayList<Vec3>();
        if (compact.isEmpty()) return out;
        Vec3 prev = new Vec3(startX, startY, startZ);
        out.add(prev);
        for (int i = 0; i < compact.size(); i++) {
            dev.elysia.client.util.pathfinder.Vec3 node = compact.get(i);
            Vec3 cur = (i == compact.size() - 1)
                    ? new Vec3(endX, endY, endZ)
                    : new Vec3(node.getX(), node.getY(), node.getZ());
            double dx = cur.xCoord - prev.xCoord;
            double dy = cur.yCoord - prev.yCoord;
            double dz = cur.zCoord - prev.zCoord;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > maxStep * 8.0) return null;
            int steps = Math.max(1, (int) Math.ceil(dist / maxStep));
            for (int s = 1; s <= steps; s++) {
                double t = (double) s / (double) steps;
                out.add(new Vec3(prev.xCoord + dx * t, prev.yCoord + dy * t, prev.zCoord + dz * t));
            }
            prev = cur;
        }
        return out;
    }

    /** 节流输出跳过原因，避免每次 UpdateEvent 刷屏。 */
    private void reportFail(String reason) {
        if (!debug.isEnabled()) return;
        long now = System.currentTimeMillis();
        if (now - lastFailTime < 1500L && reason.equals(lastFailReason)) return;
        lastFailTime = now;
        lastFailReason = reason;
        ChatUtil.info("TPAura: " + reason);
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
                // 预测最多偏 1 格：偏移太大会把落点推到服务端 6 格 C02 判定之外
                double maxDeviation = 1.0;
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

        // FDP 的核心：落点停在目标 SAFE_DISTANCE 格外（3 格近战打不到你，6 格 C02 能打到它）
        double angle = Math.atan2(mc.thePlayer.posZ - targetZ, mc.thePlayer.posX - targetX);
        double finalX = targetX + Math.cos(angle) * SAFE_DISTANCE;
        double finalY = targetY;
        double finalZ = targetZ + Math.sin(angle) * SAFE_DISTANCE;

        // 相对目标真实位置兜底夹到 5 格内，防止预测偏差导致 C02 超出服务端 6 格判定被吞
        double rdx = finalX - target.posX;
        double rdy = finalY - target.posY;
        double rdz = finalZ - target.posZ;
        double realDist = Math.sqrt(rdx * rdx + rdy * rdy + rdz * rdz);
        if (realDist > 5.0) {
            double ratio = 5.0 / realDist;
            finalX = target.posX + rdx * ratio;
            finalY = target.posY + rdy * ratio;
            finalZ = target.posZ + rdz * ratio;
        }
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
        double minY = finalY - camY;
        double maxY = finalY + targetH - camY;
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
                    finalX - camX, finalY - camY, finalZ - camZ, ghostYaw, partial);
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
