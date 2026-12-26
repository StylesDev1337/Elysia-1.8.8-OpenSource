package dev.elysia.client.command.impl;

import dev.elysia.client.command.Command;
import dev.elysia.client.command.CommandManager;
import dev.elysia.client.util.player.ChatUtil;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** .help [command] —— 列出所有指令，或查看单条指令详情。 */
public final class HelpCommand extends Command {

    public static final HelpCommand INSTANCE = new HelpCommand();
    private HelpCommand() { super("help", ".help [command]", "List all commands"); }

    @Override
    public List<String> getSuggestions(int argIndex, String partial) {
        return argIndex == 0 ? CommandManager.INSTANCE.labels() : Collections.emptyList();
    }

    @Override
    public void execute(String label, String[] args) {
        String prefix = CommandManager.INSTANCE.getPrefix();
        if (args.length >= 1) {
            Command c = CommandManager.INSTANCE.get(args[0]);
            if (c == null) {
                ChatUtil.info("§cUnknown command: §f" + args[0]);
                return;
            }
            ChatUtil.info("§b" + prefix + c.getName() + " §7- " + c.getDescription());
            ChatUtil.info("§7Usage: §f" + usageOf(c, prefix));
            if (!c.getAliases().isEmpty()) {
                ChatUtil.info("§7Aliases: §f" + String.join(", ", c.getAliases()));
            }
            return;
        }

        // all() 含别名映射，用 LinkedHashSet 去重，保持注册顺序
        Set<Command> unique = new LinkedHashSet<>(CommandManager.INSTANCE.all());
        ChatUtil.info("§bCommands §7(" + unique.size() + "):");
        for (Command c : unique) {
            ChatUtil.info("  §f" + prefix + c.getName() + " §7- " + c.getDescription());
        }
        ChatUtil.info("§7" + prefix + "help <command> §7for details, §fTab §7to complete.");
    }

    /** usage 字段以 "." 开头，换成当前自定义前缀。 */
    private static String usageOf(Command c, String prefix) {
        String usage = c.getUsage();
        return usage.startsWith(".") ? prefix + usage.substring(1) : usage;
    }
}
