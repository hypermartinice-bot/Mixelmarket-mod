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
import org.cef.browser.CefBrowser;
import org.joml.Matrix3x2f;
import org.lwjgl.sdl.SDLScancode;

import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MarketScreen extends Screen {

    static final String MARKET = "https://spielermarkt.mixelpixel.net";
    static final String VOTE_1 = "https://minecraft-server.eu/vote/index/208F7";
    static final String VOTE_2 = "https://minecraft-serverlist.net/vote/51076";

    // Faengt den Kopier-Button ab und merkt sich den Befehl in der Adresse
    private static final String HOOK = """
            (() => {
              if (window.__mcHook) return;
              window.__mcHook = true;
              const send = t => {
                if (!String(t).trim().startsWith('/p warp ')) return false;
                history.replaceState(history.state, '', '#mcwarp=' + Date.now() + '=' + encodeURIComponent(String(t).trim()));
                return true;
              };
              // Der Befehl steht schon im Tooltip vom Button
              document.addEventListener('click', e => {
                const el = e.target.closest && e.target.closest('[title],[aria-label]');
                if (!el) return;
                const text = (el.getAttribute('title') || '') + ' ' + (el.getAttribute('aria-label') || '');
                const found = text.match(/\\/p warp \\S+ \\S+/);
                if (found) send(found[0]);
              }, true);
              if (navigator.clipboard) {
                const write = navigator.clipboard.writeText.bind(navigator.clipboard);
                navigator.clipboard.writeText = t => { send(t); return write(t); };
              }
              document.addEventListener('copy', () => {
                const a = document.activeElement;
                send(a && a.value !== undefined ? a.value : String(getSelection()));
              });
            })();
            """;
    private static final Pattern MARKER = Pattern.compile("#mcwarp=(\\d+)=(.+)$");
    private static final long SWIPE_MS = 450;
    private static final long CLICK_WINDOW_MS = 3000;
    // Nur genau solche Befehle werden ausgefuehrt, nichts anderes
    private static final Pattern WARP = Pattern.compile("/p warp [A-Za-z0-9_]{3,16} \\S{1,40}");

    // Bleibt offen, damit die Seite beim naechsten Mal sofort da ist
    private static MCEFBrowser browser;

    private long openedAt;
    private long closingAt;
    private long armedUntil;
    private int ticks;
    private final String url;
    private boolean loaded;
    private static String lastMarker = "";
    private String clipboardBefore = "";
    private long lastMoveAt;
    private int pendingX = -1;
    private int pendingY = -1;

    // Groesste Breite, in der die Seite gerendert wird. Kleiner = weniger Lag
    private static final int MAX_BROWSER_WIDTH = 1600;

    public MarketScreen(String url) {
        super(Component.literal("Spielermarkt"));
        this.url = url;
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
            browser = future.join().createBrowser(url, false);
            loaded = true;
        }
        browser.resize((int) (panelW() * scale()), (int) (panelH() * scale()));
        browser.setFocus(true);
        if (!loaded) {
            loaded = true;
            // Gleiche Seite bleibt stehen, sonst neu laden
            boolean stays = url.equals(MARKET) ? onMarket() : browser.getCefBrowser().getURL().startsWith(url);
            if (!stays) browser.getCefBrowser().loadURL(url);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (browser == null) setupBrowser();
        // Texteingabe sicher eingeschaltet lassen
        minecraft.textInputManager().startTextInput(this);
        sendMouseMove();
        if (onMarket()) {
            if (ticks++ % 10 == 0) js(HOOK);
            checkWarp();
            checkClipboard();
        }
    }

    private boolean onMarket() {
        if (browser == null) return false;
        // Die Seite leitet auf mixelpixel.net/shops weiter, darum zaehlt die ganze Domain
        String current = browser.getCefBrowser().getURL();
        return current.matches("https://([a-z0-9-]+\\.)*mixelpixel\\.net([/?#].*)?");
    }

    private void js(String code) {
        CefBrowser cef = browser.getCefBrowser();
        cef.executeJavaScript(code, cef.getURL(), 0);
    }

    private void checkWarp() {
        Matcher marker = MARKER.matcher(browser.getCefBrowser().getURL());
        if (!marker.find() || marker.group(1).equals(lastMarker)) return;
        lastMarker = marker.group(1);
        js("history.replaceState(history.state, '', location.pathname + location.search)");
        String command = java.net.URLDecoder.decode(marker.group(2).replace("+", "%2B"),
                java.nio.charset.StandardCharsets.UTF_8);
        warp(command);
    }

    // Zweiter Weg: die Seite hat den Befehl in die Zwischenablage kopiert
    private void checkClipboard() {
        if (System.currentTimeMillis() > armedUntil) return;
        String text = minecraft.keyboardHandler.getClipboard().trim();
        if (!text.equals(clipboardBefore)) warp(text);
    }

    private void warp(String command) {
        // Nur kurz nach einem eigenen Klick und nur echte Warp-Befehle
        if (System.currentTimeMillis() > armedUntil || !WARP.matcher(command).matches()) return;
        armedUntil = 0;
        if (MarketMod.onMixelPixel() && minecraft.player != null) {
            minecraft.player.connection.sendCommand(command.substring(1));
            onClose();
        }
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

    @Override
    public void onClose() {
        if (closingAt == 0) closingAt = System.currentTimeMillis();
    }

    @Override
    public void removed() {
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
                if (onMarket()) js(HOOK);
                clipboardBefore = minecraft.keyboardHandler.getClipboard().trim();
                armedUntil = System.currentTimeMillis() + CLICK_WINDOW_MS;
            }
            browser.setFocus(true);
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
        if (!ready()) return true;
        int key = event.key();
        if (key == SDLScancode.SDL_SCANCODE_BACKSPACE) {
            js("document.execCommand('delete')");
        } else if (key == SDLScancode.SDL_SCANCODE_RETURN || key == SDLScancode.SDL_SCANCODE_KP_ENTER) {
            js("""
                    (() => {
                      const a = document.activeElement;
                      if (!a) return;
                      const e = new KeyboardEvent('keydown', {key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true, cancelable: true});
                      if (a.dispatchEvent(e) && a.form) a.form.requestSubmit();
                    })();
                    """);
        } else if (event.hasControlDown() && key == SDLScancode.SDL_SCANCODE_V) {
            insert(minecraft.keyboardHandler.getClipboard());
        } else if (event.hasControlDown() && key == SDLScancode.SDL_SCANCODE_A) {
            js("document.execCommand('selectAll')");
        } else {
            browser.onKeyPressed(event);
        }
        return true;
    }

    // Schreibt den Text direkt ins Feld der Seite
    private void insert(String text) {
        StringBuilder quoted = new StringBuilder("\'");
        for (char c : text.toCharArray()) quoted.append(String.format("\\u%04x", (int) c));
        quoted.append('\'');
        // Auf dem Markt: ohne Klick direkt ins Suchfeld schreiben
        String focus = onMarket()
                ? "const a = document.activeElement; if (!a || !a.matches('input,textarea')) document.querySelector('input:not([type=hidden]),textarea')?.focus();"
                : "";
        js("(() => {" + focus + "document.execCommand('insertText', false, " + quoted + ");})();");
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (ready()) browser.onKeyReleased(event);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (ready()) insert(Character.toString(event.codepoint()));
        return true;
    }
}
