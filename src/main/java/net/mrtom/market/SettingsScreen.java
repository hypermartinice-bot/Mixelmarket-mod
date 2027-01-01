package net.mrtom.market;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** Menue im dunklen Stil mit Schaltern und Schiebereglern */
public class SettingsScreen extends Screen {

    private static final int ACCENT = 0xFF5EEAD4;
    private static final int PANEL = 0xF00E141B;
    private static final int CARD = 0xFF182029;
    private static final int MUTED = 0xFF8FA3B0;
    private static final int WHITE = 0xFFF2F6F8;
    private static final int ROW = 24;
    private static final String[] TABS = {"Kamerafahrt", "Einstellungen", "Sky Lyrics"};

    private enum Type { HEADER, TOGGLE, SLIDER, BUTTON }

    private static final class Entry {
        Type type;
        String label;
        Supplier<Boolean> on;
        Runnable click;
        Supplier<Integer> value;
        IntConsumer set;
        int min, max;
        String unit;
        Supplier<String> text;
        Runnable moveUp;
    }

    private final List<Entry> entries = new ArrayList<>();
    private int tab;
    private double scroll;
    private double hoverX;
    private double hoverY;
    private Entry dragging;
    private boolean waitingForKey;

    public SettingsScreen() {
        this(0);
    }

    SettingsScreen(int startTab) {
        super(Component.literal("Market"));
        tab = startTab;
    }

    private int panelW() { return Math.min(420, width - 20); }
    private int panelH() { return Math.min(260, height - 20); }
    private int left() { return (width - panelW()) / 2; }
    private int top() { return (height - panelH()) / 2; }
    private int listX() { return left() + 108; }
    private int listW() { return panelW() - 116; }
    private int listY() { return top() + 34; }
    private int listH() { return panelH() - 42; }

    @Override
    protected void init() {
        rebuild();
    }

    private void rebuild() {
        entries.clear();
        Config c = Config.get();
        if (tab == 0) {
            header("STARTEN");
            button("Kamerafahrt jetzt starten", () -> "Start", () -> {
                minecraft.gui.setScreen(null);
                Cinematic.start();
            });
            button("Taste an/aus",
                    () -> waitingForKey ? "Taste drücken..." : MarketMod.afkKey.getTranslatedKeyMessage().getString(),
                    () -> waitingForKey = true);
            header("VON SELBST");
            toggle("Starten, wenn du AFK bist", () -> c.autoAfk, v -> c.autoAfk = v);
            slider("Start nach", () -> c.afkSeconds, v -> c.afkSeconds = v, 10, 600, " s");
            toggle("Auch im Chat und Pause-Menü", () -> c.inMenus, v -> c.inMenus = v);
            header("BILD");
            toggle("Schwarze Balken", () -> c.bars, v -> c.bars = v);
            toggle("HUD ausblenden", () -> c.hideHud, v -> c.hideHud = v);
            toggle("AFK-Zeit anzeigen", () -> c.showTime, v -> c.showTime = v);
        } else if (tab == 2) {
            header("ANZEIGE");
            toggle("Text am Bildschirm", Lyrics::screenText, v -> Lyrics.texts(v, Lyrics.worldText()));
            toggle("Schwebender Text", Lyrics::worldText, v -> Lyrics.texts(Lyrics.screenText(), v));
            toggle("Verdeckt? Dann auf den Boden", () -> c.floorLyrics, v -> c.floorLyrics = v);
            toggle("Durch Blöcke sichtbar", () -> Lyrics.flag("worldThroughWalls"),
                    v -> Lyrics.set("worldThroughWalls", v));
            header("STIL");
            button("Preset", () -> Lyrics.presetName(c.lyricsPreset),
                    () -> c.lyricsPreset = Lyrics.nextPreset(c.lyricsPreset));
            button("Platzierung", () -> Lyrics.choice("worldPlacement"), () -> Lyrics.cycle("worldPlacement"));
            slider("Entfernung", () -> Lyrics.number("worldDistance"), v -> Lyrics.set("worldDistance", v), 6, 50, "");
            slider("Textgröße", () -> Lyrics.number("worldScale"), v -> Lyrics.set("worldScale", v), 50, 200, " %");
            slider("Timing", () -> Lyrics.number("offsetMs"), v -> Lyrics.set("offsetMs", v), -3000, 3000, " ms");
            header("MEHR");
            button("Alle Lyrics-Optionen", () -> "Öffnen", () -> openLyrics(this));
        } else if (tab == 1) {
            header("REIHENFOLGE");
            slider("Dauer je Einstellung", () -> c.shotSeconds, v -> c.shotSeconds = v, 3, 60, " s");
            button("Einstellungen laufen", () -> c.random ? "Zufällig" : "Meine Reihenfolge", () -> c.random = !c.random);
            toggle("Mit Umgebung", () -> c.environment, v -> c.environment = v);
            toggle("Mit Tieren und Monstern", () -> c.mobs, v -> c.mobs = v);
            header("KAMERAFAHRTEN");
            for (int i = 0; i < c.order.size(); i++) {
                Shot shot = c.order.get(i);
                int index = i;
                Entry entry = toggle(shot.title, () -> !c.disabled.contains(shot), v -> {
                    c.disabled.remove(shot);
                    if (!v) c.disabled.add(shot);
                });
                if (index > 0) entry.moveUp = () -> Collections.swap(c.order, index, index - 1);
            }
        }
    }

