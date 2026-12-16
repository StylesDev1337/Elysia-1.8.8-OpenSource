package cc.polyfrost.oneconfig.config.data;

/**
 * Categories a mod can belong to in the OneConfig GUI.
 * <p>
 * Replaces the category enum that the Southside fork pulled in from its own
 * module system, so this config system has no dependency on any client code.
 */
public enum ModCategory {
    Combat("combat"),
    Misc("misc"),
    Player("player"),
    Render("render"),
    Hud("hud");

    public final String iconName;

    ModCategory(String iconName) {
        this.iconName = iconName;
    }
}
