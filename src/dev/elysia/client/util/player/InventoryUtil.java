package dev.elysia.client.util.player;

import com.google.common.collect.Multimap;
import dev.elysia.client.util.Util;
import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.*;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import java.util.Iterator;
import java.util.List;

public class InventoryUtil extends Util {

    public static int getItemSlot(Item item) {
        for (int i = 0; i < 9; i++) {
            ItemStack is = mc.thePlayer.inventory.mainInventory[i];
            if (is != null && is.getItem() == item) {
                return i;
            }
        }
        return -1;
    }

    public static int getBlockSlot(Block block) {
        for (int i = 0; i < 9; i++) {
            ItemStack is = mc.thePlayer.inventory.mainInventory[i];
            if (is != null && is.getItem() instanceof ItemBlock && ((ItemBlock) is.getItem()).getBlock() == block) {
                return i;
            }
        }
        return -1;
    }

    public static boolean isHoldingSword() {
        ItemStack held = mc.thePlayer.getHeldItem();
        return held != null && held.getItem() instanceof ItemSword;
    }

    public static void click(int slot, int mouseButton, boolean shiftClick) {
        try {
            mc.playerController.windowClick(mc.thePlayer.inventoryContainer.windowId, slot, mouseButton,
                    shiftClick ? 1 : 0, mc.thePlayer);
        } catch (IndexOutOfBoundsException ignored) {
        }
    }

    public static void drop(int slot) {
        try {
            mc.playerController.windowClick(0, slot, 1, 4, mc.thePlayer);
        } catch (IndexOutOfBoundsException ignored) {
        }
    }

    public static void swap(int slot, int hSlot) {
        mc.playerController.windowClick(mc.thePlayer.inventoryContainer.windowId, slot, hSlot, 2, mc.thePlayer);
    }

    public static float getSwordStrength(ItemStack stack) {
        if (stack != null && stack.getItem() instanceof ItemSword) {
            ItemSword sword = (ItemSword) stack.getItem();
            float sharpness = EnchantmentHelper.getEnchantmentLevel(16, stack) * 1.25F;
            float fireAspect = EnchantmentHelper.getEnchantmentLevel(20, stack) * 1.5F;
            return sword.getDamageVsEntity() + sharpness + fireAspect + 1F;
        }
        return 0;
    }

    public static float getToolScore(ItemStack stack) {
        if (stack == null) return 0;
        float score = 0;
        Item item = stack.getItem();
        if (item instanceof ItemTool) {
            ItemTool tool = (ItemTool) item;
            String material = tool.getToolMaterialName();
            if (item instanceof ItemPickaxe) {
                score = tool.getStrVsBlock(stack, Blocks.stone) - (material.equalsIgnoreCase("gold") ? 5 : 0);
            } else if (item instanceof ItemSpade) {
                score = tool.getStrVsBlock(stack, Blocks.dirt) - (material.equalsIgnoreCase("gold") ? 5 : 0);
            } else if (item instanceof ItemAxe) {
                score = tool.getStrVsBlock(stack, Blocks.log) - (material.equalsIgnoreCase("gold") ? 5 : 0);
            } else {
                return 1;
            }
            score += EnchantmentHelper.getEnchantmentLevel(32, stack) * 0.0075F;
            score += EnchantmentHelper.getEnchantmentLevel(32, stack) / 100F;
            score += EnchantmentHelper.getEnchantmentLevel(16, stack) * 1F;
        }
        return score;
    }

    public static float getDamageScore(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return 0;

        float damage = 1;
        Item item = stack.getItem();

        if (item instanceof ItemSword) {
            ItemSword sword = (ItemSword) item;
            String material = sword.getToolMaterialName();
            if (material.equals("WOOD") || material.equals("GOLD")) damage = 5;
            else if (material.equals("STONE")) damage = 6;
            else if (material.equals("IRON")) damage = 7;
            else if (material.equals("DIAMOND")) damage = 8;
        }
        if (item instanceof ItemTool) {
            ItemTool tool = (ItemTool) item;
            String material = tool.getToolMaterialName();
            if (material.equals("WOOD") || material.equals("GOLD")) damage = 0;
            else if (material.equals("STONE")) damage = 1;
            else if (material.equals("IRON")) damage = 2;
            else if (material.equals("DIAMOND")) damage = 3;

            if (tool instanceof ItemAxe) damage += 4;
            if (tool instanceof ItemPickaxe) damage += 3;
            if (tool instanceof ItemSpade) damage += 2;
        }

        damage += EnchantmentHelper.getEnchantmentLevel(16, stack) * 1.5F
                + EnchantmentHelper.getEnchantmentLevel(20, stack) * 0.1F;

        return damage;
    }

