package dev.elysia.client.util.player;

import dev.elysia.client.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;

public class ChatUtil extends Util {
    private static final String pre = "§8[§bE§8]§r ";

    public static void chat(String message) {
        mc.ingameGUI.getChatGUI()
                .printChatMessage(new ChatComponentText(message));
    }

    public static void info(String msg) {
        chat(pre + msg);
    }
}