package net.mrtom.market;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Zugriff auf die Einstellungen der mitgelieferten Mod LyricsPlus */
final class Lyrics {

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName("com.lyricsplus." + name);
    }

    private static Object config() throws Exception {
        return type("config.Config").getMethod("get").invoke(null);
    }

    private static Field field(String name) throws Exception {
        return type("config.Config").getField(name);
    }

    static boolean flag(String name) {
        try {
            return field(name).getBoolean(config());
        } catch (Exception e) {
            return false;
        }
    }

    static int number(String name) {
        try {
            return field(name).getInt(config());
        } catch (Exception e) {
            return 0;
        }
    }

    static void set(String name, Object value) {
        try {
            field(name).set(config(), value);
            type("config.Config").getMethod("markDirty").invoke(null);
        } catch (Exception e) {
            System.err.println("market: Lyrics-Einstellung " + name + ": " + e);
        }
    }

    // Bildschirmtext und schwebender Text unabhaengig voneinander schalten
    static boolean screenText() {
        return flag("showLyrics") && !(flag("world3d") && flag("worldHideFlat"));
    }

    static boolean worldText() {
        return flag("showLyrics") && flag("world3d");
    }

    static void texts(boolean screen, boolean world) {
        set("showLyrics", screen || world);
        set("world3d", world);
        set("worldHideFlat", !screen);
    }

    /** Wechselt zur naechsten Auswahl, z.B. bei der Platzierung */
    static void cycle(String name) {
        try {
            Object[] values = field(name).getType().getEnumConstants();
            Enum<?> current = (Enum<?>) field(name).get(config());
            set(name, values[(current.ordinal() + 1) % values.length]);
        } catch (Exception e) {
            System.err.println("market: " + e);
        }
    }

    static String choice(String name) {
        try {
            String value = String.valueOf(field(name).get(config()));
            return switch (value) {
                case "SCATTER" -> "Verstreut";
                case "CENTER" -> "Mitte";
                case "FOLLOW" -> "Folgt dir";
                default -> value;
            };
        } catch (Exception e) {
            return "-";
        }
    }

    static String presetName(int index) {
        try {
            if (index < 0) return "Wählen";
            Object[] looks = type("config.Look").getEnumConstants();
            return (String) type("config.Look").getField("label").get(looks[index % looks.length]);
        } catch (Exception e) {
            return "-";
        }
    }

    static int nextPreset(int index) {
        try {
            Object[] looks = type("config.Look").getEnumConstants();
            int next = (index + 1) % looks.length;
            Method apply = type("config.Look").getMethod("apply", type("config.Config"));
            apply.invoke(looks[next], config());
            type("config.Config").getMethod("markDirty").invoke(null);
            return next;
        } catch (Exception e) {
            System.err.println("market: " + e);
            return index;
        }
    }
}
