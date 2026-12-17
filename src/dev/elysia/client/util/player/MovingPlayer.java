package dev.elysia.client.util.player;

import dev.elysia.client.util.Util;
import lombok.Getter;
import net.minecraft.entity.EntityLivingBase;

/**
 * 移动实体（玩家/生物）位置预测工具。
 *
 * <p>用最近一 tick 的实际位移速度来外推未来位置：
 * <ul>
 *   <li>地面目标：水平速度保持不变（客户端每 tick 都在用移动输入加速，忽略摩擦衰减），竖直方向贴地不动；</li>
 *   <li>空中目标：水平速度每 tick 乘 0.91（空气阻力），竖直方向模拟重力 0.08、阻力 0.98；</li>
 *   <li>速度优先取 {@code pos - lastTickPos}（远程玩家在客户端 interpolate 也能拿到真实位移），
 *       为零时退回 {@code entity.motion}；单 tick 位移过大（传送/瞬移）视为静止，避免预测飞到天边。</li>
 * </ul>
 *
 * <p>用法与 {@link FallingPlayer} 一致：构造后循环调 {@link #tick()} 或 {@link #calculate(int)}，
 * 用 {@link #getX()}/{@link #getY()}/{@link #getZ()} 读预测位置（传入实体的坐标是 posX/Y/Z 绝对值）。
 */
public class MovingPlayer extends Util {

    @Getter
    private double x;
    @Getter
    private double y;
    @Getter
    private double z;
    @Getter
    private double motionX;
    @Getter
    private double motionY;
    @Getter
    private double motionZ;

    private final boolean onGround;

    private static final double GRAVITY = 0.08D;
    private static final double DRAG_Y = 0.98D;
    private static final double DRAG_AIR_XZ = 0.91D;
    /** 单 tick 位移超过这个值认为发生了传送/数据包抖动，不再外推该速度。 */
    private static final double MAX_TRUSTED_STEP = 3.0D;

    public MovingPlayer(EntityLivingBase entity) {
        this.x = entity.posX;
        this.y = entity.posY;
        this.z = entity.posZ;

        double vx = entity.posX - entity.lastTickPosX;
        double vy = entity.posY - entity.lastTickPosY;
        double vz = entity.posZ - entity.lastTickPosZ;
        if (vx == 0.0D && vy == 0.0D && vz == 0.0D) {
            vx = entity.motionX;
            vy = entity.motionY;
            vz = entity.motionZ;
        }
        // 传送 / 刚生成 / 数据包抖动造成的离谱位移不作为速度。
        if (vx * vx + vy * vy + vz * vz > MAX_TRUSTED_STEP * MAX_TRUSTED_STEP) {
            vx = 0.0D;
            vy = 0.0D;
            vz = 0.0D;
        }
        this.motionX = vx;
        this.motionY = vy;
        this.motionZ = vz;
        this.onGround = entity.onGround;
    }

    public MovingPlayer(double x, double y, double z, double motionX, double motionY, double motionZ, boolean onGround) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.motionX = motionX;
        this.motionY = motionY;
        this.motionZ = motionZ;
        this.onGround = onGround;
    }

    /** 向前模拟一 tick。 */
    public void tick() {
        if (onGround && motionY <= 0.0D) {
            // 贴地跑动：水平速度视为输入持续维持，竖直方向不下沉
            x += motionX;
            z += motionZ;
            motionY = 0.0D;
            return;
        }
        x += motionX;
        y += motionY;
        z += motionZ;
        motionX *= DRAG_AIR_XZ;
        motionZ *= DRAG_AIR_XZ;
        motionY = (motionY - GRAVITY) * DRAG_Y;
    }

    public void calculate(int ticks) {
        for (int i = 0; i < ticks; i++) {
            tick();
        }
    }
}