    public static float getBowScore(ItemStack stack) {
        if (stack == null) return 0;
        float score = 0;
        if (stack.getItem() instanceof ItemBow) {
            score += EnchantmentHelper.getEnchantmentLevel(48, stack); // POWER
            score += EnchantmentHelper.getEnchantmentLevel(50, stack) * 0.5F; // FLAME
            score += EnchantmentHelper.getEnchantmentLevel(49, stack) * 3F; // PUNCH
            score += EnchantmentHelper.getEnchantmentLevel(34, stack) * 0.1F; // UNBREAKING
        }
        return score;
    }

    public static float getPotionScore(ItemStack stack) {
        if (stack == null) return 0;
        float score = 0;
        if (stack.getItem() instanceof ItemPotion) {
            ItemPotion potionItem = (ItemPotion) stack.getItem();
            List<PotionEffect> effects = potionItem.getEffects(stack);
            if (effects == null) return 0;
            for (PotionEffect effect : effects) {
                int baseScore = getBaseScore(effect);
                if (baseScore != 0 && mc.thePlayer.isPotionActive(effect.getPotionID())) {
                    score += 1;
                    continue;
                }
                score += baseScore * effect.getDuration() / 20f * (effect.getAmplifier() + 1);
            }
        }
        return score;
    }

    private static int getBaseScore(PotionEffect effect) {
        int id = effect.getPotionID();
        // 1.8.8 药水 ID
        switch (id) {
            case 6:  return 1000;   // instant_health
            case 5:  return 5;      // strength
            case 8:  return 3;      // jump_boost
            case 1:  return 3;      // speed
            case 10: return 3;      // regeneration
            case 11: return 3;      // resistance
            case 12: return 2;      // fire_resistance
            case 9:  return -2;     // blindness
            case 18: return -2;     // weakness
            case 17: return -2;     // hunger
            case 7:  return -1000;  // instant_damage
            default: return 0;
        }
    }

    public static float getArmorScore(ItemStack stack) {
        if (stack == null) return 0;
        float score = 0;
        if (stack.getItem() instanceof ItemArmor) {
            ItemArmor armor = (ItemArmor) stack.getItem();
            score += armor.damageReduceAmount
                    + ((100 - armor.damageReduceAmount) * EnchantmentHelper.getEnchantmentLevel(0, stack)) * 0.0025F;
            score += EnchantmentHelper.getEnchantmentLevel(3, stack) / 100F; // BLAST_PROTECTION
            score += EnchantmentHelper.getEnchantmentLevel(0, stack) / 100F; // PROTECTION
            score += EnchantmentHelper.getEnchantmentLevel(7, stack) / 100F; // THORNS
            score += EnchantmentHelper.getEnchantmentLevel(34, stack) / 25F; // UNBREAKING
            score += EnchantmentHelper.getEnchantmentLevel(2, stack) / 100F; // FEATHER_FALLING
        }
        return score;
    }

    public static boolean isSharpAxe(ItemStack stack) {
        return stack != null && stack.getItem() instanceof ItemAxe
                && EnchantmentHelper.getEnchantmentLevel(16, stack) >= 10;
    }

    public static boolean isGodAxe(ItemStack stack) {
        return stack != null && stack.getItem() instanceof ItemAxe
                && EnchantmentHelper.getEnchantmentLevel(16, stack) >= 666;
    }

    public static boolean isKnockBackSlimeball(ItemStack stack) {
        return stack != null && stack.getItem() == Items.slime_ball
                && EnchantmentHelper.getEnchantmentLevel(12, stack) == 3;
    }

    public static float getSharpAxeScore(ItemStack stack) {
        float score = 0;
        if (stack != null && stack.getItem() instanceof ItemAxe) {
            ItemAxe axe = (ItemAxe) stack.getItem();
            score += axe.getDamageVsEntity();
            score += EnchantmentHelper.getEnchantmentLevel(16, stack);
        }
        return score;
    }

    public static boolean isFullBlock(ItemStack stack) {
        if (stack != null && stack.getItem() instanceof ItemBlock) {
            ItemBlock itemBlock = (ItemBlock) stack.getItem();
            return itemBlock.getBlock().isFullBlock();
        }
        return false;
    }