    private Entry add(Type type, String label) {
        Entry e = new Entry();
        e.type = type;
        e.label = label;
        entries.add(e);
        return e;
    }

    private void header(String label) {
        add(Type.HEADER, label);
    }

    private Entry toggle(String label, Supplier<Boolean> get, Consumer<Boolean> set) {
        Entry e = add(Type.TOGGLE, label);
        e.on = get;
        e.click = () -> set.accept(!get.get());
        return e;
    }

    private void slider(String label, Supplier<Integer> get, IntConsumer set, int min, int max, String unit) {
        Entry e = add(Type.SLIDER, label);
        e.value = get;
        e.set = set;
        e.min = min;
        e.max = max;
        e.unit = unit;
    }

    private void button(String label, Supplier<String> text, Runnable click) {
        Entry e = add(Type.BUTTON, label);
        e.text = text;
        e.click = click;
    }

    // Rechteck mit abgerundeten Ecken
    private static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x + 2, y, x + w - 2, y + 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        g.fill(x, y + 2, x + w, y + h - 2, color);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    private static boolean over(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        double mx = hoverX;
        double my = hoverY;
        g.fill(0, 0, width, height, 0x70000000);
        round(g, left(), top(), panelW(), panelH(), PANEL);
        g.text(font, "MARKET", left() + 12, top() + 12, ACCENT);
        g.text(font, TABS[tab], listX(), top() + 12, WHITE);

        for (int i = 0; i < TABS.length; i++) {
            int y = top() + 34 + i * 22;
            boolean hover = over(mx, my, left() + 8, y, 92, 19);
            if (tab == i || hover) round(g, left() + 8, y, 92, 19, tab == i ? 0xFF1F4A47 : CARD);
            g.text(font, TABS[i], left() + 14, y + 6, tab == i ? ACCENT : MUTED);
        }

        g.enableScissor(listX(), listY(), listX() + listW(), listY() + listH());
        int y = listY() - (int) scroll;
        for (Entry e : entries) {
            if (e.type == Type.HEADER) {
                g.text(font, e.label, listX() + 2, y + 10, ACCENT);
                y += ROW;
                continue;
            }
            round(g, listX(), y, listW(), ROW - 3, CARD);
            g.text(font, e.label, listX() + 8, y + 7, WHITE);
            int right = listX() + listW() - 8;
            if (e.type == Type.TOGGLE) {
                boolean on = e.on.get();
                round(g, right - 26, y + 5, 26, 12, on ? ACCENT : 0xFF3A4652);
                round(g, on ? right - 12 : right - 24, y + 6, 10, 10, on ? 0xFF0E2A27 : WHITE);
                if (e.moveUp != null) g.text(font, "▲", right - 44, y + 7, MUTED);
            } else if (e.type == Type.SLIDER) {
                int barX = right - 120;
                int filled = (e.value.get() - e.min) * 80 / (e.max - e.min);
                g.fill(barX, y + 10, barX + 80, y + 12, 0xFF3A4652);
                g.fill(barX, y + 10, barX + filled, y + 12, ACCENT);
                round(g, barX + filled - 4, y + 7, 8, 8, WHITE);
                String text = e.value.get() + e.unit;
                g.text(font, text, right - font.width(text), y + 7, MUTED);
            } else {
                String text = e.text.get();
                int w = Math.max(56, font.width(text) + 14);
                round(g, right - w, y + 3, w, 15, over(mx, my, right - w, y + 3, w, 15) ? 0xFF2D6A64 : 0xFF1F4A47);
                g.centeredText(font, text, right - w / 2, y + 7, ACCENT);
            }
            y += ROW;
        }
        g.disableScissor();
    }

