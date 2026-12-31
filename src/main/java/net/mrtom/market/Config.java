package net.mrtom.market;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Config {

    public boolean autoAfk = true;
    public int afkSeconds = 30;
    public boolean inMenus = false;
    public boolean bars = true;
    public boolean hideHud = true;
    public boolean showTime = true;
    public int shotSeconds = 10;
    public boolean random = true;
    public boolean environment = true;
    public boolean mobs = true;
    public List<Shot> order = new ArrayList<>();
    public List<Shot> disabled = new ArrayList<>();

    public boolean lyrics = false;
    public int lyricsSize = 5;
    public int lyricsHeight = 4;
    public int lyricsDistance = 12;
    public int lyricsColor = 0;
    public int lyricsOffsetMs = 0;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("market.json");
    private static Config instance;

    public static Config get() {
        if (instance == null) {
            try {
                if (Files.exists(FILE)) instance = GSON.fromJson(Files.readString(FILE), Config.class);
            } catch (Exception e) {
                instance = null;
            }
            if (instance == null) instance = new Config();
            // Unbekannte oder neue Einstellungen ergaenzen
            instance.order.removeIf(s -> s == null);
            for (Shot shot : Shot.values()) if (!instance.order.contains(shot)) instance.order.add(shot);
        }
        return instance;
    }

    public static void save() {
        try {
            Files.writeString(FILE, GSON.toJson(get()));
        } catch (IOException e) {
            System.err.println("market: Einstellungen nicht gespeichert: " + e);
        }
    }
}
