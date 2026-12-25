package dev.elysia.client.command.impl;

import dev.elysia.client.util.notification.NotificationManager;
import dev.elysia.client.command.Command;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.util.player.ChatUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** .toggle &lt;module&gt; —— 开关模块。 */
public final class ToggleCommand extends Command {

    public static final ToggleCommand INSTANCE = new ToggleCommand();
    private ToggleCommand() { super("toggle", ".toggle <module>", "Toggle a module"); }

    @Override
    public List<String> getSuggestions(int argIndex, String partial) {
        if (argIndex != 0) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (Module m : ModuleManager.INSTANCE.all()) out.add(m.getName().toLowerCase());
        return out;
    }

    @Override
    public void execute(String label, String[] args) {
        if (args.length < 1) {
            NotificationManager.INSTANCE.sendWarn("Usage", getUsage(), 5000);
            ChatUtil.info("§cUsage: " + getUsage());
            return;
        }
        Module module = ModuleManager.INSTANCE.get(args[0]);
        if (module == null) {
            NotificationManager.INSTANCE.sendWarn("Module not found", args[0], 5000);
            ChatUtil.info("§cModule not found: §f" + args[0]);
            return;
        }
        module.toggle();
        ModuleManager.INSTANCE.save();
        boolean on = module.isEnabled();
//        if (on) NotificationManager.success("Module enabled", module.getName());
//        else NotificationManager.info("Module disabled", module.getName());
        ChatUtil.info((on ? "§aEnabled " : "§cDisabled ") + module.getName() + "§7.");
    }
}
