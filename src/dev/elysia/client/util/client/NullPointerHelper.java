package dev.elysia.client.util.client;

import dev.elysia.client.util.Util;

public class NullPointerHelper extends Util {
    public static boolean isPlayerInWorld() {
        return mc.thePlayer != null && mc.theWorld != null;
    }
}
