package dev.elysia.client.util.player;

import net.minecraft.client.Minecraft;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EnumCreatureAttribute;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import java.util.List;
import java.util.Optional;

/**
 * 箱子侧物品评估（移植自 OpenXylitol ItemUtils）。
 *
 * 用于 ChestStealer：拿着箱子里的物品和玩家背包 + 箱子全体比，
 * 判断是不是"最好的剑 / 最好的甲"，只有有用的东西才偷。
 */
public final class ItemUtils {
    private static final Minecraft mc = Minecraft.getMinecraft();

    /** 五种材质的头/身/腿/脚物品 ID（皮、锁链、铁、钻、金）。 */
    private static final int[] itemHelmet = new int[]{298, 302, 306, 310, 314};
    private static final int[] itemChestPlate = new int[]{299, 303, 307, 311, 315};
    private static final int[] itemLeggings = new int[]{300, 304, 308, 312, 316};
    private static final int[] itemBoots = new int[]{301, 305, 309, 313, 317};

    private ItemUtils() {}

    /** 剑伤害 = 属性修饰符 + 未附魔的通用加成（锋利等按 UNDEFINED 生物算）。 */
    public static float getSwordDamage(ItemStack itemStack) {
        float damage = 0.0f;
        Optional<AttributeModifier> attributeModifier =
                itemStack.getAttributeModifiers().values().stream().findFirst();
        if (attributeModifier.isPresent()) {
            damage = (float) attributeModifier.get().getAmount();
        }
        return damage + EnchantmentHelper.func_152377_a(itemStack, EnumCreatureAttribute.UNDEFINED);
    }

    /** 这把剑是不是"背包+箱子"里最强的剑。 */
    public static boolean isBestSword(ContainerChest c, ItemStack item) {
        float tempdamage;
        int i;
        float itemdamage1 = getSwordDamage(item);
        float itemdamage2 = 0.0f;
        for (i = 0; i < 45; ++i) {
            if (!mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()
                    || !((tempdamage = getSwordDamage(mc.thePlayer.inventoryContainer.getSlot(i).getStack())) >= itemdamage2))
                continue;
            itemdamage2 = tempdamage;
        }
        for (i = 0; i < c.getLowerChestInventory().getSizeInventory(); ++i) {
            if (c.getLowerChestInventory().getStackInSlot(i) == null
                    || !((tempdamage = getSwordDamage(c.getLowerChestInventory().getStackInSlot(i))) >= itemdamage2))
                continue;
            itemdamage2 = tempdamage;
        }
        return itemdamage1 == itemdamage2;
    }

    /** 这件甲是不是"背包+箱子"里同部位最强的甲。 */
    public static boolean isBestArmor(ContainerChest c, ItemStack item) {
        float temppro;
        int i;
        float itempro1 = ((ItemArmor) item.getItem()).damageReduceAmount;
        float itempro2 = 0.0f;
        int itemId = Item.getIdFromItem(item.getItem());

        if (isContain(itemHelmet, itemId)) {
            for (i = 0; i < 45; ++i) {
                if (!mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()
                        || !isContain(itemHelmet, Item.getIdFromItem(mc.thePlayer.inventoryContainer.getSlot(i).getStack().getItem()))
                        || !((temppro = (float) ((ItemArmor) mc.thePlayer.inventoryContainer.getSlot(i).getStack().getItem()).damageReduceAmount) > itempro2))
                    continue;
                itempro2 = temppro;
            }
            for (i = 0; i < c.getLowerChestInventory().getSizeInventory(); ++i) {
                if (c.getLowerChestInventory().getStackInSlot(i) == null
                        || !isContain(itemHelmet, Item.getIdFromItem(c.getLowerChestInventory().getStackInSlot(i).getItem()))
                        || !((temppro = (float) ((ItemArmor) c.getLowerChestInventory().getStackInSlot(i).getItem()).damageReduceAmount) > itempro2))
                    continue;
                itempro2 = temppro;
            }
        }
        if (isContain(itemChestPlate, itemId)) {
            for (i = 0; i < 45; ++i) {
                if (!mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()
                        || !isContain(itemChestPlate, Item.getIdFromItem(mc.thePlayer.inventoryContainer.getSlot(i).getStack().getItem()))
                        || !((temppro = (float) ((ItemArmor) mc.thePlayer.inventoryContainer.getSlot(i).getStack().getItem()).damageReduceAmount) > itempro2))
                    continue;
                itempro2 = temppro;
            }
            for (i = 0; i < c.getLowerChestInventory().getSizeInventory(); ++i) {
                if (c.getLowerChestInventory().getStackInSlot(i) == null
                        || !isContain(itemChestPlate, Item.getIdFromItem(c.getLowerChestInventory().getStackInSlot(i).getItem()))
                        || !((temppro = (float) ((ItemArmor) c.getLowerChestInventory().getStackInSlot(i).getItem()).damageReduceAmount) > itempro2))
                    continue;
                itempro2 = temppro;
            }
        }
        if (isContain(itemLeggings, itemId)) {
            for (i = 0; i < 45; ++i) {
                if (!mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()
                        || !isContain(itemLeggings, Item.getIdFromItem(mc.thePlayer.inventoryContainer.getSlot(i).getStack().getItem()))
                        || !((temppro = (float) ((ItemArmor) mc.thePlayer.inventoryContainer.getSlot(i).getStack().getItem()).damageReduceAmount) > itempro2))
                    continue;
                itempro2 = temppro;
            }
            for (i = 0; i < c.getLowerChestInventory().getSizeInventory(); ++i) {
                if (c.getLowerChestInventory().getStackInSlot(i) == null
                        || !isContain(itemLeggings, Item.getIdFromItem(c.getLowerChestInventory().getStackInSlot(i).getItem()))
                        || !((temppro = (float) ((ItemArmor) c.getLowerChestInventory().getStackInSlot(i).getItem()).damageReduceAmount) > itempro2))
                    continue;
                itempro2 = temppro;
            }
        }
        if (isContain(itemBoots, itemId)) {
            for (i = 0; i < 45; ++i) {
                if (!mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()
                        || !isContain(itemBoots, Item.getIdFromItem(mc.thePlayer.inventoryContainer.getSlot(i).getStack().getItem()))
                        || !((temppro = (float) ((ItemArmor) mc.thePlayer.inventoryContainer.getSlot(i).getStack().getItem()).damageReduceAmount) > itempro2))
                    continue;
                itempro2 = temppro;
            }
            for (i = 0; i < c.getLowerChestInventory().getSizeInventory(); ++i) {
                if (c.getLowerChestInventory().getStackInSlot(i) == null
                        || !isContain(itemBoots, Item.getIdFromItem(c.getLowerChestInventory().getStackInSlot(i).getItem()))
                        || !((temppro = (float) ((ItemArmor) c.getLowerChestInventory().getStackInSlot(i).getItem()).damageReduceAmount) > itempro2))
                    continue;
                itempro2 = temppro;
            }
        }
        return itempro1 == itempro2;
    }

    public static boolean isContain(int[] arr, int targetValue) {
        for (int v : arr) {
            if (v == targetValue) return true;
        }
        return false;
    }

    /** 是否是负面药水（喷溅伤害/虚弱等）。 */
    public static boolean isPotionNegative(ItemStack itemStack) {
        ItemPotion potion = (ItemPotion) itemStack.getItem();
        List<PotionEffect> potionEffectList = potion.getEffects(itemStack);
        if (potionEffectList == null) return false;
        for (PotionEffect effect : potionEffectList) {
            if (Potion.potionTypes[effect.getPotionID()].isBadEffect()) return true;
        }
        return false;
    }
}
