package dev.elysia.client.util.player;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.util.HashSet;
import java.util.Set;

/**
 * Friend 列表管理（单例）。数据存 Elysia/friends.json，是一个 JSON 字符串数组。
 */
public final class FriendManager {

    public static final FriendManager INSTANCE = new FriendManager();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File FILE = new File("Elysia", "friends.json");
    private static final Type TYPE = new TypeToken<Set<String>>() {}.getType();

    private final Set<String> friends = new HashSet<>();

    private FriendManager() {
        load();
    }

    public boolean isFriend(String name) {
        if (name == null) return false;
        // 大小写不敏感匹配，避免 ImNotElysia_ / imnotelysia_ 不一致
        for (String f : friends) {
            if (f.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    public void addFriend(String name) {
        if (name == null || name.isEmpty()) return;
        friends.add(name);
    }

    public void removeFriend(String name) {
        if (name == null) return;
        friends.removeIf(f -> f.equalsIgnoreCase(name));
    }

    public Set<String> getFriends() {
        return friends;
    }

    public void toggleFriend(String name) {
        if (isFriend(name)) removeFriend(name);
        else addFriend(name);
    }

    public void load() {
        try {
            if (!FILE.exists()) return;
            try (FileReader r = new FileReader(FILE)) {
                Set<String> loaded = GSON.fromJson(r, TYPE);
                if (loaded != null) {
                    friends.clear();
                    friends.addAll(loaded);
                }
            }
        } catch (Exception ignored) {
        }
    }

    public void save() {
        try {
            if (!FILE.getParentFile().exists()) FILE.getParentFile().mkdirs();
            try (FileWriter w = new FileWriter(FILE)) {
                GSON.toJson(friends, w);
            }
        } catch (Exception ignored) {
        }
    }
}