    public static void useSlot(int slot) {
        int currentItem = mc.thePlayer.inventory.currentItem;
        if (currentItem != slot) {
            mc.thePlayer.inventory.currentItem = slot;
            mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(slot));
        }
        mc.getNetHandler().getNetworkManager().sendPacket(
                new C08PacketPlayerBlockPlacement(mc.thePlayer.getHeldItem()));
        if (currentItem != slot) {
            mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(currentItem));
            mc.thePlayer.inventory.currentItem = currentItem;
        }
    }

    public static int count(ContainerChest chest) {
        IInventory inv = chest.getLowerChestInventory();
        int count = 0;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            if (inv.getStackInSlot(i) != null) {
                count++;
            }
        }
        return count;
    }

    public static boolean switchBlock() {
        if (isFullBlock(mc.thePlayer.getHeldItem())) return true;
        int bestSlot = -1, count = 0;
        for (int i = 36; i <= 44; i++) {
            ItemStack is = mc.thePlayer.inventoryContainer.getSlot(i).getStack();
            if (isFullBlock(is)) {
                if (bestSlot == -1 || is.stackSize > count) {
                    bestSlot = i - 36;
                    count = is.stackSize;
                }
            }
        }
        if (bestSlot == -1) return false;
        if (bestSlot != mc.thePlayer.inventory.currentItem) {
            mc.thePlayer.inventory.currentItem = bestSlot;
        }
        return true;
    }

    // ================================================================
    //  InvCleaner / ChestStealer 专用（移植自 OpenXylitol）
    // ================================================================

    /** 盔甲槽从 5 开始（5=头 6=身 7=腿 8=脚），背包容器槽 9..44，快捷栏 36..44。 */
    public static final int INCLUDE_ARMOR_BEGIN = 5;
    public static final int EXCLUDE_ARMOR_BEGIN = 9;
    public static final int ONLY_HOT_BAR_BEGIN = 36;
    public static final int END = 45;

    public static boolean isGoodItem(ItemStack stack) {
        Item item = stack.getItem();
        return item instanceof ItemEnderPearl || item == Items.arrow
                || item == Items.lava_bucket || item == Items.water_bucket
                || isGodAxe(stack) || isKnockBackSlimeball(stack);
    }

    /**
     * 剑的伤害评分：优先取属性里的 generic.attackDamage（含锋利 / 火焰附加）；
     * 属性缺失时（服务端自定义 NBT 覆盖了原版 AttributeModifiers、或写了零值）
     * 退回 ItemSword 构造器同一套公式 {@code 4 + 材质伤害} 兜底。
     *
     * <p>没有这个兜底时属性缺失的剑评分恒为 0 → {@link #isBestSword} 全部判否
     * → 所有剑都被 InvCleaner 当垃圾扔掉 → 空手打架。
     */
    public static double getSwordScore(ItemStack stack) {
        if (stack == null) return 0.0;
        double damage = getItemDamage(stack);
        if (damage > 0.0) return damage;
        if (!(stack.getItem() instanceof ItemSword)) return damage;
        damage = 4.0 + ((ItemSword) stack.getItem()).getDamageVsEntity();
        if (stack.isItemEnchanted()) {
            damage += EnchantmentHelper.getEnchantmentLevel(Enchantment.fireAspect.effectId, stack);
            damage += (double) EnchantmentHelper.getEnchantmentLevel(Enchantment.sharpness.effectId, stack) * 1.25;
        }
        return damage;
    }

    /**
     * 并列最高分时的取舍：优先留在快捷栏（36..44）的那件，其次取槽位更小的，
     * 保证同样的装备只有一件被选为「最佳」，其余同分副本归垃圾清理。
     */
    private static boolean preferTieSlot(int candidate, int current) {
        boolean candHot = candidate >= ONLY_HOT_BAR_BEGIN;
        boolean curHot = current >= ONLY_HOT_BAR_BEGIN;
        if (candHot != curHot) return candHot;
        return candidate < current;
    }

    /**
     * 背包里伤害最高的剑所在槽位（9..44）；并列只选一个（优先快捷栏、再取最小槽位）。
     * 没有剑返回 -1。
     *
     * <p>为什么只选一个：旧实现把所有并列最高分的剑都当「最好」（{@code >= best}），
     * 结果同分的多余剑既不会被选进目标槽，也不会进 trash，永远留在背包里。
     */
    public static int findBestSwordSlot(EntityPlayerSP player) {
        int bestSlot = -1;
        double bestScore = 0.0;
        for (int i = 9; i < 45; ++i) {
            ItemStack stack = player.inventoryContainer.getSlot(i).getStack();
            if (stack == null || !(stack.getItem() instanceof ItemSword)) continue;
            double score = getSwordScore(stack);
            if (bestSlot == -1 || score > bestScore
                    || (score == bestScore && preferTieSlot(i, bestSlot))) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    /** 是否是背包里伤害最高的那把剑（并列时只有 {@link #findBestSwordSlot} 选中的那把为 true）。 */
    public static boolean isBestSword(EntityPlayerSP player, ItemStack itemStack) {
        if (itemStack == null) return false;
        int slot = findBestSwordSlot(player);
        return slot != -1 && player.inventoryContainer.getSlot(slot).getStack() == itemStack;
    }

    /**
     * 指定部位（armorType 0..3）防护最高的那件盔甲所在槽位（5..44，含已穿戴的 5..8）；
     * 并列只选一个：优先身上已穿戴的那件，其次快捷栏，再取最小槽位。没有返回 -1。
     */
    public static int findBestArmorSlot(EntityPlayerSP player, int armorType) {
        int bestSlot = -1;
        double best = -1.0;
        final int wornSlot = armorType + 5;
        for (int i = 5; i < 45; ++i) {
            ItemStack stack = player.inventoryContainer.getSlot(i).getStack();
            if (stack == null || !(stack.getItem() instanceof ItemArmor)) continue;
            ItemArmor armor = (ItemArmor) stack.getItem();
            if (armor.armorType != armorType) continue;
            double reduction = getDamageReduction(stack);
            boolean better;
            if (bestSlot == -1 || reduction > best) {
                better = true;
            } else if (reduction == best) {
                // 并列：已穿戴的那件最优；否则按快捷栏/槽位顺序
                if (i == wornSlot) better = true;
                else if (bestSlot == wornSlot) better = false;
                else better = preferTieSlot(i, bestSlot);
            } else {
                better = false;
            }
            if (better) {
                best = reduction;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    public static boolean isBestArmor(EntityPlayerSP player, ItemStack itemStack) {
        if (itemStack == null || !(itemStack.getItem() instanceof ItemArmor)) return false;
        ItemArmor itemArmor = (ItemArmor) itemStack.getItem();
        int slot = findBestArmorSlot(player, itemArmor.armorType);
        return slot != -1 && player.inventoryContainer.getSlot(slot).getStack() == itemStack;
    }

    public static int getToolType(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return -1;
        if (stack.getItem() instanceof ItemPickaxe) return 0;
        if (stack.getItem() instanceof ItemAxe) return 1;
        if (stack.getItem() instanceof ItemSpade) return 2;
        if (stack.getItem() instanceof ItemShears) return 3;   // ★ 剪刀
        return -1;
    }

    /** 指定工具类型（0 镐 / 1 斧 / 2 锹 / 3 剪刀）效率最高的槽位（9..44）；并列只选一个（优先快捷栏、再取最小槽位）。 */
    public static int findBestToolSlot(EntityPlayerSP player, int toolType) {
        if (toolType < 0) return -1;
        int bestSlot = -1;
        double best = -1.0;
        for (int i = 9; i < 45; ++i) {
            ItemStack stack = player.inventoryContainer.getSlot(i).getStack();
            if (stack == null || getToolType(stack) != toolType) continue;
            double efficiency = getToolEfficiency(stack);
            if (bestSlot == -1 || efficiency > best
                    || (efficiency == best && preferTieSlot(i, bestSlot))) {
                best = efficiency;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    public static boolean isBestTool(EntityPlayerSP player, ItemStack itemStack) {
        if (itemStack == null) return false;
        int type = getToolType(itemStack);
        if (type < 0) return false;
        int slot = findBestToolSlot(player, type);
        return slot != -1 && player.inventoryContainer.getSlot(slot).getStack() == itemStack;
    }

    /** 附魔最好的弓所在槽位（9..44）；并列只选一个（优先快捷栏、再取最小槽位）。 */
    public static int findBestBowSlot(EntityPlayerSP player) {
        int bestSlot = -1;
        double best = -1.0;
        for (int i = 9; i < 45; ++i) {
            ItemStack stack = player.inventoryContainer.getSlot(i).getStack();
            if (stack == null || !(stack.getItem() instanceof ItemBow)) continue;
            double damage = getBowDamage(stack);
            if (bestSlot == -1 || damage > best
                    || (damage == best && preferTieSlot(i, bestSlot))) {
                best = damage;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    public static boolean isBestBow(EntityPlayerSP player, ItemStack itemStack) {
        if (itemStack == null) return false;
        int slot = findBestBowSlot(player);
        return slot != -1 && player.inventoryContainer.getSlot(slot).getStack() == itemStack;
    }

    public static double getDamageReduction(ItemStack stack) {
        double reduction;
        ItemArmor armor = (ItemArmor) stack.getItem();
        reduction = armor.damageReduceAmount;
        if (stack.isItemEnchanted()) {
            reduction += (double) EnchantmentHelper.getEnchantmentLevel(Enchantment.protection.effectId, stack) * 0.25;
        }
        return reduction;
    }

    public static boolean isBuffPotion(ItemStack stack) {
        ItemPotion potion = (ItemPotion) stack.getItem();
        List<PotionEffect> effects = potion.getEffects(stack);
        if (effects == null) return false;
        for (PotionEffect effect : effects) {
            if (!Potion.potionTypes[effect.getPotionID()].isBadEffect()) continue;
            return false;
        }
        return true;
    }

    public static double getBowDamage(ItemStack stack) {
        double damage = 0.0;
        if (stack.getItem() instanceof ItemBow && stack.isItemEnchanted()) {
            damage += EnchantmentHelper.getEnchantmentLevel(Enchantment.power.effectId, stack);
        }
        return damage;
    }

    public static boolean isGoodFood(ItemStack stack) {
        ItemFood food = (ItemFood) stack.getItem();
        if (food instanceof ItemAppleGold) {
            return true;
        }
        return food.getHealAmount(stack) >= 4 && food.getSaturationModifier(stack) >= 0.3f;
    }

    public static float getToolEfficiency(ItemStack itemStack) {
        if (itemStack == null || itemStack.getItem() == null) return 0f;

        if (itemStack.getItem() instanceof ItemShears) {
            // 剪刀原版效率：默认 15（挖蜘蛛网、羊毛、树叶），效率附魔额外加
            float efficiency = 15f;
            int lvl = EnchantmentHelper.getEnchantmentLevel(Enchantment.efficiency.effectId, itemStack);
            if (lvl > 0) {
                efficiency += (float) (lvl * lvl + 1);
            }
            return efficiency;
        }

        if (!(itemStack.getItem() instanceof ItemTool)) return 0f;

        ItemTool tool = (ItemTool) itemStack.getItem();
        float efficiency = tool.getToolMaterial().getEfficiencyOnProperMaterial();
        int lvl = EnchantmentHelper.getEnchantmentLevel(Enchantment.efficiency.effectId, itemStack);
        if (efficiency > 1.0f && lvl > 0) {
            efficiency += (float) (lvl * lvl + 1);
        }
        return efficiency;
    }

    public static double getItemDamage(ItemStack stack) {
        double damage = 0.0;
        Multimap<String, AttributeModifier> attributeModifierMap = stack.getAttributeModifiers();
        for (String attributeName : attributeModifierMap.keySet()) {
            if (!attributeName.equals("generic.attackDamage")) continue;
            Iterator<AttributeModifier> attributeModifiers = attributeModifierMap.get(attributeName).iterator();
            if (!attributeModifiers.hasNext()) break;
            damage += attributeModifiers.next().getAmount();
            break;
        }
        if (stack.isItemEnchanted()) {
            damage += EnchantmentHelper.getEnchantmentLevel(Enchantment.fireAspect.effectId, stack);
            damage += (double) EnchantmentHelper.getEnchantmentLevel(Enchantment.sharpness.effectId, stack) * 1.25;
        }
        return damage;
    }

    public static void windowClick(Minecraft mc, int windowId, int slotId, int mouseButtonClicked, ClickType mode) {
        mc.playerController.windowClick(windowId, slotId, mouseButtonClicked, mode.ordinal(), mc.thePlayer);
    }

    public static void windowClick(Minecraft mc, int slotId, int mouseButtonClicked, ClickType mode) {
        mc.playerController.windowClick(mc.thePlayer.inventoryContainer.windowId, slotId, mouseButtonClicked, mode.ordinal(), mc.thePlayer);
    }

    public static boolean isStackValidToPlace(ItemStack stack) {
        return stack.stackSize >= 1 && validateBlock(Block.getBlockFromItem(stack.getItem()), BlockAction.PLACE);
    }

    public static boolean validateBlock(Block block, BlockAction action) {
        if (block instanceof BlockContainer) {
            return false;
        }
        Material material = block.getMaterial();
        switch (action) {
            case PLACE: {
                return !(block instanceof BlockFalling) && block.isFullBlock() && block.isFullCube();
            }
            case REPLACE: {
                return material.isReplaceable();
            }
            case PLACE_ON: {
                return block.isFullBlock() && block.isFullCube();
            }
        }
        return true;
    }

    public enum ClickType {
        CLICK,
        SHIFT_CLICK,
        SWAP_WITH_HOT_BAR_SLOT,
        PLACEHOLDER,
        DROP_ITEM
    }

    public enum BlockAction {
        PLACE,
        REPLACE,
        PLACE_ON
    }
}
