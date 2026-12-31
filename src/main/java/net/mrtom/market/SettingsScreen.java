package net.mrtom.market;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Menue fuer Kamerafahrt und Sky Lyrics */
public class SettingsScreen extends Screen {

    private static final String[] PAGES = {"Kamerafahrt", "Reihenfolge", "Sky Lyrics"};

    private record Row(int y, String label) {}

    private final List<Row> rows = new ArrayList<>();
    private int page;
    private int rowY;
    private int step;
    private boolean waitingForKey;

    public SettingsScreen() {
        super(Component.literal("Einstellungen"));
    }

    private int left() { return width / 2 - 150; }

    @Override
    protected void init() {
        rebuild();
    }

    private void rebuild() {
        clearWidgets();
        rows.clear();
        Config c = Config.get();
        for (int i = 0; i < PAGES.length; i++) {
            int target = i;
            button(left() + i * 101, 8, 98, (page == i ? "> " : "") + PAGES[i], () -> page = target);
        }
        step = Math.max(13, Math.min(22, (height - 62) / 11));
        rowY = 34;
        if (page == 0) {
            row("Kamerafahrt jetzt starten");
            button(left() + 190, rowY, 110, "Start", () -> {
                minecraft.gui.setScreen(null);
                Cinematic.start();
            });
            next();
            row("Taste an/aus");
            button(left() + 190, rowY, 88,
                    waitingForKey ? "Taste..." : MarketMod.afkKey.getTranslatedKeyMessage().getString(),
                    () -> waitingForKey = true);
            button(left() + 280, rowY, 20, "x", () -> bind(InputConstants.UNKNOWN));
            next();
            toggle("Starten, wenn du AFK bist", () -> c.autoAfk, v -> c.autoAfk = v);
            number("Start nach (s)", () -> c.afkSeconds, v -> c.afkSeconds = v, 10, 10, 600);
            toggle("Auch im Chat und Pause-Menue", () -> c.inMenus, v -> c.inMenus = v);
            toggle("Schwarze Balken", () -> c.bars, v -> c.bars = v);
            toggle("HUD ausblenden", () -> c.hideHud, v -> c.hideHud = v);
            toggle("AFK-Zeit anzeigen", () -> c.showTime, v -> c.showTime = v);
        } else if (page == 1) {
            number("Dauer je Einstellung (s)", () -> c.shotSeconds, v -> c.shotSeconds = v, 1, 3, 60);
            row("Einstellungen laufen");
            button(left() + 190, rowY, 110, c.random ? "Zufaellig" : "Meine Reihenfolge", () -> c.random = !c.random);
            next();
            toggle("Mit Umgebung", () -> c.environment, v -> c.environment = v);
            toggle("Mit Tieren und Monstern", () -> c.mobs, v -> c.mobs = v);
            step = Math.max(12, Math.min(20, (height - rowY - 30) / c.order.size()));
            for (int i = 0; i < c.order.size(); i++) {
                Shot shot = c.order.get(i);
                int index = i;
                row(shot.title);
                button(left() + 190, rowY, 60, c.disabled.contains(shot) ? "AUS" : "AN", () -> {
                    if (!c.disabled.remove(shot)) c.disabled.add(shot);
                });
                if (index > 0) button(left() + 254, rowY, 46, "hoch", () -> Collections.swap(c.order, index, index - 1));
                next();
            }
        } else {
            toggle("Sky Lyrics (sendet Liedname an lrclib.net)", () -> c.lyrics, v -> c.lyrics = v);
            number("Groesse", () -> c.lyricsSize, v -> c.lyricsSize = v, 1, 1, 15);
            number("Hoehe", () -> c.lyricsHeight, v -> c.lyricsHeight = v, 1, 0, 30);
            number("Entfernung", () -> c.lyricsDistance, v -> c.lyricsDistance = v, 2, 4, 40);
            number("Zeitversatz (ms)", () -> c.lyricsOffsetMs, v -> c.lyricsOffsetMs = v, 250, -5000, 5000);
            row("Farbe");
            button(left() + 190, rowY, 110, SkyLyrics.COLOR_NAMES[Math.floorMod(c.lyricsColor, SkyLyrics.COLORS.length)],
                    () -> c.lyricsColor = (c.lyricsColor + 1) % SkyLyrics.COLORS.length);
            next();
        }
        button(width / 2 - 50, height - 24, 100, "Fertig", this::onClose);
    }

    private void row(String label) {
        rows.add(new Row(rowY, label));
    }

    private void next() {
        rowY += step;
    }

    private void button(int x, int y, int w, String text, Runnable action) {
        int h = y < 34 || step == 0 ? 20 : Math.min(20, step - 1);
        addRenderableWidget(Button.builder(Component.literal(text), b -> {
            action.run();
            if (minecraft.gui.screen() == this) rebuild();
        }).bounds(x, y, w, h).build());
    }

    private void toggle(String label, Supplier<Boolean> get, Consumer<Boolean> set) {
        row(label);
        button(left() + 240, rowY, 60, get.get() ? "AN" : "AUS", () -> set.accept(!get.get()));
        next();
    }

    private void number(String label, Supplier<Integer> get, Consumer<Integer> set, int by, int min, int max) {
        row(label);
        button(left() + 190, rowY, 24, "-", () -> set.accept(Math.max(min, get.get() - by)));
        button(left() + 276, rowY, 24, "+", () -> set.accept(Math.min(max, get.get() + by)));
        rows.add(new Row(rowY, "\u0000" + get.get()));
        next();
    }

    private void bind(InputConstants.Key key) {
        MarketMod.afkKey.setKey(key);
        KeyMapping.resetMapping();
        minecraft.options.save();
        waitingForKey = false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (waitingForKey) {
            if (event.isEscape()) waitingForKey = false;
            else bind(InputConstants.getKey(event));
            rebuild();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.fill(left() - 10, 4, left() + 310, height - 2, 0xC0101820);
        super.extractRenderState(graphics);
        for (Row row : rows) {
            if (row.label.startsWith("\u0000")) {
                graphics.centeredText(font, row.label.substring(1), left() + 245, row.y + 3, 0xFF7CF0C4);
            } else {
                graphics.text(font, row.label, left(), row.y + 3, 0xFFFFFFFF);
            }
        }
    }

    @Override
    public void onClose() {
        Config.save();
        minecraft.gui.setScreen(null);
    }

    @Override
    public void removed() {
        Config.save();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
