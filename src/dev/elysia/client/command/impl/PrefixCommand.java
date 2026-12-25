package dev.elysia.client.command.impl;

import dev.elysia.client.util.notification.NotificationManager;
import dev.elysia.client.command.Command;
import dev.elysia.client.command.CommandManager;
import dev.elysia.client.util.player.ChatUtil;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** .prefix [char] —— 查看或修改指令前缀。 */
public final class PrefixCommand extends Command {

    public static final PrefixCommand INSTANCE = new PrefixCommand();
    private PrefixCommand() { super("prefix", ".prefix [char]", "Change command prefix"); }

    private static final List<String> PREFIXES = Arrays.asList(
            ".", ",", "!", "#", "$", ">", ";", ":", "@", "&", "-", "+", "=", "~");

    @Override
    public List<String> getSuggestions(int argIndex, String partial) {
        return argIndex == 0 ? PREFIXES : Collections.emptyList();
    }

    @Override
    public void execute(String label, String[] args) {
        if (args.length < 1) {
            ChatUtil.info("§7Prefix is §f" + CommandManager.INSTANCE.getPrefix());
            ChatUtil.info("§7Usage: §f" + usageWithPrefix());
            return;
        }
        String prefix = args[0];
        if (prefix.length() != 1) {
            NotificationManager.INSTANCE.sendWarn("Invalid prefix", "Must be a single character", 5000);
            ChatUtil.info("§cPrefix must be a single character.");
            return;
        }
        CommandManager.INSTANCE.setPrefix(prefix);
        NotificationManager.INSTANCE.sendSuccess("Prefix changed", "Now use " + prefix + " for commands", 5000);
        ChatUtil.info("§aPrefix set to §f" + prefix);
    }

    private String usageWithPrefix() {
        return CommandManager.INSTANCE.getPrefix() + "prefix [char]";
    }
}
