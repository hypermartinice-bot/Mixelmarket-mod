package net.mrtom.market;

import net.dimaskama.mcef.api.MCEFApi;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.util.Locale;

public class MarketMod implements ClientModInitializer {

    private static boolean openRequested;

    @Override
    public void onInitializeClient() {
        // Startet den Browser schon beim Spielstart (erster Start: Download)
        MCEFApi.initialize();

        // /market gibt es nur auf MixelPixel
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            if (!onMixelPixel()) return;
            dispatcher.register(ClientCommands.literal("market").executes(command -> {
                openRequested = true;
                return 1;
            }));
        });

        // Erst im naechsten Tick oeffnen, sonst schliesst der Chat das Fenster wieder
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (openRequested) {
                openRequested = false;
                if (onMixelPixel()) client.gui.setScreen(new MarketScreen());
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(MarketScreen::destroyBrowser));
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
