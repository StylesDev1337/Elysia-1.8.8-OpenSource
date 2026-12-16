package dev.elysia.client.command;

import java.util.List;

/** 一条指令。子类实现 {@link #execute(String, String[])}，由 CommandManager 统一注册与分发。 */
public abstract class Command {

    private final String name;
    private final String usage;
    private final String description;

    protected Command(String name, String usage, String description) {
        this.name = name.toLowerCase();
        this.usage = usage;
        this.description = description;
    }

    /** @param label 用户输入的指令名（可能是别名） @param args 参数（已按空白切分） */
    public abstract void execute(String label, String[] args);

    public String getName() { return name; }
    public String getUsage() { return usage; }
    public String getDescription() { return description; }

    /** 别名，默认无。 */
    public List<String> getAliases() { return java.util.Collections.emptyList(); }

    /**
     * 参数补全候选（返回完整的参数值，不含指令前缀/前面的参数）。
     * 由 {@link CommandManager#complete(String)} 统一按 partial 前缀过滤。
     *
     * @param argIndex 当前正在输入的参数下标（0 起）
     * @param partial  已输入的部分（小写；实现类可忽略）
     */
    public List<String> getSuggestions(int argIndex, String partial) {
        return java.util.Collections.emptyList();
    }
}
