package dev.elysia.client.command.impl;

import dev.elysia.client.util.notification.NotificationManager;
import dev.elysia.client.command.Command;
import dev.elysia.client.command.CommandManager;
import dev.elysia.client.config.ModuleConfigStore;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.util.player.ChatUtil;

import java.awt.Desktop;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * .config load &lt;fileName&gt; —— 读取并应用 Elysia/ 下的其它 json 配置（与 modules.json 同格式）。
 * 之后的保存会写进这个加载的 json，不写 modules.json；加载 modules.json 本身则回到主配置。
 * .config save —— 立即把当前配置保存到当前目标（加载的预设文件，或 modules.json）。
 * .config list —— 列出可加载的预设配置（不含 hud.json / modules.json / account.json 等）
 * .config open —— 打开配置文件夹
 */
public final class ConfigCommand extends Command {

    public static final ConfigCommand INSTANCE = new ConfigCommand();

    private ConfigCommand() {
        super("config", ".config <load|save|list|open> [fileName]", "Load/save/list/open config files");
    }

    @Override
    public List<String> getAliases() {
        return Collections.singletonList("cfg");
    }

    @Override
    public List<String> getSuggestions(int argIndex, String partial) {
        if (argIndex == 0) return Arrays.asList("load", "save", "list", "open");
        if (argIndex == 1) return ModuleConfigStore.INSTANCE.listPresetFiles();
        return Collections.emptyList();
    }

    @Override
    public void execute(String label, String[] args) {
        if (args.length == 0) {
            printUsage();
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("load".equals(sub)) {
            if (args.length < 2) {
                ChatUtil.info("§cUsage: §f" + usage() + " load <fileName>");
                return;
            }
            ModuleConfigStore.LoadResult result = ModuleConfigStore.INSTANCE.loadPresetFile(args[1]);
            if (result.success) {
                ChatUtil.info("§a" + result.message);
                NotificationManager.INSTANCE.sendSuccess("Config", result.message, 4000);
            } else {
                ChatUtil.info("§c" + result.message);
                NotificationManager.INSTANCE.sendWarn("Config", result.message, 5000);
            }
        } else if ("save".equals(sub)) {
            ModuleManager.INSTANCE.save();
            String target = ModuleConfigStore.INSTANCE.currentSaveTargetName();
            String msg = "Saved config to " + target;
            ChatUtil.info("§a" + msg);
            NotificationManager.INSTANCE.sendSuccess("Config", msg, 3000);
        } else if ("list".equals(sub)) {
            List<String> files = ModuleConfigStore.INSTANCE.listPresetFiles();
            if (files.isEmpty()) {
                ChatUtil.info("§7No preset config files in §fElysia/§7. Put a .json file there and use §f"
                        + CommandManager.INSTANCE.getPrefix() + "config load <name>");
                return;
            }
            ChatUtil.info("§bConfig files §7(" + files.size() + "):");
            for (String f : files) ChatUtil.info("  §f- §a" + f);
            ChatUtil.info("§7Use §f" + CommandManager.INSTANCE.getPrefix() + "config load <fileName> §7to apply one.");
        } else if ("open".equals(sub)) {
            ConfigCommand.openConfigFolder();
        } else {
            ChatUtil.info("§cUnknown sub-command: §f" + args[0]);
            printUsage();
        }
    }

    private void printUsage() {
        String p = CommandManager.INSTANCE.getPrefix();
        ChatUtil.info("§bConfig §7- " + getDescription());
        ChatUtil.info("  §f" + p + "config load <fileName> §7- Load and apply another config file");
        ChatUtil.info("  §f" + p + "config save §7- Save current config to the loaded json (or modules.json)");
        ChatUtil.info("  §f" + p + "config list §7- List available config files");
        ChatUtil.info("  §f" + p + "config open §7- Open the config folder");
    }

    private String usage() {
        return CommandManager.INSTANCE.getPrefix() + "config";
    }

    public static void openConfigFolder() {
        final Path dir = ModuleConfigStore.configDir().toAbsolutePath().normalize();
        try {
            Files.createDirectories(dir);
        } catch (Exception e) {
            ChatUtil.info("§cCould not create config folder: §f" + e.getMessage());
            return;
        }
        ChatUtil.info("§7Opening config folder: §f" + dir);
        Thread t = new Thread(() -> {
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                    Desktop.getDesktop().open(dir.toFile());
                } else {
                    new ProcessBuilder("explorer.exe", dir.toString()).start();
                }
            } catch (Throwable e) {
                try {
                    new ProcessBuilder("explorer.exe", dir.toString()).start();
                } catch (Throwable ignored) {
                    System.err.println("[Elysia] failed to open config folder: " + e);
                }
            }
        }, "Elysia-ConfigOpen");
        t.setDaemon(true);
        t.start();
    }
}
