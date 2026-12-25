package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.player.ChatUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.Team;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public class Target extends Module {
    public static final Target INSTANCE = new Target();

    public final Switch player = new Switch("Player", "", true);
    public final Switch team = new Switch("Team", "", false);
    public final Switch mob = new Switch("Mob", "", true);
    public final Switch villager = new Switch("Villager", "", true);
    public final Switch dead = new Switch("Dead", "", true);
    public final Switch animal = new Switch("Animal", "", false);
    public final Dropdown teamMode = new Dropdown("Team Mode", "Armor", "Armor", "Scoreboard");
    public final Slider armorSlot = new Slider("Armor Slot", 2.0f, 1.0f, 4.0f, 1.0f);

    public static final Set<UUID> whiteList = new HashSet<UUID>();

    /** 是否已经因为「检测到起床战争计分板」而关闭过 Villager 并提示过。 */
    private boolean bedwarsNoticeSent = false;

    public Target() {
        super("Target", Category.COMBAT);
        initialize();
    }

    public static boolean isTarget(Entity entity) {
        if (!(entity instanceof EntityLivingBase)) return false;
        boolean result = isTargetIgnoreTeam(entity);
        if (result && entity instanceof EntityPlayer) {
            EntityPlayer player = (EntityPlayer) entity;
            if (teamCheck(player) || inWhiteList(player)) {
                return false;
            }
        }
        return result;
    }

    private static boolean inWhiteList(EntityPlayer player) {
        return whiteList.contains(player.getUniqueID());
    }

    public static boolean isTargetIgnoreTeam(Entity entity) {
        if (!(entity instanceof EntityLivingBase)) return false;
        if (entity == mc.thePlayer) return false;

        EntityLivingBase living = (EntityLivingBase) entity;
        boolean deadCheck = (entity.isEntityAlive() && living.getHealth() > 0) || INSTANCE.dead.getValue();
        if (!deadCheck) return false;

        if (entity instanceof EntityPlayer) {
            EntityPlayer player = (EntityPlayer) entity;
            if (player.getUniqueID().equals(mc.thePlayer.getUniqueID())) return false;
            return INSTANCE.player.getValue();
        }
        if (entity instanceof EntityMob) {
            return INSTANCE.mob.getValue();
        }
        if (entity instanceof EntityAnimal) {
            return INSTANCE.animal.getValue();
        }
        if (entity instanceof EntityVillager) {
            return INSTANCE.villager.getValue();
        }
        return false;
    }

    private static boolean teamCheck(EntityPlayer target) {
        if (!INSTANCE.team.getValue()) return false;
        if (target == null) return false;

        EntityPlayer player = mc.thePlayer;

        String teamMode = INSTANCE.teamMode.getMode();

        if ("Armor".equals(teamMode)) {
            int slot = 3;
            if (INSTANCE.armorSlot.getValue().floatValue() == 3f) {
                slot = 2;
            } else if (INSTANCE.armorSlot.getValue().floatValue() == 2f) {
                slot = 1;
            } else if (INSTANCE.armorSlot.getValue().floatValue() == 1f) {
                slot = 0;
            }

            ItemStack playerArmorStack = player.inventory.armorItemInSlot(slot);
            ItemStack targetArmorStack = target.inventory.armorItemInSlot(slot);

            if (playerArmorStack != null && targetArmorStack != null) {
                if (playerArmorStack.getItem() instanceof ItemArmor
                        && targetArmorStack.getItem() instanceof ItemArmor) {
                    ItemArmor playerArmor = (ItemArmor) playerArmorStack.getItem();
                    ItemArmor targetArmor = (ItemArmor) targetArmorStack.getItem();
                    return playerArmor.getArmorMaterial() == ItemArmor.ArmorMaterial.LEATHER
                            && targetArmor.getArmorMaterial() == ItemArmor.ArmorMaterial.LEATHER
                            && playerArmor.getColor(playerArmorStack) == targetArmor.getColor(targetArmorStack);
                }
            }
            return false;
        }

        if ("Scoreboard".equals(teamMode)) {
            return player.isOnSameTeam(target);
        }

        return false;
    }

    /** Target filtering is always active; this module only holds the filters, so it never stays on. */
    @Event
    public void onUpdate(UpdateEvent event) {
        if (isEnabled()) {
            setEnabled(false);
        }
        checkBedwarsScoreboard();
    }

    /**
     * 检测计分板是否包含起床战争关键字（bedwars / bed / 起床 / 起床战争）。
     * 命中时关闭 Villager 开关（避免误打商店村民），并提示一次。
     */
    private void checkBedwarsScoreboard() {
        if (bedwarsNoticeSent) return;
        if (mc.theWorld == null || mc.thePlayer == null) return;

        Scoreboard sb = mc.theWorld.getScoreboard();
        if (sb == null) return;
        ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
        if (obj == null) return;

        boolean bedwars = false;
        String objName = obj.getDisplayName();
        if (objName != null && isBedwarsText(objName)) {
            bedwars = true;
        }

        if (!bedwars) {
            Collection<Score> scores = sb.getSortedScores(obj);
            for (Score score : scores) {
                String line = getScoreboardLine(sb, score);
                if (line != null && isBedwarsText(line)) {
                    bedwars = true;
                    break;
                }
            }
        }

        if (bedwars) {
            bedwarsNoticeSent = true;
            if (villager.getValue()) {
                villager.setValue(false);
                ChatUtil.chat("§eThe Villager Switch disable because maybe you will attack the shoper.");
            }
        }
    }

    private static boolean isBedwarsText(String text) {
        if (text == null) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("bedwars")
                || lower.contains("bed wars")
                || lower.contains("bed")
                || lower.contains("起床");
    }

    private static String getScoreboardLine(Scoreboard sb, Score score) {
        if (score == null) return null;
        String playerName = score.getPlayerName();
        if (playerName == null) return null;
        Team team = sb.getPlayersTeam(playerName);
        if (team != null) {
            return team.formatString(playerName);
        }
        return playerName;
    }

    @Override
    protected void onEnable() {
        ChatUtil.info("The target module doesn't need to open.");
    }
}