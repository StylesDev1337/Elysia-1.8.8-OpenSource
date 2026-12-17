package dev.elysia.launcher.update;

/** 更新源返回的一份版本信息。 */
public class ReleaseInfo {
    public String version = "";
    public String downloadUrl = "";
    public String sha256 = "";
    public long size = 0L;
    public String notes = "";
    public String title = "";
    public String source = "";

    public boolean hasHash() {
        return sha256 != null && !sha256.trim().isEmpty();
    }
}
