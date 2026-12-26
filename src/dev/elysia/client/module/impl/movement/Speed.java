package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.Priority;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.event.events.MoveEvent;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.event.events.StrafeEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.notification.NotificationManager;
import dev.elysia.client.util.player.MovementUtils;
import net.minecraft.init.Blocks;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.potion.Potion;
import net.minecraft.util.BlockPos;

/**
 * Speed —— 移植自 Tenacity（Watchdog / Strafe / Matrix / HurtTime / Vanilla / BHop /
 * Verus / Viper / Vulcan / Zonecraft / Heatseeker / Mineland）。
 *
 * <p>事件映射：Tenacity {@code PlayerMoveUpdateEvent} → Elysia {@link StrafeEvent}
 * （moveFlying 阶段，支持 yaw/friction/applyMotion）；{@code MoveEvent} 已成为可写位移事件。
 * 末尾调用 {@link TargetStrafe#strafe(MoveEvent)} 接入 Elysia 现有的绕目标逻辑。
 */
public class Speed extends Module {

    public static final Speed INSTANCE = new Speed();

    public final Dropdown mode = new Dropdown("Mode", "Watchdog",
            "Watchdog", "Strafe", "Matrix", "HurtTime", "Vanilla", "BHop",
            "Verus", "Viper", "Vulcan", "Zonecraft", "Heatseeker", "Mineland");
    public final Dropdown watchdogMode = new Dropdown("Watchdog Mode", "Hop",
            "Hop", "Dev", "Low Hop", "Ground");
    public final Dropdown verusMode = new Dropdown("Verus Mode", "Normal", "Low", "Normal");
    public final Dropdown viperMode = new Dropdown("Viper Mode", "Normal", "High", "Normal");
    public final Switch autoDisable = new Switch("Auto Disable", "Disable on lagback", false);
    public final Slider groundSpeed = new Slider("Ground Speed", 2f, 1f, 5f, 0.1f);
    public final Slider timer = new Slider("Timer", 1f, 1f, 5f, 0.1f);
    public final Slider vanillaSpeed = new Slider("Speed", 1f, 1f, 10f, 0.1f);

    private final TimerUtil timerUtil = new TimerUtil();
    private double speed, lastDist, moveSpeed;
    private int stage, inAirTicks;
    private boolean strafe, wasOnGround;

    private Speed() {
        super("Speed", Category.MOVEMENT);
        initialize();
    }

    @Override
    public String getSuffix() {
        return mode.getMode();
    }

    @Override
    protected void onEnable() {
        speed = 1.5d;
        timerUtil.reset();
        if (mc.thePlayer != null) {
            wasOnGround = mc.thePlayer.onGround;
        }
        inAirTicks = 0;
        moveSpeed = 0d;
        stage = 0;
        strafe = false;
    }

    @Override
    protected void onDisable() {
        mc.timer.timerSpeed = 1f;
        if (mc.thePlayer != null) {
            mc.thePlayer.motionX = 0d;
            mc.thePlayer.motionZ = 0d;
        }
    }

    /** 前置阻塞：搭桥时不插手移动。 */
    private boolean blocked() {
        return mc.thePlayer == null || mc.theWorld == null
                || Scaffold.INSTANCE.isEnabled() || TellyBridge.INSTANCE.isEnabled();
    }

