package dev.elysia.launcher.auth;

/** 一个已保存的 Microsoft / Minecraft 账号。 */
public class Account {

    public String uuid = "";
    public String name = "";
    /** Microsoft OAuth refresh token，用来在 Minecraft token 过期后重新换票。 */
    public String refreshToken = "";
    /** Minecraft services 的 access token（不是 Microsoft 的 access token）。 */
    public String accessToken = "";
    public long accessTokenExpiresAt = 0L;
    public String skinUrl = "";
    public long addedAt = 0L;
    public long lastUsedAt = 0L;

    public boolean hasFreshToken(long now) {
        return accessToken != null && !accessToken.isEmpty()
                && accessTokenExpiresAt > now + 5L * 60L * 1000L;
    }

    public Account copy() {
        Account a = new Account();
        a.uuid = uuid;
        a.name = name;
        a.refreshToken = refreshToken;
        a.accessToken = accessToken;
        a.accessTokenExpiresAt = accessTokenExpiresAt;
        a.skinUrl = skinUrl;
        a.addedAt = addedAt;
        a.lastUsedAt = lastUsedAt;
        return a;
    }
}
