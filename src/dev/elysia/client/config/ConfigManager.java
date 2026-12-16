package dev.elysia.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全局配置中心（单例）。
 *
 * <p>用一个扁平的 key → 值映射保存杂项设置（前缀、各类开关等），落盘到 Elysia/config.json。
 * 模块自身的 enabled / key / config 仍由 ModuleManager 负责，两者互不干扰。
 *
 * <p>读写示例：
 * <pre>{@code
 * String p = ConfigManager.INSTANCE.get("command.prefix", ".");
 * ConfigManager.INSTANCE.set("command.prefix", "!");
 * }</pre>
 */
public final class ConfigManager {

    public static final ConfigManager INSTANCE = new ConfigManager();
    private ConfigManager() {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG = Paths.get("Elysia", "config.json");

    private final Map<String, JsonPrimitive> values = new LinkedHashMap<>();

    public String get(String key, String def) {
        JsonPrimitive p = values.get(key);
        return p == null ? def : p.getAsString();
    }

    public boolean getBoolean(String key, boolean def) {
        JsonPrimitive p = values.get(key);
        return p == null ? def : p.getAsBoolean();
    }

    public int getInt(String key, int def) {
        JsonPrimitive p = values.get(key);
        return p == null ? def : p.getAsInt();
    }

    public double getDouble(String key, double def) {
        JsonPrimitive p = values.get(key);
        return p == null ? def : p.getAsDouble();
    }

    public void set(String key, Object value) {
        if (value instanceof Number) values.put(key, new JsonPrimitive((Number) value));
        else if (value instanceof Boolean) values.put(key, new JsonPrimitive((Boolean) value));
        else values.put(key, new JsonPrimitive(String.valueOf(value)));
    }

    public Map<String, JsonPrimitive> all() {
        return values;
    }

    public void load() {
        values.clear(); // 允许重复 load：先丢弃内存里的旧值，以磁盘为准
        if (!Files.exists(CONFIG)) return;
        try {
            String json = new String(Files.readAllBytes(CONFIG), StandardCharsets.UTF_8);
            JsonElement parsed = new JsonParser().parse(json);
            if (!parsed.isJsonObject()) return;
            JsonObject root = parsed.getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                if (e.getValue().isJsonPrimitive()) {
                    values.put(e.getKey(), e.getValue().getAsJsonPrimitive());
                }
            }
        } catch (IOException e) {
            // 不能往上抛：load() 在 Minecraft.startGame 里调用，抛了会中断游戏启动
            System.out.println("[Elysia] failed to load config.json, using defaults: " + e);
        } catch (RuntimeException e) {
            System.out.println("[Elysia] malformed config.json, ignoring: " + e);
        }
    }

    public void save() {
        JsonObject root = new JsonObject();
        for (Map.Entry<String, JsonPrimitive> e : values.entrySet()) {
            root.add(e.getKey(), e.getValue());
        }
        try {
            writeAtomic(CONFIG, GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // 不能往上抛：save() 在 Minecraft.shutdown() 里调用，抛了会卡住退出流程
            System.out.println("[Elysia] failed to save config.json: " + e);
        }
    }

    /**
     * 原子写：先写同目录临时文件再改名，写到一半崩溃也不会留下半截 JSON。
     * Module.save() 复用此方法。
     */
    public static void writeAtomic(Path target, byte[] data) throws IOException {
        Path dir = target.getParent();
        if (dir != null) Files.createDirectories(dir);
        Path tmp = dir != null
                ? Files.createTempFile(dir, target.getFileName().toString(), ".tmp")
                : Files.createTempFile(target.getFileName().toString(), ".tmp");
        try {
            Files.write(tmp, data);
            try {
                Files.move(tmp, target,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp); // 改名成功后已是 no-op；失败时清掉半截临时文件
        }
    }
}