    private void maxScroll(double wanted) {
        scroll = Math.max(0, Math.min(wanted, Math.max(0, entries.size() * ROW - listH())));
    }

    private void slide(Entry e, double mx) {
        int barX = listX() + listW() - 128;
        double part = Math.max(0, Math.min(1, (mx - barX) / 80.0));
        e.set.accept((int) Math.round(e.min + part * (e.max - e.min)));
    }

    @Override
    public void mouseMoved(double x, double y) {
        hoverX = x;
        hoverY = y;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() != 1) return true; // nur linke Maustaste
        double mx = event.x();
        double my = event.y();
        for (int i = 0; i < TABS.length; i++) {
            if (over(mx, my, left() + 8, top() + 34 + i * 22, 92, 19)) {
                tab = i;
                scroll = 0;
                waitingForKey = false;
                rebuild();
                return true;
            }
        }
        if (!over(mx, my, listX(), listY(), listW(), listH())) return true;
        int index = (int) ((my - listY() + scroll) / ROW);
        if (index < 0 || index >= entries.size()) return true;
        Entry e = entries.get(index);
        int right = listX() + listW() - 8;
        if (e.type == Type.SLIDER) {
            if (mx >= right - 134 && mx <= right - 34) {
                dragging = e;
                slide(e, mx);
            }
        } else if (e.moveUp != null && mx >= right - 50 && mx < right - 30) {
            e.moveUp.run();
            rebuild();
        } else if (e.click != null) {
            e.click.run();
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging != null) slide(dragging, event.x());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        maxScroll(scroll - vertical * ROW);
        return true;
    }

    /** Oeffnet das Menue der mitgelieferten Mod LyricsPlus (MIT, von FRK) */
    static void openLyrics(Screen parent) {
        try {
            Object ui = Class.forName("com.lyricsplus.gui.SettingsScreen").getMethod("create").invoke(null);
            var constructor = Class.forName("com.lyricsplus.mc.LpScreen").getDeclaredConstructors()[0];
            constructor.setAccessible(true);
            net.minecraft.client.Minecraft.getInstance().gui.setScreen((Screen) constructor.newInstance(ui, parent));
        } catch (Exception e) {
            System.err.println("market: LyricsPlus kann nicht geöffnet werden: " + e);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (waitingForKey) {
            if (!event.isEscape()) {
                MarketMod.afkKey.setKey(InputConstants.getKey(event));
                KeyMapping.resetMapping();
                minecraft.options.save();
            }
            waitingForKey = false;
            return true;
        }
        return super.keyPressed(event);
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
