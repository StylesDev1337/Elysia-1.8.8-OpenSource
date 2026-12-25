package dev.elysia.client.config;

import cc.polyfrost.oneconfig.config.Config;
import cc.polyfrost.oneconfig.config.core.ConfigUtils;
import cc.polyfrost.oneconfig.config.options.impl.HUD;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Elysia 唯一配置中枢 —— 磁盘上只有三个 json：
 *
 * <ul>
 *   <li>{@code Elysia/account.json}  —— 微软认证库自己维护，本类不碰；</li>
 *   <li>{@code Elysia/modules.json}  —— 所有模块设置，按模块名分组，全局杂项放 {@code _global}；</li>
 *   <li>{@code Elysia/hud.json}      —— 所有 HUD 元素的位置/缩放/显示开关，按 HUD label 分组。</li>
 * </ul>
 *
 * <p>序列化/反序列化完全复用 OneConfig 的 {@link Config#saveConfig} /
 * {@link Config#parseConfig}，所以 Option / WrappedValue / KeyBind / HUD 的字段类型
 * 与逐模块文件时代完全一致，只是容器换成了「一个文件多模块」+「HUD 独立文件」。
 *
 * <p>HUD 在 OneConfig 里是模块的一个 {@link HUD} option，默认会被序列化进模块节点。
 * 这里在保存时按字段类型把它摘出来写进 hud.json，加载时再合回去，因此 OneConfig
 * 的 Edit HUD 界面照常工作（它只认 Option 对象，不关心落在哪个文件）。
 *
 * <p>全部写入走原子写；读到损坏 JSON 时回退为空对象并记录日志，绝不抛到启动/关服线程。
 */
public final class ModuleConfigStore {

    public static final ModuleConfigStore INSTANCE = new ModuleConfigStore();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_DIR = Paths.get("Elysia");
    private static final Path CONFIG = Paths.get("Elysia", "modules.json");
    private static final Path HUD_CONFIG = Paths.get("Elysia", "hud.json");
    private static final Path LEGACY_CONFIG = Paths.get("Elysia", "config.json");

    /** 这些是系统/基础设施文件，不出现在 .config list 的预设列表里。 */
    private static final Set<String> NON_PRESET_FILES = new HashSet<>(Arrays.asList(
            "modules.json", "hud.json", "account.json", "config.json", "island.json", "installed.json"));

    /** 保留 key：全局杂项（命令前缀等），与模块配置共存于 modules.json。 */
    private static final String GLOBAL_KEY = "_global";

    private JsonObject root;
    private JsonObject hudRoot;

    /**
     * 当前保存目标。null = 主配置 modules.json；非 null = 用 .config load 加载的预设文件名，
     * 之后的保存（自动保存、关服保存、.config save）只会写进这个文件，不碰 modules.json。
     */
    private String activePresetName = null;
    /** 当前加载的预设文件内容（保留文件里其它未知字段，保存时在原对象上更新模块段）。 */
    private JsonObject presetRoot = null;
    /** 旧版单模块预设（如 killaura.json）对应的模块名；null 表示统一格式预设。 */
    private String legacyPresetModule = null;

    private ModuleConfigStore() {}

    private JsonObject root() {
        if (root == null) root = readDisk(CONFIG);
        return root;
    }

    private JsonObject hud() {
        if (hudRoot == null) hudRoot = readDisk(HUD_CONFIG);
        return hudRoot;
    }

    private static JsonObject readDisk(Path path) {
        if (!Files.exists(path)) return new JsonObject();
        try {
            String json = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            JsonElement parsed = new JsonParser().parse(json);
            if (parsed != null && parsed.isJsonObject()) return parsed.getAsJsonObject();
        } catch (Exception e) {
            System.out.println("[Elysia] malformed " + path.getFileName() + ", ignoring: " + e);
        }
        return new JsonObject();
    }

    // ------------------------------------------------------------------
    // 模块配置
    // ------------------------------------------------------------------

    /**
     * 把某个模块当前的 Option 值写盘。
     * 主模式：写进 modules.json，HUD 部分拆到 hud.json；
     * 预设模式：只写当前加载的预设文件（HUD 也一起写进预设的模块段），不碰 modules.json / hud.json。
     */
    public synchronized void saveModule(Config config) {
        String key = moduleKey(config);
        try {
            JsonObject section = Config.saveConfig(new JsonObject(), config);
            if (activePresetName != null) {
                if (legacyPresetModule != null) {
                    // 旧版单模块文件顶层直接是设置项：只回写它对应的那个模块。
                    if (!legacyPresetModule.equals(key)) return;
                    presetRoot = copyObject(section);
                } else {
                    presetRoot.add(key, section);
                }
                flushPreset();
                return;
            }
            // 摘出 HUD option，写进 hud.json（以 HUD label 为 key）
            for (String label : hudLabels(config)) {
                JsonElement hudNode = section.remove(label);
                if (hudNode != null) hud().add(label, hudNode);
            }
            root().add(key, section);
            flushModules();
            flushHud();
        } catch (Exception e) {
            System.out.println("[Elysia] failed to save module config '" + key + "': " + e);
        }
    }

    /** 从 modules.json + hud.json 恢复某个模块的 Option 值。 */
    public synchronized void loadModule(Config config) {
        String key = moduleKey(config);
        JsonElement section = root().get(key);
        JsonObject merged;
        if (section != null && section.isJsonObject()) {
            // 注意用副本：不能把 HUD 节点写回 root() 的 section，否则下次 flushModules 会把
            // HUD 配置重复写进 modules.json。
            merged = copyObject(section.getAsJsonObject());
        } else {
            merged = new JsonObject();
        }
        // 把 hud.json 里对应节点合回模块节点，供 parseConfig 一起解析。
        // 即使 modules.json 里还没有这个模块的节点（只调过 HUD 位置、模块设置从未保存过），
        // 也要让 HUD 位置能单独恢复。
        boolean hasHud = false;
        for (String label : hudLabels(config)) {
            JsonElement hudNode = hud().get(label);
            if (hudNode != null) {
                merged.add(label, hudNode);
                hasHud = true;
            }
        }
        if (!hasHud && (section == null || !section.isJsonObject())) return;
        try {
            Config.parseConfig(merged, config);
        } catch (Exception e) {
            System.out.println("[Elysia] failed to load module config '" + key + "': " + e);
        }
    }

    /** 该模块在 modules.json 里是否已有配置节点（用于旧配置一次性迁移的判定）。 */
    public synchronized boolean hasModule(String moduleName) {
        JsonElement section = root().get(moduleName);
        return section != null && section.isJsonObject();
    }

    private static JsonObject copyObject(JsonObject source) {
        JsonObject copy = new JsonObject();
        if (source != null) {
            for (Map.Entry<String, JsonElement> e : source.entrySet()) {
                copy.add(e.getKey(), e.getValue());
            }
        }
        return copy;
    }

    // ------------------------------------------------------------------
    // 预设配置：读取其它 json 文件 / 列出 / 打开配置目录
    // ------------------------------------------------------------------

    /** 配置文件夹（Elysia/），.config open 打开的就是这里。 */
    public static Path configDir() {
        return CONFIG_DIR;
    }

    /**
     * 列出 Elysia/ 下可直接用 {@code .config load} 加载的预设配置。
     * 只包含该目录顶层的 *.json，排除 modules.json / hud.json / account.json 等系统文件。
     */
    public synchronized List<String> listPresetFiles() {
        List<String> out = new ArrayList<>();
        if (!Files.isDirectory(CONFIG_DIR)) return out;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(CONFIG_DIR, "*.json")) {
            for (Path p : stream) {
                if (!Files.isRegularFile(p)) continue;
                String name = p.getFileName().toString();
                if (NON_PRESET_FILES.contains(name.toLowerCase(Locale.ROOT))) continue;
                out.add(name);
            }
        } catch (IOException e) {
            System.out.println("[Elysia] failed to list config files: " + e);
        }
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    public static final class LoadResult {
        public final boolean success;
        public final int applied;
        public final String message;

        LoadResult(boolean success, int applied, String message) {
            this.success = success;
            this.applied = applied;
            this.message = message;
        }
    }

    private static LoadResult loadFail(String message) {
        return new LoadResult(false, 0, message);
    }

    /**
     * 读取并应用另一个配置文件（与 modules.json 同格式：顶层是"模块名 → 设置对象"，可选 _global）。
     * 只覆盖文件里出现的模块，其它模块保持不变。
     * 加载本身不写任何文件；之后加载文件会成为保存目标（自动保存、关服保存、.config save
     * 都只写进这个预设文件，modules.json / hud.json 不变）。加载 modules.json 自身则切回主配置。
     *
     * <p>同时兼容旧版「单模块文件」：若顶层没有任何模块名且文件名能对应到一个模块
     * （如 killaura.json），就把整个 JSON 当作该模块的设置段。</p>
     */
    public synchronized LoadResult loadPresetFile(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) {
            return loadFail("Usage: .config load <fileName>");
        }
        String name = rawName.trim();
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.contains("..")) {
            return loadFail("Invalid file name: " + name);
        }
        if (!name.toLowerCase(Locale.ROOT).endsWith(".json")) name = name + ".json";
        String lowerName = name.toLowerCase(Locale.ROOT);
        if (lowerName.equals("account.json") || lowerName.equals("hud.json") || lowerName.equals("island.json")
                || lowerName.equals("config.json") || lowerName.equals("installed.json")) {
            return loadFail("Elysia/" + name + " is a managed system file and cannot be loaded as a preset");
        }
        Path dir = CONFIG_DIR.toAbsolutePath().normalize();
        Path file = dir.resolve(name).normalize();
        if (file.getParent() == null || !file.getParent().equals(dir)) {
            return loadFail("Invalid file name: " + rawName);
        }
        if (!Files.isRegularFile(file)) {
            return loadFail("Config file not found: Elysia/" + name);
        }

        JsonObject preset;
        try {
            String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            JsonElement parsed = new JsonParser().parse(json);
            if (parsed == null || !parsed.isJsonObject()) {
                return loadFail(name + " is not a JSON object");
            }
            preset = parsed.getAsJsonObject();
        } catch (Exception e) {
            return loadFail("Malformed JSON in " + name + ": " + e.getMessage());
        }

        // modules.json 是「主配置」：加载它表示回到主配置、保存目标也切回 modules.json。
        // 其它文件是预设：之后的保存只会写进这个预设文件，不碰主配置。
        boolean mainConfig = lowerName.equals("modules.json");
        String previousPresetName = activePresetName;
        JsonObject previousPresetRoot = presetRoot;
        String previousLegacyModule = legacyPresetModule;

        int applied = 0;
        List<String> failed = new ArrayList<>();
        String legacyModuleKey = null;
        for (Module module : ModuleManager.INSTANCE.all()) {
            String key = moduleKey(module);
            JsonElement section = preset.get(key);
            if (section == null || !section.isJsonObject()) continue;
            if (applySection(module, section.getAsJsonObject(), true)) applied++;
            else failed.add(key);
        }

        // 旧版单模块文件：文件名 = 模块名（或小写/去空格后相同）
        if (applied == 0 && failed.isEmpty()) {
            Module legacy = findLegacyModule(name);
            if (legacy != null && applySection(legacy, preset, true)) {
                applied++;
                legacyModuleKey = moduleKey(legacy);
            }
        }

        boolean globalApplied = false;
        JsonElement globalNode = preset.get(GLOBAL_KEY);
        if (globalNode != null && globalNode.isJsonObject()) {
            JsonElement existing = root().get(GLOBAL_KEY);
            JsonObject target;
            if (existing != null && existing.isJsonObject()) {
                target = existing.getAsJsonObject();
            } else {
                target = new JsonObject();
                root().add(GLOBAL_KEY, target);
            }
            for (Map.Entry<String, JsonElement> e : globalNode.getAsJsonObject().entrySet()) {
                if (e.getValue() != null && e.getValue().isJsonPrimitive()) {
                    target.add(e.getKey(), e.getValue().getAsJsonPrimitive());
                }
            }
            globalApplied = true;
        }

        if (applied == 0 && !globalApplied) {
            activePresetName = previousPresetName;
            presetRoot = previousPresetRoot;
            legacyPresetModule = previousLegacyModule;
            return loadFail("No matching module settings in " + name);
        }

        if (mainConfig) {
            activePresetName = null;
            presetRoot = null;
            legacyPresetModule = null;
        } else {
            activePresetName = name;
            presetRoot = preset;
            legacyPresetModule = legacyModuleKey;
        }

        // 加载本身不写任何文件：modules.json / hud.json / 预设文件都保持原样。
        // 之后的保存会写进 activePresetName（或主配置）。
        StringBuilder msg = new StringBuilder();
        msg.append("Loaded ").append(applied).append(" module(s) from ").append(name);
        if (globalApplied) msg.append(" (+ global settings)");
        if (!failed.isEmpty()) msg.append("; failed: ").append(failed);
        if (!mainConfig) msg.append(" -> saves will go to ").append(name);
        else msg.append(" -> saving to modules.json");
        System.out.println("[Elysia] " + msg);
        return new LoadResult(applied > 0 || globalApplied, applied, msg.toString());
    }

    /** 校验并规范化预设文件名；系统文件或非法路径返回 null。 */
    private static String resolvePresetName(String rawName) {
        if (rawName == null) return null;
        String name = rawName.trim();
        if (name.isEmpty() || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.contains("..")) return null;
        if (!name.toLowerCase(Locale.ROOT).endsWith(".json")) name = name + ".json";
        if (NON_PRESET_FILES.contains(name.toLowerCase(Locale.ROOT))) return null;
        return name;
    }

    /**
     * 以当前所有模块的设置快照创建并切换到一个新预设文件。
     * 与 {@link #loadPresetFile(String)} 使用同一套文件名校验，拒绝覆写已有文件。
     */
    public synchronized LoadResult createPreset(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) {
            return loadFail("Usage: create preset <fileName>");
        }
        String name = resolvePresetName(rawName);
        Path dir = CONFIG_DIR.toAbsolutePath().normalize();
        Path file = name == null ? null : dir.resolve(name).normalize();
        if (file == null || file.getParent() == null || !file.getParent().equals(dir)) {
            return loadFail("Invalid file name: " + rawName);
        }
        if (Files.exists(file)) {
            return loadFail("Config file already exists: Elysia/" + name);
        }
        JsonObject preset = new JsonObject();
        int saved = 0;
        for (Module module : ModuleManager.INSTANCE.all()) {
            try {
                preset.add(moduleKey(module), Config.saveConfig(new JsonObject(), module));
                saved++;
            } catch (Exception e) {
                System.out.println("[Elysia] failed to snapshot module '" + moduleKey(module) + "': " + e);
            }
        }
        if (saved == 0) return loadFail("No module settings to save");
        try {
            writeAtomic(file, GSON.toJson(preset).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return loadFail("Failed to write Elysia/" + name + ": " + e.getMessage());
        }
        activePresetName = name;
        presetRoot = preset;
        legacyPresetModule = null;
        String msg = "Created " + name + " with " + saved + " module(s) -> saves will go to " + name;
        System.out.println("[Elysia] " + msg);
        return new LoadResult(true, saved, msg);
    }

    /** 删除一个预设文件；若删除的是当前激活预设，保存目标切回 modules.json。 */
    public synchronized boolean deletePreset(String rawName) {
        String name = resolvePresetName(rawName);
        Path dir = CONFIG_DIR.toAbsolutePath().normalize();
        Path file = name == null ? null : dir.resolve(name).normalize();
        if (file == null || file.getParent() == null || !file.getParent().equals(dir)) return false;
        try {
            if (!Files.deleteIfExists(file)) return false;
        } catch (IOException e) {
            System.out.println("[Elysia] failed to delete Elysia/" + name + ": " + e);
            return false;
        }
        if (name.equalsIgnoreCase(activePresetName)) {
            activePresetName = null;
            presetRoot = null;
            legacyPresetModule = null;
        }
        return true;
    }

    /**
     * @param preferSectionHud true 时如果预设的模块段里自带 HUD 节点就用它，否则用 hud.json 的值；
     *                         false 时始终用 hud.json（主配置的模块段不包含 HUD）。
     */
    private boolean applySection(Config config, JsonObject section, boolean preferSectionHud) {
        try {
            JsonObject merged = copyObject(section);
            for (String label : hudLabels(config)) {
                if (preferSectionHud && merged.has(label)) continue;
                JsonElement hudNode = hud().get(label);
                if (hudNode != null) merged.add(label, hudNode);
            }
            Config.parseConfig(merged, config);
            return true;
        } catch (Exception e) {
            System.out.println("[Elysia] failed to apply config '" + moduleKey(config) + "': " + e);
            return false;
        }
    }

    private static Module findLegacyModule(String fileName) {
        String base = fileName.toLowerCase(Locale.ROOT);
        if (base.endsWith(".json")) base = base.substring(0, base.length() - 5);
        for (Module m : ModuleManager.INSTANCE.all()) {
            String modName = m.getName().toLowerCase(Locale.ROOT);
            if (base.equals(modName) || base.equals(modName.replace(" ", ""))
                    || base.equals(m.getClass().getSimpleName().toLowerCase(Locale.ROOT))) {
                return m;
            }
        }
        return null;
    }

    /** 当前保存目标文件名（modules.json 或当前加载的预设文件名）。 */
    public synchronized String currentSaveTargetName() {
        return activePresetName != null ? activePresetName : "modules.json";
    }

    /** 把当前预设内容写回它自己的文件（只允许写 Elysia/ 下的预设文件）。 */
    private void flushPreset() {
        if (activePresetName == null || presetRoot == null) return;
        Path file = CONFIG_DIR.resolve(activePresetName).normalize();
        Path dir = CONFIG_DIR.toAbsolutePath().normalize();
        if (file.toAbsolutePath().normalize().getParent() == null
                || !file.toAbsolutePath().normalize().getParent().equals(dir)) return;
        writeJson(file, presetRoot);
    }

    /** 反射找出模块里所有 HUD option 的 label（它们在 saveConfig 里作为 key）。 */
    private static List<String> hudLabels(Config config) {
        List<String> labels = new ArrayList<>();
        for (Field field : ConfigUtils.getAllFields(config.getClass())) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) continue;
            if (!HUD.class.isAssignableFrom(field.getType())) continue;
            try {
                Object value = field.get(config);
                if (value instanceof HUD) labels.add(((HUD) value).getLabel());
            } catch (IllegalAccessException ignored) {
            }
        }
        return labels;
    }

    // ------------------------------------------------------------------
    // 全局杂项（command.prefix 等）
    // ------------------------------------------------------------------

    public synchronized Map<String, JsonPrimitive> loadGlobal() {
        Map<String, JsonPrimitive> out = new LinkedHashMap<>();
        JsonElement section = root().get(GLOBAL_KEY);
        if (section == null || !section.isJsonObject()) return out;
        for (Map.Entry<String, JsonElement> e : section.getAsJsonObject().entrySet()) {
            if (e.getValue().isJsonPrimitive()) out.put(e.getKey(), e.getValue().getAsJsonPrimitive());
        }
        return out;
    }

    public synchronized String getGlobal(String key, String def) {
        JsonPrimitive p = getGlobalRaw(key);
        return p == null ? def : p.getAsString();
    }

    public synchronized boolean getGlobalBoolean(String key, boolean def) {
        JsonPrimitive p = getGlobalRaw(key);
        return p == null ? def : p.getAsBoolean();
    }

    public synchronized int getGlobalInt(String key, int def) {
        JsonPrimitive p = getGlobalRaw(key);
        return p == null ? def : p.getAsInt();
    }

    private JsonPrimitive getGlobalRaw(String key) {
        JsonElement section = root().get(GLOBAL_KEY);
        if (section == null || !section.isJsonObject()) return null;
        JsonElement value = section.getAsJsonObject().get(key);
        return value == null || !value.isJsonPrimitive() ? null : value.getAsJsonPrimitive();
    }

    public synchronized void setGlobalBoolean(String key, boolean value) {
        setGlobal(key, new JsonPrimitive(value));
    }

    public synchronized void setGlobalInt(String key, int value) {
        setGlobal(key, new JsonPrimitive(value));
    }

    /** 写单个全局键并立即落盘（setPrefix 走这里，强退不丢）。 */
    public synchronized void setGlobal(String key, JsonPrimitive value) {
        JsonElement existing = root().get(GLOBAL_KEY);
        JsonObject section;
        if (existing != null && existing.isJsonObject()) {
            section = existing.getAsJsonObject();
        } else {
            section = new JsonObject();
            root().add(GLOBAL_KEY, section);
        }
        section.add(key, value);
        if (activePresetName != null && presetRoot != null) {
            JsonObject presetSection;
            JsonElement pe = presetRoot.get(GLOBAL_KEY);
            if (pe != null && pe.isJsonObject()) {
                presetSection = pe.getAsJsonObject();
            } else {
                presetSection = new JsonObject();
                presetRoot.add(GLOBAL_KEY, presetSection);
            }
            presetSection.add(key, value);
            flushPreset();
        } else {
            flushModules();
        }
    }

    public synchronized void saveGlobal(Map<String, JsonPrimitive> values) {
        JsonObject section = new JsonObject();
        for (Map.Entry<String, JsonPrimitive> e : values.entrySet()) section.add(e.getKey(), e.getValue());
        root().add(GLOBAL_KEY, section);
        if (activePresetName != null && presetRoot != null) {
            presetRoot.add(GLOBAL_KEY, copyObject(section));
            flushPreset();
        } else {
            flushModules();
        }
    }

    /** 启动时调用：重载磁盘镜像，并把遗留 config.json 的键一次性迁移进来。 */
    public synchronized void reload() {
        root = readDisk(CONFIG);
        hudRoot = readDisk(HUD_CONFIG);
        activePresetName = null;
        presetRoot = null;
        legacyPresetModule = null;
        migrateLegacy();
    }

    @SuppressWarnings("unchecked")
    private void migrateLegacy() {
        if (!Files.exists(LEGACY_CONFIG)) return;
        try {
            String json = new String(Files.readAllBytes(LEGACY_CONFIG), StandardCharsets.UTF_8);
            JsonElement parsed = new JsonParser().parse(json);
            if (parsed != null && parsed.isJsonObject()) {
                Map<String, JsonPrimitive> globals = loadGlobal();
                for (Map.Entry<String, JsonElement> e : parsed.getAsJsonObject().entrySet()) {
                    if (e.getValue().isJsonPrimitive() && !globals.containsKey(e.getKey())) {
                        globals.put(e.getKey(), e.getValue().getAsJsonPrimitive());
                    }
                }
                saveGlobal(globals);
            }
            Files.deleteIfExists(LEGACY_CONFIG);
            System.out.println("[Elysia] migrated legacy config.json into modules.json");
        } catch (Exception e) {
            System.out.println("[Elysia] failed to migrate legacy config.json: " + e);
        }
    }

    // ------------------------------------------------------------------
    // 落盘
    // ------------------------------------------------------------------

    public synchronized void flushModules() {
        writeJson(CONFIG, root());
    }

    public synchronized void flushHud() {
        writeJson(HUD_CONFIG, hud());
    }

    private static void writeJson(Path path, JsonObject object) {
        try {
            writeAtomic(path, GSON.toJson(object).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            System.out.println("[Elysia] failed to save " + path.getFileName() + ": " + e);
        }
    }

    /** 原子写：先写同目录临时文件再改名，写到一半崩溃也不会留下半截 JSON。 */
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
            Files.deleteIfExists(tmp);
        }
    }

    private static String moduleKey(Config config) {
        if (config.mod != null && config.mod.name != null && !config.mod.name.isEmpty()) {
            return config.mod.name;
        }
        return config.getClass().getSimpleName();
    }
}
