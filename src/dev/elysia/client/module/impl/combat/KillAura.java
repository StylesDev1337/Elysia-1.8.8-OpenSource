package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.event.events.WorldEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.client.MathUtil;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.rotation.RayCastUtil;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import lombok.Getter;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.util.MovingObjectPosition;
import org.apache.commons.lang3.RandomUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class KillAura extends Module {
    public static final KillAura INSTANCE = new KillAura();

    public final Dropdown mode = new Dropdown("Mode", "Single", "Single", "Switch");

    public final Slider switchDelay = new Slider("Switch Delay", 0f, 0f, 1000f, 1f);

    public final Dropdown attackMode = new Dropdown("CPS Mode", "Tick", "Tick", "Delay", "Hurttime");

    public final Dropdown sortMode = new Dropdown("Priority", "Distance", "Distance", "Health");

    public final Slider minCps = new Slider("Min CPS", 8f, 1f, 20f, 1f);
    public final Slider maxCps = new Slider("Max CPS", 12f, 1f, 20f, 1f);

    public final Slider minRange = new Slider("Min Range", 3f, 3f, 6f, 0.01f);
    public final Slider maxRange = new Slider("Max Range", 3f, 3f, 6f, 0.01f);
    public final Slider wallRange = new Slider("Wall Range", 3f, 0f, 6f, 0.01f);

    public final Dropdown autoBlock = new Dropdown("Auto Block", "Grim", "OFF", "Fake", "Grim");

    public final Switch autoBlockTkFix = new Switch("ThePit Fix", "", false);

    public final Slider blockRange = new Slider("Block Range", 5f, 0f, 8f, 0.01f);
    public final Slider discoverRange = new Slider("Discover Range", 5f, 0f, 8f, 0.01f);

    public final Dropdown rotationMode = new Dropdown("Rotation Mode", "Normal", "Normal", "Smooth");

    public final Slider minRotationSpeed = new Slider("Min Rotation Speed", 180f, 0f, 180f, 0.1f);
    public final Slider maxRotationSpeed = new Slider("Max Rotation Speed", 180f, 0f, 180f, 0.1f);

    public final Switch silentRotation = new Switch("Silent Rotation", "", true);
    public final Switch multi = new Switch("Multi Raycast", "", true);
    public final Switch sprint = new Switch("Sprint", "", true);
    public final Switch keepSprint = new Switch("Keep Sprint", "Keep sprinting while attacking", true);

    @Getter
    public List<EntityLivingBase> targets = new ArrayList<>();
    public List<EntityLivingBase> discoveredTargets;
    @Getter
    public EntityLivingBase target;
    public int targetIndex = -1;
    public final TimerUtil switchTimer = new TimerUtil();
    private final TimerUtil cpsTimer = new TimerUtil();
    private long cpsDelay = 0;
    private int lastCPSMin = 0, lastCPSMax = 0;
    private final TimerUtil enableSprintTimer = new TimerUtil();

    public boolean blocking = false, shouldBlock, serverSideBlocking;

    public KillAura() {
        super("KillAura", Category.COMBAT);
        // 两个 CPS 滑块独立拖动时可能出现 Min > Max（例如 Min 拖到 20、Max 还是 12），
        // 直接丢给 RandomUtils.nextDouble 会因 start > end 抛异常并让 Ticking entity 崩溃。
        // 这里让两者互相约束，始终保持 Min <= Max。
        minCps.onChange(v -> {
            if (maxCps != null && v.floatValue() > maxCps.getValue()) {
                maxCps.setValue(v.floatValue());
            }
        });
        maxCps.onChange(v -> {
            if (minCps != null && v.floatValue() < minCps.getValue()) {
                minCps.setValue(v.floatValue());
            }
        });
        initialize();
    }

    /** Selected gap between switches, in milliseconds. */
    public long switchDelayMs() {
        return switchDelay.getValue().intValue();
    }

    /** Selected rotation style. */
    public String rotationModeName() {
        return rotationMode.getMode();
    }

    /** Selected auto-block mode. */
    public String autoBlockMode() {
        return autoBlock.getMode();
    }

    /** Selected CPS mode. */
    public String attackModeName() {
        return attackMode.getMode();
    }

    /** Selected target priority. */
    public String sortModeName() {
        return sortMode.getMode();
    }

    /** Whether the "Switch" targeting mode is selected. */
    public boolean isSwitchMode() {
        return "Switch".equals(mode.getMode());
    }

    @Override
    protected void onEnable() {
        this.blocking = false;
    }

    @Override
    protected void onDisable() {
        enableSprintTimer.reset();
        this.stopBlock();
        if (this.targets != null) {
            this.targets.clear();
        }
        this.target = null;
    }

    @Event
    public void onWorld(WorldEvent e) {
        this.setEnabled(false);
    }

    public void updateRotation(Rotation rotation) {
        if (this.silentRotation.getValue()) {
            RotationUtil.setTargetRotation(rotation, 2);
        } else {
            rotation.apply();
        }
    }

    public void preBlock() {
        if (!canBlock()) {
            this.blocking = false;
            this.stopBlock();
            return;
        }
        if (mc.getNetHandler() == null) return;
        this.blocking = true;

        if ("Grim".equals(autoBlockMode())) {
            ItemStack held = mc.thePlayer.getHeldItem();
            if (held != null) {
                mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, held);
            }
        }
    }

    private boolean rotateTo(EntityLivingBase target, float range, float wallRange) {
        Rotation targetRotation = RotationUtil.calculate(target, range, wallRange, 1F, 1F);
        if (targetRotation == null) {
            targetRotation = RotationUtil.toRotation(
                    target.getPositionEyes(1F).addVector(0, -0.2, 0), 1F
            );
            this.updateRotation(targetRotation);
            return false;
        }
        float speed = MathUtil.getRandomInRange(minRotationSpeed.getValue().floatValue(), maxRotationSpeed.getValue().floatValue());
        Rotation rotation = RotationUtil.turn(targetRotation, rotationModeName(), speed);
        this.updateRotation(rotation);
        return true;
    }

    @Event
    public void onUpdate(UpdateEvent event) {
        if (mc.thePlayer == null) return;
        ItemStack slot0 = mc.thePlayer.inventory.getStackInSlot(0);
        if (slot0 != null && slot0.getItem() == Items.nether_star) {
            target = null;
            return;
        }

        float autoBlockRange = blockRange.getValue().floatValue();
        shouldBlock = !this.getTargets(autoBlockRange).isEmpty();
        if (!shouldBlock) {
            this.stopBlock();
        }

        if (shouldBlock) {
            this.preBlock();
        }
        float range = MathUtil.getRandomInRange(minRange.getValue().floatValue(), maxRange.getValue().floatValue());
        float wallRange = this.wallRange.getValue().floatValue();
        if (!this.canAttack()) return;

        if (!mc.thePlayer.isEntityAlive() || mc.thePlayer.getHealth() <= 0) {
            this.close();
            if (!this.isEnabled()) return;
        }

        int currentMinCps = minCps.getValue().intValue();
        int currentMaxCps = maxCps.getValue().intValue();
        if (currentMinCps != this.lastCPSMin || currentMaxCps != this.lastCPSMax) {
            this.lastCPSMin = currentMinCps;
            this.lastCPSMax = currentMaxCps;
            this.resetCPS();
        }

        float discoverRange = this.discoverRange.getValue().floatValue();
        this.targets = getTargets(Math.max(range + 1F, discoverRange), sortModeName());

        if (targets.isEmpty()) {
            return;
        }

        if (target != null && !Target.isTarget(target)) {
            target = null;
        }

        if (isSwitchMode()) {
            if (target == null || !targets.contains(target)) {
                targetIndex = 0;
                target = targets.get(targetIndex);
                switchTimer.reset();
            } else {
                targetIndex = targets.indexOf(target);
            }

            boolean result = false;
            if (RotationUtil.calculate(target, range, wallRange, 1F, 1F) == null || switchTimer.hasReached(switchDelayMs())) {
                switchTimer.reset();
                int trial = 0;
                while (trial < targets.size()) {
                    targetIndex += 1;
                    trial++;
                    if (targetIndex == targets.size()) {
                        targetIndex = 0;
                    }
                    if (targets.get(targetIndex) == target) continue;
                    if (this.rotateTo(targets.get(targetIndex), range, wallRange)) {
                        target = targets.get(targetIndex);
                        result = true;
                        break;
                    }
                }
            }
            if (!result) {
                this.rotateTo(target, range, wallRange);
            }
        } else {
            targetIndex = -1;
            target = null;
            for (int i = 0; i < targets.size(); i++) {
                if (this.rotateTo(targets.get(i), range, wallRange)) {
                    targetIndex = i;
                    target = targets.get(i);
                    break;
                }
            }
        }

        if (!sprint.getValue()) {
            if (target == null)
                mc.thePlayer.setSprinting(false);
        }
    }

    public void tryAttack(EntityLivingBase target, float range, float wallRange) {
        if (multi.getValue()) {
            List<MovingObjectPosition> results = rayCastListAny(wallRange, true);
            if (results.isEmpty()) {
                results = rayCastListAny(range, false);
            }
            for (MovingObjectPosition result : results) {
                Entity entity = result.entityHit;
                if (entity == null) continue;
                if (Target.isTarget(entity)) {
                    this.attack((EntityLivingBase) entity);
                }
            }
            return;
        }

        // 两段射线（穿墙/不穿墙），每段用 predict=1（瞄准时校验的预测盒）与
        // predict=0（当前盒）各射一次：瞄准按预测盒算，旧实现只查当前盒，
        // 移动目标下会出现"旋转已到位却不攻击"的丢刀。
        if (attackIfHit(target, wallRange, true)) return;
        attackIfHit(target, range, false);
    }

    /** 每个距离段对 predict=1 / predict=0 各射一次，命中目标就打。 */
    private boolean attackIfHit(EntityLivingBase target, double r, boolean throughWall) {
        MovingObjectPosition hit = RayCastUtil.rayCast(
                RotationUtil.serverRotation, r, 0F, mc.thePlayer, throughWall, 1F, 1F);
        if (matchesTarget(hit, target)) {
            this.attack((EntityLivingBase) hit.entityHit);
            return true;
        }
        hit = RayCastUtil.rayCast(
                RotationUtil.serverRotation, r, 0F, mc.thePlayer, throughWall, 0F, 1F);
        if (matchesTarget(hit, target)) {
            this.attack((EntityLivingBase) hit.entityHit);
            return true;
        }
        return false;
    }

    private List<MovingObjectPosition> rayCastListAny(double r, boolean throughWall) {
        List<MovingObjectPosition> results = RayCastUtil.rayCastList(
                RotationUtil.serverRotation, r, 0F, mc.thePlayer, throughWall, 1F, 1F);
        if (results.isEmpty()) {
            results = RayCastUtil.rayCastList(
                    RotationUtil.serverRotation, r, 0F, mc.thePlayer, throughWall, 0F, 1F);
        }
        return results;
    }

    private boolean matchesTarget(MovingObjectPosition hit, EntityLivingBase target) {
        if (hit == null || hit.entityHit == null) return false;
        if (hit.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY) return false;
        return hit.entityHit == target
                || (Target.isTarget(hit.entityHit) && isSwitchMode());
    }

    public void attack(EntityLivingBase target) {
        if (target == null || target.getHealth() <= 0 || !target.isEntityAlive()) {
            return;
        }

        // 服务器校验（NetHandlerPlayServer.processUseEntity）：看得见 distSq<36(6格)，
        // 看不见只认 <9(3格)。超距的 C02 会被静默丢弃 —— 挥刀但不掉血（空刀）。
        // 沿边留 0.5 格余量抵消客户端/服务端位置不同步。
        boolean visible = mc.thePlayer.canEntityBeSeen(target);
        double reachSq = visible ? 35.5D : 8.5D;
        if (target.getDistanceSqToEntity(mc.thePlayer) >= reachSq) {
            return;
        }

        switch (attackModeName()) {
            case "Delay":
                if (!cpsTimer.hasReached(cpsDelay)) return;
                break;
            case "Hurttime":
                if (target.hurtTime > 6 && mc.thePlayer.fallDistance < 0.2D) return;
                break;
            case "Tick":
        }

        this.preAttack();

        mc.playerController.attackEntity(mc.thePlayer, target);

        if ("Grim".equals(autoBlockMode()) && autoBlockTkFix.getValue()) {
            mc.getNetHandler().getNetworkManager().sendPacket(
                    new C08PacketPlayerBlockPlacement(mc.thePlayer.getHeldItem()));
        }

        this.postAttack();

        this.resetCPS();
    }

    public void resetCPS() {
        float min = minCps.getValue();
        float max = maxCps.getValue();
        // 兜底：无论配置/旧数据/界面怎么改，都保证参数合法（非 NaN 且 min <= max）。
        if (Float.isNaN(min) || Float.isInfinite(min)) min = 8f;
        if (Float.isNaN(max) || Float.isInfinite(max)) max = 12f;
        if (min > max) {
            float swap = min;
            min = max;
            max = swap;
        }
        cpsDelay = (long) (1000 / Math.max(1, RandomUtils.nextDouble(min, max)));
        cpsTimer.reset();
    }

    public void preAttack() {
        mc.thePlayer.swingItem();
    }

    public void postAttack() {
    }

    public void postBlock() {
        if (!canBlock()) return;
        if (mc.getNetHandler() == null) return;
        switch (autoBlockMode()) {
            case "Fake":
                this.blocking = true;
                break;
            case "Grim":
                this.blocking = true;
                break;
        }
    }

    private boolean canAttack() {
        return (!mc.thePlayer.isUsingItem()
                || mc.thePlayer.getHeldItem() != null && mc.thePlayer.getHeldItem().getItem() instanceof ItemSword);
    }

    private boolean canBlock() {
        ItemStack held = mc.thePlayer.getHeldItem();
        return held != null
                && held.getItem() instanceof ItemSword
                && !"OFF".equals(autoBlockMode());
    }

    private void stopBlock() {
        this.blocking = false;
        // 清掉 preBlock(Grim sendUseItem) 设置的客户端假使用状态。
        // 剑的使用时长是 72000 tick，不清的话 isUsingItem() 永远为 true：
        // 格挡姿势卡住 + 每帧触发 SlowDownEvent（配合 NoSlow 会斜向自动走）。
        // 只在玩家没有真实按住右键时清，避免打断手动格挡/吃东西。
        if (mc.thePlayer != null && mc.thePlayer.isUsingItem()
                && !org.lwjgl.input.Mouse.isButtonDown(1)
                && !mc.gameSettings.keyBindUseItem.isKeyDown()) {
            mc.thePlayer.clearItemInUse();
        }
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (mc.thePlayer == null) return;
        if (!this.canAttack()) return;

        try {
            float range = (float) MathUtil.getRandomInRange(minRange.getValue().floatValue(), maxRange.getValue().floatValue());
            float wallRange = this.wallRange.getValue().floatValue();
            if (event.getState() == EventState.POST) {
                this.tryAttack(target, range, wallRange);
            }
        } finally {
            if (shouldBlock && event.getState() == EventState.POST) {
                this.postBlock();
            }
        }
    }

    public static List<EntityLivingBase> getTargets(float range) {
        final double rangeSq = range * range;
        return mc.theWorld.loadedEntityList
                .stream()
                .filter(entity -> entity instanceof EntityLivingBase)
                .filter(Entity::isEntityAlive)
                .map(entity -> (EntityLivingBase) entity)
                .filter(Target::isTarget)
                .filter(entityLivingBase -> mc.thePlayer.getDistanceSq(
                        entityLivingBase.posX, entityLivingBase.posY, entityLivingBase.posZ) <= rangeSq)
                .filter(entityLivingBase -> RotationUtil.calculate(entityLivingBase, range, INSTANCE.wallRange.getValue().floatValue(), 1F, 1F) != null)
                .sorted(Comparator.comparingDouble(entity -> mc.thePlayer.getDistanceSq(
                        entity.posX, entity.posY, entity.posZ)))
                .collect(Collectors.toList());
    }

    public static List<EntityLivingBase> getTargets(float range, String mode) {
        final double rangeSq = range * range;
        Stream<EntityLivingBase> targetsStream = mc.theWorld.loadedEntityList
                .stream()
                .filter(entity -> entity instanceof EntityLivingBase)
                .filter(Entity::isEntityAlive)
                .map(entity -> (EntityLivingBase) entity)
                .filter(Target::isTarget)
                .filter(entityLivingBase -> mc.thePlayer.getDistanceSq(entityLivingBase.posX, entityLivingBase.posY, entityLivingBase.posZ) <= rangeSq)
                .filter(entityLivingBase -> RotationUtil.calculate(entityLivingBase, range, INSTANCE.wallRange.getValue().floatValue(), 1F, 1F) != null);

        if ("Health".equals(mode)) {
            targetsStream = targetsStream.sorted(Comparator.comparingDouble(EntityLivingBase::getHealth));
        } else if ("Distance".equals(mode)) {
            targetsStream = targetsStream.sorted(Comparator.comparingDouble(
                    (EntityLivingBase entity) -> mc.thePlayer.getDistanceSq(
                            entity.posX, entity.posY, entity.posZ)));
        }
        return targetsStream.collect(Collectors.toList());
    }

    private void close() {
        this.setEnabled(false);
        ChatUtil.info("aura closed");
    }

    public static String getAutoBlockMode() {
        return INSTANCE.autoBlockMode();
    }

    public static boolean getBlocking() {
        return INSTANCE.isEnabled() && INSTANCE.blocking;
    }
}