    @Event
    public void onMotion(MotionEvent e) {
        if (blocked() || e.getState() != EventState.PRE) return;

        mc.timer.timerSpeed = timer.getValue();
        lastDist = Math.hypot(mc.thePlayer.posX - mc.thePlayer.prevPosX,
                mc.thePlayer.posZ - mc.thePlayer.prevPosZ);

        switch (mode.getMode()) {
            case "Watchdog":
                switch (watchdogMode.getMode()) {
                    case "Hop":
                    case "Low Hop":
                    case "Dev":
                        if (MovementUtils.isMoving() && mc.thePlayer.fallDistance < 1f && mc.thePlayer.onGround) {
                            mc.thePlayer.jump();
                        }
                        break;
                    default:
                        break;
                }
                break;
            case "Heatseeker":
                if (mc.thePlayer.onGround) {
                    if (timerUtil.hasTimeElapsed(300L, true)) {
                        strafe = !strafe;
                    }
                    if (strafe) {
                        MovementUtils.setSpeed(1.5d);
                    }
                }
                break;
            case "Mineland":
                stage++;
                if (stage == 1) mc.thePlayer.motionY = 0.2d;
                if (mc.thePlayer.onGround && stage > 1) MovementUtils.setSpeed(0.5d);
                if (stage % 14 == 0) stage = 0;
                break;
            case "Vulcan":
                if (mc.thePlayer.onGround) {
                    if (MovementUtils.isMoving()) {
                        mc.thePlayer.jump();
                        MovementUtils.setSpeed(MovementUtils.getBaseMoveSpeed() * 1.6d);
                        inAirTicks = 0;
                    }
                } else {
                    inAirTicks++;
                    if (inAirTicks == 1) {
                        MovementUtils.setSpeed(MovementUtils.getBaseMoveSpeed() * 1.16d);
                    }
                }
                break;
            case "Zonecraft":
                if (mc.thePlayer.onGround) {
                    mc.thePlayer.jump();
                    MovementUtils.setSpeed(MovementUtils.getBaseMoveSpeed() * 1.8d);
                    stage = 0;
                } else {
                    if (stage == 0 && !mc.thePlayer.isCollidedHorizontally) {
                        mc.thePlayer.motionY = -0.4d;
                    }
                    stage++;
                }
                break;
            case "Matrix":
                if (MovementUtils.isMoving()) {
                    if (mc.thePlayer.onGround && mc.thePlayer.motionY < 0.003d) {
                        mc.thePlayer.jump();
                        mc.timer.timerSpeed = 1.0f;
                    }
                    if (mc.thePlayer.motionY > 0.003d) {
                        mc.thePlayer.motionX *= speed;
                        mc.thePlayer.motionZ *= speed;
                        mc.timer.timerSpeed = 1.05f;
                    }
                    speed = 1.0012d;
                }
                break;
            case "HurtTime":
                if (MovementUtils.isMoving()) {
                    double factor = mc.thePlayer.hurtTime <= 0 ? 1.001d : 1.0294d;
                    mc.thePlayer.motionX *= factor;
                    mc.thePlayer.motionZ *= factor;
                    if (mc.thePlayer.onGround && mc.thePlayer.motionY < 0.003d) {
                        mc.thePlayer.jump();
                    }
                }
                break;
            case "Vanilla":
                if (MovementUtils.isMoving()) {
                    MovementUtils.setSpeed(vanillaSpeed.getValue() / 4d);
                }
                break;
            case "BHop":
                if (MovementUtils.isMoving()) {
                    MovementUtils.setSpeed(vanillaSpeed.getValue() / 4d);
                    if (mc.thePlayer.onGround) {
                        mc.thePlayer.jump();
                    }
                }
                break;
            case "Verus":
                switch (verusMode.getMode()) {
                    case "Low":
                        if (MovementUtils.isMoving()) {
                            if (mc.thePlayer.onGround) {
                                mc.thePlayer.jump();
                                wasOnGround = true;
                            } else if (wasOnGround) {
                                if (!mc.thePlayer.isCollidedHorizontally) {
                                    mc.thePlayer.motionY = -0.0784000015258789d;
                                }
                                wasOnGround = false;
                            }
                            MovementUtils.setSpeed(0.33d);
                        } else {
                            mc.thePlayer.motionX = mc.thePlayer.motionZ = 0d;
                        }
                        break;
                    case "Normal":
                    default:
                        if (MovementUtils.isMoving()) {
                            if (mc.thePlayer.onGround) {
                                mc.thePlayer.jump();
                                MovementUtils.setSpeed(0.48d);
                            } else {
                                MovementUtils.setSpeed(MovementUtils.getSpeed());
                            }
                        } else {
                            MovementUtils.setSpeed(0d);
                        }
                        break;
                }
                break;
            case "Viper":
                if (mc.thePlayer.onGround) {
                    mc.thePlayer.motionY = "High".equals(viperMode.getMode()) ? 0.7d : 0.42d;
                }
                MovementUtils.setSpeed(MovementUtils.getBaseMoveSpeed() * 1.2d);
                break;
            case "Strafe":
                if (MovementUtils.isMoving()) {
                    if (mc.thePlayer.onGround) {
                        mc.thePlayer.jump();
                    } else {
                        MovementUtils.setSpeed(MovementUtils.getSpeed());
                    }
                }
                break;
            default:
                break;
        }
    }

