package dev.elysia.client.music.util.data;

import java.time.LocalTime;

public class StringUtil {

    public static boolean arrayContains(String[] array, String target, boolean ignoreCase) {
        for (String s : array) {
            if (s.equals(target) || (ignoreCase && s.equalsIgnoreCase(target))) return true;
        }
        return false;
    }

    public static String capitalizeFirstLetter(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        return input.substring(0, 1).toUpperCase() + input.substring(1).toLowerCase();
    }

    public static String getGreeting() {
        LocalTime now = LocalTime.now();

        if (now.isBefore(LocalTime.NOON)) {
            return "早上好";
        } else if (now.isBefore(LocalTime.of(18, 0))) {
            return "中午好";
        } else if (now.isBefore(LocalTime.of(22, 0))) {
            return "下午好";
        } else if (now.isBefore(LocalTime.MIDNIGHT)) {
            return "晚上好";
        } else if (now.equals(LocalTime.MIDNIGHT)) {
            return "午夜";
        } else {
            return "清晨";
        }
    }

    public static String convertMillisToMinSec(long millis) {
        long totalSeconds = millis / 1000;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        return String.format("%01d:%02d", minutes, seconds);
    }

    public static String getSubstringBefore(String fullString, String delimiter) {
        int index = fullString.indexOf(delimiter);
        if (index == -1) {
            return fullString;
        }
        return fullString.substring(0, index);
    }
}
