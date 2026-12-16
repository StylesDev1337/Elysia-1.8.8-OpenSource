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

    public static boolean isBestSword(EntityPlayerSP player, ItemStack itemStack) {
        double damage = 0.0;
        ItemStack bestStack = null;
        for (int i = 9; i < 45; ++i) {
            double newDamage;
            ItemStack stack = player.inventoryContainer.getSlot(i).getStack();
            if (stack == null || !(stack.getItem() instanceof ItemSword)
                    || !((newDamage = getItemDamage(stack)) > damage))
                continue;
            damage = newDamage;
            bestStack = stack;
        }
        return bestStack == itemStack || getItemDamage(itemStack) > damage;
    }

    public static boolean isBestArmor(EntityPlayerSP player, ItemStack itemStack) {
        ItemArmor itemArmor = (ItemArmor) itemStack.getItem();
        double reduction = 0.0;
        ItemStack bestStack = null;
        for (int i = 5; i < 45; ++i) {
            double newReduction;
            ItemStack stack = player.inventoryContainer.getSlot(i).getStack();
            if (stack == null || !(stack.getItem() instanceof ItemArmor)
                    || stack.getItem().getUnlocalizedName().equalsIgnoreCase("item.helmetChain")
                    || stack.getItem().getUnlocalizedName().equalsIgnoreCase("item.leggingsChain"))
                continue;
            ItemArmor stackArmor = (ItemArmor) stack.getItem();
            if (stackArmor.armorType != itemArmor.armorType
                    || !((newReduction = getDamageReduction(stack)) > reduction))
                continue;
            reduction = newReduction;
            bestStack = stack;
        }
        return bestStack == itemStack || getDamageReduction(itemStack) > reduction;
    }

    public static int getToolType(ItemStack stack) {
        ItemTool tool = (ItemTool) stack.getItem();
        if (tool instanceof ItemPickaxe) return 0;
        if (tool instanceof ItemAxe) return 1;
        if (tool instanceof ItemSpade) return 2;
        return -1;
    }

    public static boolean isBestTool(EntityPlayerSP player, ItemStack itemStack) {
        int type = getToolType(itemStack);
        Tool bestTool = new Tool(-1, -1.0, null);
        for (int i = 9; i < 45; ++i) {
            double efficiency;
            ItemStack stack = player.inventoryContainer.getSlot(i).getStack();
            if (stack == null || !(stack.getItem() instanceof ItemTool)
                    || type != getToolType(stack)
                    || !((efficiency = getToolEfficiency(stack)) > bestTool.getEfficiency()))
                continue;
            bestTool = new Tool(i, efficiency, stack);
        }
        return bestTool.getStack() == itemStack || getToolEfficiency(itemStack) > bestTool.getEfficiency();
    }

    public static boolean isBestBow(EntityPlayerSP player, ItemStack itemStack) {
        double bestBowDmg = -1.0;
        ItemStack bestBow = null;
        for (int i = 9; i < 45; ++i) {
            double damage;
            ItemStack stack = player.inventoryContainer.getSlot(i).getStack();
            if (stack == null || !(stack.getItem() instanceof ItemBow)
                    || !((damage = getBowDamage(stack)) > bestBowDmg))
                continue;
            bestBow = stack;
            bestBowDmg = damage;
        }
        return itemStack == bestBow || getBowDamage(itemStack) > bestBowDmg;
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

    private static class Tool {
        private final int slot;
        private final double efficiency;
        private final ItemStack stack;

        public Tool(int slot, double efficiency, ItemStack stack) {
            this.slot = slot;
            this.efficiency = efficiency;
            this.stack = stack;
        }

        public int getSlot() { return this.slot; }
        public double getEfficiency() { return this.efficiency; }
        public ItemStack getStack() { return this.stack; }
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
