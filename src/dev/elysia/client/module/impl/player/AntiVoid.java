package dev.elysia.client.module.impl.player;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.event.events.WorldEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.movement.Scaffold;
import dev.elysia.client.module.setting.Slider;
import net.minecraft.block.Block;
import net.minecraft.block.BlockAir;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;

/**
 * AntiVoid —— 移植自 Novoline，改为每 tick 直接检测脚下虚空并拉回。
 *
 * <p>机制：
 * <ul>
 *   <li>站在地面时，持续把当前位置记为安全落脚点；</li>
 *   <li>每 tick 扫描玩家脚下 {@link #scanDistance} 格，若范围内没有任何方块、
 *       且玩家正在下落（motionY &lt; 0），就 {@code setPosition} 拉回最后的安全落脚点；</li>
 *   <li>Scaffold 开启时交给它自己处理，避免和搭桥冲突。</li>
 * </ul>
 *
 * <p>不做 blink / 缓存包，本地直接拉回，下一 tick 自然把新坐标同步给服务器。
 */
public class AntiVoid extends Module {

    public static final AntiVoid INSTANCE = new AntiVoid();

    /** 扫描脚下多少格；这个范围内没有任何方块就判定为虚空并拉回。 */
    public final Slider scanDistance = new Slider("Scan Distance", 10f, 3f, 30f, 1f,
            "Scan this many blocks below; pull back if none is solid");

    private double x, y, z;
    private boolean hasSafe;

    private AntiVoid() {
        super("AntiVoid", Category.PLAYER);
        initialize();
    }

    @Event
    public void onUpdate(UpdateEvent event) {
        if (!canBegin()) return;
        if (mc.thePlayer == null || mc.theWorld == null || mc.thePlayer.isDead) return;
        // 飞行 / 创造模式本来就不会掉虚空，别去干预
        if (mc.thePlayer.capabilities.isFlying || mc.thePlayer.capabilities.isCreativeMode) return;

        // 站地面：持续更新安全落脚点
        if (mc.thePlayer.onGround) {
            x = mc.thePlayer.posX;
            y = mc.thePlayer.posY;
            z = mc.thePlayer.posZ;
            hasSafe = true;
            return;
        }

        // 下落中：脚下扫描距离内没有任何方块 → 拉回
        if (hasSafe && mc.thePlayer.motionY < 0 && !isBlockUnder(scanDistance.getValue().intValue())) {
            if (scaffoldEnabled()) return;
            mc.thePlayer.setPosition(x, y, z);
            mc.thePlayer.motionX = 0;
            mc.thePlayer.motionY = 0;
            mc.thePlayer.motionZ = 0;
        }
    }

    @Event
    public void onWorld(WorldEvent event) {
        reset();
    }

    @Override
    protected void onDisable() {
        reset();
    }

    public void reset() {
        hasSafe = false;
    }

    /** Scaffold 开启时交给它自己处理，避免和搭桥冲突。 */
    private boolean scaffoldEnabled() {
        Scaffold s = Scaffold.INSTANCE;
        return s != null && s.isEnabled();
    }

    /** 玩家脚下 range 格内是否有非空气方块。 */
    private boolean isBlockUnder(int range) {
        int bx = MathHelper.floor_double(mc.thePlayer.posX);
        int by = MathHelper.floor_double(mc.thePlayer.posY);
        int bz = MathHelper.floor_double(mc.thePlayer.posZ);
        for (int i = 1; i <= range; i++) {
            Block block = mc.theWorld.getBlockState(new BlockPos(bx, by - i, bz)).getBlock();
            if (block != null && !(block instanceof BlockAir)) return true;
        }
        return false;
    }
}
