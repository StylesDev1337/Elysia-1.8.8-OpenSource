package dev.elysia.client.command.impl;

import dev.elysia.client.util.notification.NotificationManager;
import dev.elysia.client.command.Command;
import dev.elysia.client.command.KeyParser;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.util.player.ChatUtil;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** .bind &lt;module&gt; &lt;key|none&gt; / .binds —— 绑定、解绑或查看按键。 */
public final class BindCommand extends Command {

    public static final BindCommand INSTANCE = new BindCommand();
    private BindCommand() {
        super("bind", ".bind <module> <key|none>", "Bind a key (or 'none' to unbind)");
    }

    @Override
    public java.util.List<String> getAliases() {
        return java.util.Collections.singletonList("binds");
    }

    @Override
    public List<String> getSuggestions(int argIndex, String partial) {
        if (argIndex == 0) {
            List<String> out = new ArrayList<>();
            for (Module m : ModuleManager.INSTANCE.all()) out.add(m.getName().toLowerCase());
            return out;
        }
        if (argIndex == 1) return KeyParser.names(); // 含 none（解绑）
        return Collections.emptyList();
    }

    @Override
    public void execute(String label, String[] args) {
        if (label.equals("binds")) {
            listBinds();
            return;
        }
        if (args.length < 2) {
            NotificationManager.INSTANCE.sendWarn("Usage", getUsage(), 5000);
            ChatUtil.info("§cUsage: " + getUsage());
            ChatUtil.info(KeyParser.hint());
            return;
        }
        Module module = ModuleManager.INSTANCE.get(args[0]);
        if (module == null) {
            NotificationManager.INSTANCE.sendWarn("Module not found", args[0], 5000);
            ChatUtil.info("§cModule not found: §f" + args[0]);
            return;
        }
        Integer key = KeyParser.parse(args[1]);
        if (key == null) {
            NotificationManager.INSTANCE.sendWarn("Unknown key", args[1], 5000);
            ChatUtil.info("§cUnknown key: §f" + args[1]);
            ChatUtil.info(KeyParser.hint());
            return;
        }
        module.setKey(key);
        ModuleManager.INSTANCE.save();
        if (key == 0) {
            NotificationManager.INSTANCE.sendInfo("Key unbound", module.getName() + "  -  none", 3000);
            ChatUtil.info("§7" + module.getName() + " unbound.");
        } else {
            NotificationManager.INSTANCE.sendSuccess("Key bound",
                    module.getName() + "  -  " + keyName(key), 4000);
            ChatUtil.info("§a" + module.getName() + " bound to §f"
                    + keyName(key) + "§a.");
        }
    }

    /** keycode 0 = none（未绑定）；负数是鼠标键（约定 -100 - button）。 */
    private static String keyName(int key) {
        if (key == 0) return "none";
        if (key > 0) return Keyboard.getKeyName(key);
        int button = -100 - key;
        switch (button) {
            case 0: return "LMB";
            case 1: return "RMB";
            case 2: return "MMB";
            default: return "MOUSE" + (button + 1);
        }
    }

    private void listBinds() {
        Collection<Module> modules = ModuleManager.INSTANCE.all();
        if (modules.isEmpty()) {
            ChatUtil.info("§7No modules registered.");
            return;
        }
        for (Module m : modules) {
            String state = m.isEnabled() ? "§a[ON] " : "§7[OFF] ";
            String key = m.getKey() <= 0 ? "§8none" : "§e" + keyName(m.getKey());
            ChatUtil.info(state + "§f" + m.getName() + " §7→ " + key);
        }
    }
}