    @Event
    public void onMove(MoveEvent e) {
        if (blocked()) return;

        if ("Watchdog".equals(mode.getMode())) {
            switch (watchdogMode.getMode()) {
                case "Ground":
                    strafe = !strafe;
                    if (mc.thePlayer.onGround && MovementUtils.isMoving()
                            && mc.theWorld.getBlockState(new BlockPos(
                                    mc.thePlayer.posX + e.getX(), mc.thePlayer.posY,
                                    mc.thePlayer.posZ + e.getZ())).getBlock() == Blocks.air
                            && !mc.thePlayer.isCollidedHorizontally) {
                        if (strafe || groundSpeed.getValue() >= 1.6f) {
                            mc.thePlayer.sendQueue.addToSendQueue(
                                    new C03PacketPlayer.C04PacketPlayerPosition(
                                            mc.thePlayer.posX + e.getX(), mc.thePlayer.posY,
                                            mc.thePlayer.posZ + e.getZ(), true));
                        }
                        e.setSpeed(MovementUtils.getBaseMoveSpeed() * groundSpeed.getValue());
                    }
                    break;
                case "Low Hop":
                    if (MovementUtils.isMoving()) {
                        if (mc.thePlayer.onGround) {
                            inAirTicks = 0;
                        } else {
                            inAirTicks++;
                        }
                        if (inAirTicks == 5) {
                            e.setY(mc.thePlayer.motionY = -0.19d);
                        }
                    }
                    break;
                default:
                    break;
            }
        }

        // ★ 接入 Elysia 现有 TargetStrafe：在 MoveEvent 阶段改写绕行方向
        TargetStrafe.INSTANCE.strafe(e);
    }

    /** 对应 Tenacity 的 PlayerMoveUpdateEvent（moveFlying 阶段）。 */
    @Event(Priority.HIGH)
    public void onStrafe(StrafeEvent e) {
        if (blocked() || e.isCancelled()) return;
        if (!"Watchdog".equals(mode.getMode())) return;
        String wd = watchdogMode.getMode();
        if (!"Hop".equals(wd) && !"Dev".equals(wd) && !"Low Hop".equals(wd)) return;
        if (mc.thePlayer.fallDistance >= 1f || mc.thePlayer.isPotionActive(Potion.jump)) return;

        if (MovementUtils.isMoving()) {
            switch (wd) {
                case "Low Hop":
                case "Hop":
                    if (mc.thePlayer.onGround) {
                        speed = 1.5d;
                    }
                    speed -= 0.025d;
                    e.applyMotion(MovementUtils.getBaseMoveSpeed() * speed, 0.55f);
                    break;
                case "Dev":
                    if (mc.thePlayer.onGround) {
                        moveSpeed = MovementUtils.getBaseMoveSpeed() * 2.1475d * 0.76d;
                        wasOnGround = true;
                    } else if (wasOnGround) {
                        moveSpeed = lastDist - 0.81999d * (lastDist - MovementUtils.getBaseMoveSpeed());
                        moveSpeed /= 0.91d;
                        wasOnGround = false;
                    } else {
                        moveSpeed -= TargetStrafe.INSTANCE.canStrafe()
                                ? lastDist / 100.0d : lastDist / 150.0d;
                    }
                    if (mc.thePlayer.isInWater() || mc.thePlayer.isInLava()) {
                        speed = MovementUtils.getBaseMoveSpeed() * 0.25d;
                    } else {
                        speed = Math.max(moveSpeed, MovementUtils.getBaseMoveSpeed());
                    }
                    e.applyMotion(speed, 0.6f);
                    break;
                default:
                    break;
            }
        } else {
            e.applyMotion(0d, 0f);
        }
    }

    @Event(Priority.HIGH)
    public void onPacket(PacketEvent e) {
        if (e.getType() != dev.elysia.client.event.PacketType.RECEIVE) return;
        if (!(e.getPacket() instanceof S08PacketPlayerPosLook) || !autoDisable.getValue()) return;
        boolean worldChange = mc.thePlayer == null || mc.thePlayer.ticksExisted < 5;
        NotificationManager.INSTANCE.sendWarn("Flag Detector",
                "Speed disabled due to " + (worldChange ? "world change" : "lagback"), 1500f);
        setEnabled(false);
    }

    /** 供其他模块查询是否应阻止跳跃（Tenacity 兼容接口）。 */
    public boolean shouldPreventJumping() {
        return isEnabled() && MovementUtils.isMoving()
                && !("Watchdog".equals(mode.getMode()) && "Ground".equals(watchdogMode.getMode()));
    }
}
