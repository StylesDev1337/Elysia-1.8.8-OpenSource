package dev.elysia.client.music.util.data;

import net.minecraft.util.ResourceLocation;

import java.io.InputStream;

public class ResourceUtil {

    public static ResourceLocation getResource(String fileName, ResourceType type) {
        String folder = "";
        switch (type) {
            case FONT:
                folder = "font/";
                break;
            case ICON:
                folder = "icon/";
                break;
            case IMAGE:
                folder = "img/";
                break;
            case VIDEO:
                folder = "video/";
                break;
            default:
                break;
        }
        return new ResourceLocation("client/music/" + folder + fileName);
    }

    public static InputStream getResourceAsStream(String fileName, ResourceType type) {
        try {
            String folder = "";
            switch (type) {
                case FONT:
                    folder = "font/";
                    break;
                case ICON:
                    folder = "icon/";
                    break;
                case IMAGE:
                    folder = "img/";
                    break;
                case VIDEO:
                    folder = "video/";
                    break;
                default:
                    break;
            }
            String location = "/client/music/" + folder + fileName;
            return ResourceUtil.class.getResourceAsStream(location);
        } catch (Exception e) {
            return null;
        }
    }
}
