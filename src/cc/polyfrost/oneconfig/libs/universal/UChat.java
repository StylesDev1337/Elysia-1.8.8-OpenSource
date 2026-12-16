package cc.polyfrost.oneconfig.libs.universal;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;

/**
 * Universal chat helpers (ported from the Southside fork, adapted to 1.8.8).
 */
public class UChat {

    /** Sends a message to the client-side chat GUI. */
    public static void chat(String s) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.ingameGUI == null) return;
        mc.ingameGUI.getChatGUI().printChatMessage(new ChatComponentText(s));
    }

    /** Sends a chat message to the server, as if the user typed it. */
    public static void say(String s) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) return;
        mc.thePlayer.sendChatMessage(s);
    }
}
