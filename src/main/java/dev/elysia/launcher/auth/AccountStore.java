package dev.elysia.launcher.auth;

import dev.elysia.launcher.core.AppPaths;
import dev.elysia.launcher.core.ConfigStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** accounts.json 的读写（位置：%APPDATA%/ElysiaLauncher/accounts.json）。 */
public final class AccountStore {

    public static class Data {
        public String activeUuid = "";
        public List<Account> accounts = new ArrayList<>();
    }

    private final Path file;
    private final Data data;

    public AccountStore() {
        this.file = AppPaths.accountsFile();
        this.data = load();
    }

    private Data load() {
        if (!Files.isRegularFile(file)) return new Data();
        try {
            String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            Data d = ConfigStore.gson().fromJson(json, Data.class);
            if (d == null) return new Data();
            if (d.accounts == null) d.accounts = new ArrayList<>();
            if (d.activeUuid == null) d.activeUuid = "";
            return d;
        } catch (Exception e) {
            System.err.println("[Launcher] 读取 accounts.json 失败: " + e);
            return new Data();
        }
    }

    public List<Account> accounts() {
        return data.accounts;
    }

    public Account active() {
        if (data.activeUuid == null || data.activeUuid.isEmpty()) return null;
        for (Account a : data.accounts) {
            if (data.activeUuid.equalsIgnoreCase(a.uuid)) return a;
        }
        return null;
    }

    public Account find(String uuid) {
        if (uuid == null) return null;
        for (Account a : data.accounts) {
            if (uuid.equalsIgnoreCase(a.uuid)) return a;
        }
        return null;
    }

    public void setActive(String uuid) {
        data.activeUuid = uuid == null ? "" : uuid;
        Account a = active();
        if (a != null) a.lastUsedAt = System.currentTimeMillis();
        save();
    }

    /** 添加或更新（按 uuid 匹配）并设为当前账号。 */
    public Account upsert(MicrosoftAuth.Session session) {
        Account a = find(session.uuid());
        if (a == null) {
            a = new Account();
            a.uuid = session.uuid();
            a.addedAt = System.currentTimeMillis();
            data.accounts.add(a);
        }
        a.name = session.name();
        a.refreshToken = session.refreshToken();
        a.accessToken = session.accessToken();
        a.accessTokenExpiresAt = session.expiresAt();
        if (session.skinUrl() != null && !session.skinUrl().isEmpty()) a.skinUrl = session.skinUrl();
        a.lastUsedAt = System.currentTimeMillis();
        data.activeUuid = a.uuid;
        save();
        return a;
    }

    public void updateTokens(Account a, MicrosoftAuth.Session s) {
        a.name = s.name();
        a.accessToken = s.accessToken();
        a.accessTokenExpiresAt = s.expiresAt();
        if (s.refreshToken() != null && !s.refreshToken().isEmpty()) a.refreshToken = s.refreshToken();
        if (s.skinUrl() != null && !s.skinUrl().isEmpty()) a.skinUrl = s.skinUrl();
        save();
    }

    public void remove(String uuid) {
        data.accounts.removeIf(a -> a.uuid.equalsIgnoreCase(uuid));
        if (uuid != null && uuid.equalsIgnoreCase(data.activeUuid)) {
            data.activeUuid = data.accounts.isEmpty() ? "" : data.accounts.get(0).uuid;
        }
        save();
    }

    public void save() {
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, ConfigStore.gson().toJson(data).getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            System.err.println("[Launcher] 保存 accounts.json 失败: " + e);
        }
    }
}
