package dev.elysia.client.command;

import dev.elysia.client.util.notification.NotificationManager;
import com.google.gson.JsonPrimitive;
import dev.elysia.client.config.ModuleConfigStore;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.SendMessageEvent;
import dev.elysia.client.util.player.ChatUtil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 指令管理器（单例）。
 *
 * <p>监听 {@link SendMessageEvent}：玩家发送以 prefix（默认 "."）开头的消息时，
 * 取消事件（不发给服务器）并交给注册的 {@link Command} 处理。
 */
public final class CommandManager {

    public static final CommandManager INSTANCE = new CommandManager();
    private CommandManager() {}

    private final Map<String, Command> commands = new LinkedHashMap<>();

    public void register(Command command) {
        commands.put(command.getName(), command);
        for (String alias : command.getAliases()) {
            commands.put(alias.toLowerCase(), command);
        }
    }

    public Command get(String name) {
        return name == null ? null : commands.get(name.toLowerCase());
    }

    public Collection<Command> all() {
        return commands.values();
    }

    /** 所有可补全的指令名（含别名），注册顺序。 */
    public List<String> labels() {
        return new ArrayList<>(commands.keySet());
    }

    private static final String PREFIX_KEY = "command.prefix";

    public String getPrefix() {
        return ModuleConfigStore.INSTANCE.getGlobal(PREFIX_KEY, ".");
    }

    public void setPrefix(String prefix) {
        ModuleConfigStore.INSTANCE.setGlobal(PREFIX_KEY, new JsonPrimitive(prefix));
    }

    /** 是否是一条客户端指令（用于聊天历史过滤、发包拦截、补全与提示）。 */
    public boolean isCommand(String message) {
        String prefix = getPrefix();
        return message != null && !prefix.isEmpty() && message.startsWith(prefix);
    }

    /**
     * 当前正在输入的"词"的补全候选（完整词，不含前面已输入的部分）。
     * 指令名级取注册名+别名，参数级交给 {@link Command#getSuggestions(int, String)}。
     */
    public List<String> complete(String input) {
        if (!isCommand(input)) return Collections.emptyList();
        String prefix = getPrefix();
        String body = input.substring(prefix.length());
        String[] raw = body.split(" ", -1);

        List<String> candidates;
        String partial;
        boolean sortNames;
        if (raw.length <= 1) {
            // GuiChat 会删掉"当前词"再写入候选，所以指令名候选必须带上前缀
            // （输入 "." 按 Tab 时词是 "."，替换成 ".bind" 才不会丢前缀）。
            partial = (prefix + (raw.length == 0 ? "" : raw[0])).toLowerCase(Locale.ROOT);
            candidates = new ArrayList<>();
            for (String label : labels()) candidates.add(prefix + label); // 含别名
            sortNames = true;
        } else {
            Command c = commands.get(raw[0].toLowerCase(Locale.ROOT));
            if (c == null) return Collections.emptyList();
            partial = raw[raw.length - 1].toLowerCase(Locale.ROOT);
            candidates = c.getSuggestions(raw.length - 2, partial);
            sortNames = false; // 参数候选保留实现类给的优先级（如 none 最前）
        }

        List<String> out = new ArrayList<>();
        for (String s : candidates) {
            if (s != null && !s.isEmpty()
                    && s.toLowerCase(Locale.ROOT).startsWith(partial)
                    && !out.contains(s)) out.add(s);
        }
        if (sortNames) Collections.sort(out);
        return out;
    }

    /** 聊天输入框上方显示的提示行；非指令输入返回 null。 */
    public String hint(String input) {
        if (!isCommand(input)) return null;
        String prefix = getPrefix();
        String[] raw = input.substring(prefix.length()).split(" ", -1);

        if (raw.length <= 1) {
            List<String> names = complete(input);
            if (names.isEmpty()) return "§7No command matches  §8| §f" + prefix + "help";
            return "§7Commands: §f" + join(names, 6)
                    + (names.size() > 6 ? " §8..." : "") + "  §8| §fTab §7to complete";
        }

        Command c = commands.get(raw[0].toLowerCase(Locale.ROOT));
        if (c == null) {
            return "§cUnknown command §f" + raw[0] + " §8| §7" + prefix + "help";
        }
        String line = "§f" + usageOf(c, prefix) + " §8- §7" + c.getDescription();
        List<String> sug = complete(input);
        if (!sug.isEmpty()) {
            line += "  §8| §f" + join(sug, 4) + (sug.size() > 4 ? " §8..." : "");
        }
        return line;
    }

    /** usage 字段以 "." 开头，换成当前自定义前缀。 */
    public static String usageOf(Command c, String prefix) {
        String usage = c.getUsage();
        return usage != null && usage.startsWith(".") ? prefix + usage.substring(1) : usage;
    }

    private static String join(List<String> values, int limit) {
        StringBuilder sb = new StringBuilder();
        int n = Math.min(values.size(), limit);
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(" §7, §f");
            sb.append(values.get(i));
        }
        return sb.toString();
    }

    @Event
    public void onSendMessage(SendMessageEvent event) {
        String message = event.getMessage();
        if (!isCommand(message)) return;

        event.setCancelled(true);
        handle(message);
    }

    public void handle(String raw) {
        String prefix = getPrefix();
        if (!raw.startsWith(prefix)) return;

        String[] parts = raw.substring(prefix.length()).trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) return;

        String label = parts[0].toLowerCase();
        String[] args = new String[Math.max(0, parts.length - 1)];
        System.arraycopy(parts, 1, args, 0, args.length);

        Command command = commands.get(label);
        if (command == null) {
            NotificationManager.INSTANCE.sendDisable("Unknown command", label, 3000);
            ChatUtil.info("§cUnknown command: §f" + label);
            ChatUtil.info("§7Try §f" + prefix + "help §7for a list.");
            return;
        }
        try {
            command.execute(label, args);
        } catch (Exception e) {
            NotificationManager.INSTANCE.sendDisable("Command failed", label + " - " + e.getMessage(), 5000);
            ChatUtil.info("§cCommand failed: " + e.getMessage());
        }
    }
}
