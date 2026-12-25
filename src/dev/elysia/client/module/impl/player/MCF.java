package dev.elysia.client.module.impl.player;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.player.FriendManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MovingObjectPosition;
import org.lwjgl.input.Mouse;

/**
 * MCF —— Middle Click Friend。
 *
 * <p>鼠标中键点击准星指向的玩家 → 加入/移除 Friend 列表。
 * <p>中键用 {@link Mouse#isButtonDown(int)} 轮询（2 = 中键），边沿检测避免按住一直切。
 *
 * @author Z0ne
 * @date 2026/12/19
 */
public class MCF extends Module {

    public static final MCF INSTANCE = new MCF();

    /** 上一次轮询的中键状态，用于边沿检测。 */
    private boolean middleDown = false;

    protected MCF() {
        super("MCF", Category.PLAYER);
        initialize();
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        if (!canBegin()) return;

        boolean down = Mouse.isButtonDown(2);
        if (down && !middleDown) {
            onMiddleClick();
        }
        middleDown = down;
    }

    private void onMiddleClick() {
        EntityLivingBase target = getTargetedPlayer();
        if (target == null) return;

        String name = target.getName();
        if (FriendManager.INSTANCE.isFriend(name)) {
            FriendManager.INSTANCE.removeFriend(name);
            ChatUtil.info("§cRemoved friend: §f" + name);
        } else {
            FriendManager.INSTANCE.addFriend(name);
            ChatUtil.info("§aAdded friend: §f" + name);
        }
        FriendManager.INSTANCE.save();
    }

    /** 准星指向的玩家；不是玩家（生物 / 方块 / 空）返回 null。 */
    private EntityLivingBase getTargetedPlayer() {
        if (mc.theWorld == null || mc.thePlayer == null) return null;
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop == null) return null;
        if (mop.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY) return null;
        if (!(mop.entityHit instanceof EntityPlayer)) return null;
        EntityPlayer player = (EntityPlayer) mop.entityHit;
        if (player == mc.thePlayer) return null;
        return player;
    }

    // ============================================================
    //  对外 API
    // ============================================================

    public static boolean isFriend(EntityLivingBase entity) {
        return entity != null && FriendManager.INSTANCE.isFriend(entity.getName());
    }

    public static boolean isFriend(String name) {
        return name != null && FriendManager.INSTANCE.isFriend(name);
    }
}