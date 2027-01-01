package net.mrtom.market;

import net.dimaskama.mcef.api.MCEFApi;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.sdl.SDLScancode;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public class MarketMod implements ClientModInitializer {

    private static String requestedUrl;
    private static boolean requestedSettings;
    private static boolean requestedLyrics;
    static KeyMapping afkKey;

    @Override
    public void onInitializeClient() {
        // Startet den Browser schon beim Spielstart (erster Start: Download)
        MCEFApi.initialize();
        registerCinematic();

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            dispatcher.register(ClientCommands.literal("market")
                    .executes(command -> open(MarketScreen.MARKET))
                    .then(ClientCommands.literal("afk").executes(command -> {
                        requestedSettings = true;
                        return 1;
                    }))
                    .then(ClientCommands.literal("lyrics").executes(command -> {
                        requestedLyrics = true;
                        return 1;
                    }))
                    .then(ClientCommands.literal("vote")
                            .then(ClientCommands.literal("1").executes(command -> open(MarketScreen.VOTE_1 + "/" + playerName())))
                            .then(ClientCommands.literal("2").executes(command -> open(MarketScreen.VOTE_2 + "/" + playerName())))));
        });

        // Erst im naechsten Tick oeffnen, sonst schliesst der Chat das Fenster wieder
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean pressed = false;
            while (afkKey.consumeClick()) pressed = true;
            boolean wasActive = Cinematic.isActive();
            Cinematic.tick(client);
            // Dieselbe Taste schaltet an und aus
            if (pressed && !wasActive) Cinematic.start();
            if (requestedSettings) {
                requestedSettings = false;
                client.gui.setScreen(new SettingsScreen());
            }
            if (requestedLyrics) {
                requestedLyrics = false;
                client.gui.setScreen(new SettingsScreen(2));
            }
            if (requestedUrl != null) {
                String url = requestedUrl;
                requestedUrl = null;
                if (onMixelPixel()) client.gui.setScreen(new MarketScreen(url));
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(() -> {
                    MarketScreen.destroyBrowser();
                    Cinematic.stop();
                }));
    }

    private void registerCinematic() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("market", "market"));
        afkKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.market.afk",
                InputConstants.Type.KEYBOARD, SDLScancode.SDL_SCANCODE_RALT, category));

        // Scoreboard beim AFK immer ausblenden
        HudElementRegistry.replaceElement(VanillaHudElements.SCOREBOARD, old -> graphics -> {
            if (!Cinematic.isActive()) old.extractRenderState(graphics);
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("market", "cinematic"), Cinematic::renderOverlay);
    }

    private static String playerName() {
        return Minecraft.getInstance().getUser().getName();
    }

    private static int open(String url) {
        Minecraft client = Minecraft.getInstance();
        if (!onMixelPixel()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("§cGeht nur auf MixelPixel.net"));
            }
            return 1;
        }
        requestedUrl = url;
        return 1;
    }

    static boolean onMixelPixel() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        if (server == null) return false;
        String host = server.ip.toLowerCase(Locale.ROOT).trim();
        int port = host.indexOf(':');
        if (port >= 0) host = host.substring(0, port);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        return host.equals("mixelpixel.net") || host.endsWith(".mixelpixel.net");
    }
}
