package net.mrtom.market;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.dimaskama.mcef.api.MCEFApi;
import net.dimaskama.mcef.api.MCEFBrowser;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2f;

import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

public class MarketScreen extends Screen {

    private static final String URL = "https://spielermarkt.mixelpixel.net";
    private static final long SWIPE_MS = 450;
    private static final long CLICK_WINDOW_MS = 1500;
    // Nur genau solche Befehle werden ausgefuehrt, nichts anderes
    private static final Pattern WARP = Pattern.compile("/p warp [A-Za-z0-9_]{3,16} \\S{1,40}");

    // Bleibt offen, damit die Seite beim naechsten Mal sofort da ist
    private static MCEFBrowser browser;

    private long openedAt;
    private long closingAt;
    private long armedUntil;
    private String savedClipboard;
    private long lastMoveAt;
    private int pendingX = -1;
    private int pendingY = -1;

    // Groesste Breite, in der die Seite gerendert wird. Kleiner = weniger Lag
    private static final int MAX_BROWSER_WIDTH = 1100;

    public MarketScreen() {
        super(Component.literal("Spielermarkt"));
    }

    static void destroyBrowser() {
        if (browser != null) {
            browser.close();
            browser = null;
        }
    }

    private int panelX() { return width / 20; }
    private int panelY() { return height / 20; }
    private int panelW() { return width - 2 * panelX(); }
    private int panelH() { return height - 2 * panelY(); }
    private double scale() {
        return Math.min(minecraft.getWindow().getGuiScale(), MAX_BROWSER_WIDTH / (double) panelW());
    }

    @Override
    protected void init() {
        if (openedAt == 0) openedAt = System.currentTimeMillis();
        setupBrowser();
        // Ohne das kommt beim Tippen nichts an
        minecraft.textInputManager().startTextInput(this);
    }

    private void setupBrowser() {
        if (browser == null) {
            CompletableFuture<MCEFApi> future = MCEFApi.getInstanceFuture();
            if (!future.isDone() || future.isCompletedExceptionally()) return;
            browser = future.join().createBrowser(URL, false);
        }
        browser.resize((int) (panelW() * scale()), (int) (panelH() * scale()));
        browser.setFocus(true);
    }

    @Override
    public void tick() {
        super.tick();
        if (browser == null) setupBrowser();
        sendMouseMove();
        checkClipboard();
    }

    /** 0 = ganz oben ausserhalb, 1 = ganz unten */
    private float progress() {
        long now = System.currentTimeMillis();
        float t = closingAt == 0
                ? Math.min(1f, (now - openedAt) / (float) SWIPE_MS)
                : Math.max(0f, 1f - (now - closingAt) / (float) SWIPE_MS);
        float inverse = 1f - t;
        return 1f - inverse * inverse * inverse;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        float p = progress();
        int x = panelX();
        int w = panelW();
        int h = panelH();
        int y = Math.round(-h - 4 + (panelY() + h + 4) * p);

        graphics.fill(0, 0, width, height, (int) (150 * p) << 24);
        graphics.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFFD4A017);
        graphics.fill(x, y, x + w, y + h, 0xFF05070A);

        GpuTextureView texture = browser == null ? null : browser.getTextureView();
        if (texture != null) {
            graphics.guiRenderState.addGuiElement(new BlitRenderState(
                    GuiPipeline.TEXTURED,
                    TextureSetup.singleTexture(texture, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)),
                    new Matrix3x2f(graphics.pose()),
                    x, y, x + w, y + h,
                    0.0F, 1.0F, 0.0F, 1.0F,
                    0xFFFFFFFF,
                    graphics.scissorStack.peek()));
            graphics.requestCursor(browser.getCursorType());
        } else {
            graphics.centeredText(font, "Spielermarkt wird geladen...", width / 2, y + h / 2, 0xFFFFFFFF);
        }

        if (closingAt != 0 && p <= 0f) minecraft.gui.setScreen(null);
    }

    private void checkClipboard() {
        if (savedClipboard == null) return;
        String text = minecraft.keyboardHandler.getClipboard().trim();
        if (WARP.matcher(text).matches()) {
            restoreClipboard();
            if (MarketMod.onMixelPixel() && minecraft.player != null) {
                minecraft.player.connection.sendCommand(text.substring(1));
                onClose();
            }
        } else if (System.currentTimeMillis() > armedUntil) {
            restoreClipboard();
        }
    }

    private void restoreClipboard() {
        if (savedClipboard == null) return;
        // Nur zuruecksetzen, wenn nichts anderes kopiert wurde
        String text = minecraft.keyboardHandler.getClipboard().trim();
        if (!savedClipboard.isEmpty() && (text.isEmpty() || WARP.matcher(text).matches())) {
            minecraft.keyboardHandler.setClipboard(savedClipboard);
        }
        savedClipboard = null;
    }

    @Override
    public void onClose() {
        if (closingAt == 0) closingAt = System.currentTimeMillis();
    }

    @Override
    public void removed() {
        restoreClipboard();
        minecraft.textInputManager().stopTextInput(this);
        if (browser != null) browser.setFocus(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInputCaptured() {
        return true;
    }

    private MouseButtonEvent toBrowser(MouseButtonEvent event) {
        return new MouseButtonEvent((event.x() - panelX()) * scale(), (event.y() - panelY()) * scale(), event.buttonInfo());
    }

    private int browserX(double x) { return (int) ((x - panelX()) * scale()); }
    private int browserY(double y) { return (int) ((y - panelY()) * scale()); }

    private boolean ready() {
        return browser != null && closingAt == 0 && progress() >= 1f;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        boolean inside = event.x() >= panelX() && event.x() < panelX() + panelW()
                && event.y() >= panelY() && event.y() < panelY() + panelH();
        if (ready() && inside) {
            if (event.button() == 1) { // linke Maustaste (SDL)
                if (savedClipboard == null) savedClipboard = minecraft.keyboardHandler.getClipboard();
                minecraft.keyboardHandler.setClipboard("");
                armedUntil = System.currentTimeMillis() + CLICK_WINDOW_MS;
            }
            browser.onMouseClicked(toBrowser(event), doubled);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (ready()) browser.onMouseReleased(toBrowser(event));
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (ready()) browser.onMouseScrolled(browserX(x), browserY(y), vertical);
        return true;
    }

    @Override
    public void mouseMoved(double x, double y) {
        pendingX = browserX(x);
        pendingY = browserY(y);
        if (System.currentTimeMillis() - lastMoveAt >= 40) sendMouseMove();
    }

    // Nicht jede Mausbewegung schicken, sonst staut sich alles im Browser
    private void sendMouseMove() {
        if (pendingX < 0 || !ready()) return;
        browser.onMouseMoved(pendingX, pendingY);
        pendingX = -1;
        lastMoveAt = System.currentTimeMillis();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            onClose();
            return true;
        }
        if (ready()) browser.onKeyPressed(event);
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (ready()) browser.onKeyReleased(event);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (ready()) browser.onCharTyped(event);
        return true;
    }
}
