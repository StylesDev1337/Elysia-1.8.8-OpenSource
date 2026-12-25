package dev.elysia.client.module.impl.player;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.AttackEvent;
import dev.elysia.client.event.events.EntityDeathEvent;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.event.events.WorldEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.combat.KillAura;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Switch;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.play.server.S38PacketPlayerListItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * KillResult —— 击杀对手后在聊天栏播报击杀文案（所有人都能看到）。
 *
 * <p>模式：
 * <ul>
 *   <li><b>Southside</b>：连杀播报，按玩家当前连杀数取台词：
 *       1 杀 → 一破—卧龙出山；2 杀 → 双连—一战成名；
 *       3 杀 → 三连—举世皆惊；4 杀 → 四连—天下无敌；
 *       5 杀及以上 → 五连/六连/七连…—诛天灭地。
 *   </li>
 *   <li><b>Elysia</b>：随机取一句前缀 + @目标名。</li>
 * </ul>
 *
 * <p>触发：调用 {@link #onKill(EntityLivingBase)}（由你的击杀事件/回调接入）。
 */
public class KillResult extends Module {

    public static final KillResult INSTANCE = new KillResult();

    public final Dropdown mode = new Dropdown("Mode", "Southside", "Southside", "Elysia");
    public final Switch selfKill = new Switch("Self Kill", "", false);

    private static final String[] ELYSIA_PREFIX = {
            "人家讨厌你~",
            "对不起呀~",
            "再见啦！~",
            "哎呀，被发现了~",
            "就这？~",
            "下次小心一点哦~",
            "你好弱呀~",
            "再见了呢~"
    };

    private static final String[] CN_NUM = {
            "零", "一", "二", "三", "四", "五", "六", "七", "八", "九", "十"
    };

    /** 当前连杀数（玩家自己）。 */
    private int killStreak = 0;

    /** 每个目标被击杀次数（可选统计，这里只用于 Elysia 里防止重复触发之类）。 */
    private final Map<UUID, Integer> killCount = new HashMap<>();
    private final Random random = new Random();

    /** 最近被玩家攻击过的实体（entityId → 攻击时间 ms），用于判断死亡是否算玩家的击杀。 */
    private final Map<Integer, Long> recentlyAttacked = new HashMap<>();
    private static final long HIT_WINDOW_MS = 5000L;

    /**
     * 最近进入过 KillAura 目标 / 被玩家攻击过的玩家（参考 Novoline Killsults）。
     * 部分服务器不发送 S19 死亡状态包，而是在玩家死亡时从 Tab 列表移除该玩家（S38 REMOVE_PLAYER），
     * 这里保留名单以便收到移除包时核对是否是自己的击杀目标。
     */
    private final List<EntityPlayer> lastTargets = new CopyOnWriteArrayList<>();
    /** 同一目标短时间内的重复击杀去重（S38 与 S19 可能先后到达）。 */
    private final Map<UUID, Long> lastKillAt = new HashMap<>();
    private static final long KILL_DEDUP_MS = 1500L;

    protected KillResult() {
        super("KillResult", Category.PLAYER);
        initialize();
    }

    @Override
    protected void onEnable() {
        killStreak = 0;
        killCount.clear();
        recentlyAttacked.clear();
        lastTargets.clear();
        lastKillAt.clear();
    }

    @Override
    protected void onDisable() {
        killCount.clear();
        recentlyAttacked.clear();
        lastTargets.clear();
        lastKillAt.clear();
    }

    public String getMode() {
        return mode.getSelected().toString();
    }

    /** 死亡/重置连杀。 */
    public void resetStreak() {
        killStreak = 0;
    }

    /** 记录玩家最近攻击过的目标（KillAura / 手动攻击都会经过 AttackEvent），供死亡时判定击杀归属。 */
    @Event
    public void onAttack(AttackEvent event) {
        // 本地只派发 PRE；只要攻击已发出就记录，是否真被取消由后续流程决定
        if (event.getState() != EventState.PRE || mc.thePlayer == null) return;
        Entity target = event.getTargetEntity();
        if (target == null || target == mc.thePlayer) return;
        long now = System.currentTimeMillis();
        if (recentlyAttacked.size() > 64) {
            recentlyAttacked.values().removeIf(t -> now - t > HIT_WINDOW_MS);
        }
        recentlyAttacked.put(target.getEntityId(), now);
        if (target instanceof EntityPlayer) {
            addLastTarget((EntityPlayer) target);
        }
    }

    /** 每 tick 把 KillAura 当前目标记入 lastTargets（对应 Novoline Killsults 的 PlayerUpdateEvent）。 */
    @Event
    public void onUpdate(UpdateEvent event) {
        if (!isEnabled() || mc.thePlayer == null || mc.theWorld == null) return;
        KillAura aura = KillAura.INSTANCE;
        if (!aura.isEnabled()) return;
        if (aura.target instanceof EntityPlayer && aura.target != mc.thePlayer) {
            addLastTarget((EntityPlayer) aura.target);
        }
        if (aura.targets != null) {
            for (EntityLivingBase entity : aura.targets) {
                if (entity instanceof EntityPlayer && entity != mc.thePlayer) {
                    addLastTarget((EntityPlayer) entity);
                }
            }
        }
    }

    private void addLastTarget(EntityPlayer player) {
        if (player == null || player == mc.thePlayer) return;
        if (!lastTargets.contains(player)) {
            lastTargets.add(player);
        }
    }

    /**
     * 参考 Novoline Killsults：监听 S38 玩家列表移除包。
     * 在部分服务器上，被击杀的玩家会以「从 Tab 列表移除 + 血量不满」的形式通知客户端，
     * 若该玩家在 lastTargets 中则视为自己的击杀并播报。
     */
    @Event
    public void onPacket(PacketEvent event) {
        if (event.getType() != PacketType.RECEIVE) return;
        if (!(event.getPacket() instanceof S38PacketPlayerListItem)) return;
        S38PacketPlayerListItem packet = (S38PacketPlayerListItem) event.getPacket();
        if (packet.func_179768_b() != S38PacketPlayerListItem.Action.REMOVE_PLAYER) return;

        List<UUID> removed = new ArrayList<>();
        for (S38PacketPlayerListItem.AddPlayerData data : packet.func_179767_a()) {
            if (data.getProfile() != null && data.getProfile().getId() != null) {
                removed.add(data.getProfile().getId());
            }
        }
        if (removed.isEmpty()) return;
        // 包事件在 Netty 线程，切回主线程再访问世界与发送聊天
        mc.addScheduledTask(() -> handlePlayerListRemove(removed));
    }

    private void handlePlayerListRemove(List<UUID> removed) {
        if (!isEnabled() || mc.thePlayer == null || mc.theWorld == null) return;
        for (UUID id : removed) {
            EntityPlayer tracked = findLastTarget(id);
            if (tracked == null) continue;
            if (tracked == mc.thePlayer) continue;
            // 血量不满才视为死亡/击杀（Novoline 判定：getHealth() < getMaxHealth()）
            if (tracked.getHealth() >= tracked.getMaxHealth()) continue;
            triggerKill(tracked);
        }
    }

    private EntityPlayer findLastTarget(UUID id) {
        if (id == null) return null;
        for (EntityPlayer player : lastTargets) {
            if (player != null && id.equals(player.getUniqueID())) {
                return player;
            }
        }
        return null;
    }

    /** 目标死亡（S19 死亡状态）：5 秒内被玩家打过、或在 lastTargets 中才播报。 */
    @Event
    public void onEntityDeath(EntityDeathEvent event) {
        if (!isEnabled() || mc.thePlayer == null) return;
        EntityLivingBase target = event.getEntity();
        if (target == null) return;

        if (target == mc.thePlayer) {
            resetStreak();
            if (selfKill.getValue()) {
                onKill(target);
            }
            return;
        }

        Long hitAt = recentlyAttacked.remove(target.getEntityId());
        boolean attacked = hitAt != null && System.currentTimeMillis() - hitAt <= HIT_WINDOW_MS;
        boolean tracked = target instanceof EntityPlayer && findLastTarget(target.getUniqueID()) != null;
        if (!attacked && !tracked) return;
        if (target instanceof EntityPlayer) {
            triggerKill((EntityPlayer) target);
        } else {
            onKill(target);
        }
    }

    /** 统一触发一次击杀播报，做去重并清理记录。 */
    private void triggerKill(EntityPlayer target) {
        long now = System.currentTimeMillis();
        Long last = lastKillAt.get(target.getUniqueID());
        if (last != null && now - last < KILL_DEDUP_MS) return;
        lastKillAt.put(target.getUniqueID(), now);
        lastTargets.removeIf(p -> p == target || (p != null && target.getUniqueID().equals(p.getUniqueID())));
        recentlyAttacked.remove(target.getEntityId());
        if (lastKillAt.size() > 64) {
            lastKillAt.values().removeIf(t -> now - t > KILL_DEDUP_MS * 4);
        }
        onKill(target);
    }

    /** 切换世界时清掉残留的攻击记录，避免 entityId 复用误判。 */
    @Event
    public void onWorld(WorldEvent event) {
        resetStreak();
        recentlyAttacked.clear();
        lastTargets.clear();
        lastKillAt.clear();
    }

    /**
     * 击杀回调：在击杀事件/死亡回调里调用。
     * @param target 被击杀的目标
     */
    public void onKill(EntityLivingBase target) {
        if (!isEnabled() || target == null || mc.thePlayer == null) return;
        if (target == mc.thePlayer && !selfKill.getValue()) return;

        String targetName = target.getName();
        String modeName = mode.getSelected();

        if ("Elysia".equals(modeName)) {
            String prefix = ELYSIA_PREFIX[random.nextInt(ELYSIA_PREFIX.length)];
            sendPublic(prefix + " @" + targetName);
        } else {
            killStreak++;
            String streakText;
            if (killStreak == 1) {
                streakText = "一破 — 卧龙出山";
            } else if (killStreak == 2) {
                streakText = "双连 — 一战成名";
            } else if (killStreak == 3) {
                streakText = "三连 — 举世皆惊";
            } else if (killStreak == 4) {
                streakText = "四连 — 天下无敌";
            } else {
                streakText = toChineseNumber(killStreak) + "连 — 诛天灭地";
            }
            sendPublic(streakText + " @" + targetName + " 你已被elysia客户端击毙");
        }

        killCount.merge(target.getUniqueID(), 1, Integer::sum);
    }

    /** 发送到聊天栏（公开消息，所有人可见）。 */
    private void sendPublic(String msg) {
        try {
            mc.thePlayer.sendChatMessage(msg);
        } catch (Throwable ignored) {}
    }

    /** 数字转中文（1~10 用对照表，更大用拼接）。 */
    private static String toChineseNumber(int n) {
        if (n <= 0) return CN_NUM[0];
        if (n <= 10) return CN_NUM[n];
        if (n < 20) return "十" + CN_NUM[n - 10];
        int tens = n / 10;
        int ones = n % 10;
        String s = CN_NUM[Math.min(tens, 10)] + "十";
        if (ones > 0) s += CN_NUM[ones];
        return s;
    }
}