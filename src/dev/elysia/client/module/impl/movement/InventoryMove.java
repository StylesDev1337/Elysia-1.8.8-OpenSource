package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

/**
 * @author Z0ne
 * @date 2026/12/17
 */
@DefaultOpen
public class InventoryMove extends Module {
    public static final InventoryMove INSTANCE = new InventoryMove();

    protected InventoryMove() {
        super("InventoryMove", Category.MOVEMENT);
        initialize();
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        KeyBinding[] keys = {mc.gameSettings.keyBindForward, mc.gameSettings.keyBindJump, mc.gameSettings.keyBindLeft, mc.gameSettings.keyBindRight, mc.gameSettings.keyBindBack};
        if (canBegin()) {
            for (KeyBinding key : keys) {
                if (!(mc.currentScreen instanceof GuiChat)) {
                    KeyBinding.setKeyBindState(key.getKeyCode(), Keyboard.isKeyDown(key.getKeyCode()));
                }
            }
        }
    }
}