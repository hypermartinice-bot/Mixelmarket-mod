package net.mrtom.market;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Zeigt den Text des laufenden Liedes am Himmel (nur Windows) */
public class SkyLyrics {

    public static final int[] COLORS = {0xFF2E86FF, 0xFFFFFFFF, 0xFFFFC400, 0xFFFF4D8D, 0xFF5CFF8A, 0xFFB46BFF};
    public static final String[] COLOR_NAMES = {"Blau", "Weiss", "Gold", "Pink", "Gruen", "Lila"};

    // Fragt Windows, welches Lied gerade laeuft (Spotify, Browser, ...)
    private static final String SCRIPT = """
            [Console]::OutputEncoding = [Text.Encoding]::UTF8
            Add-Type -AssemblyName System.Runtime.WindowsRuntime
            $asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
            function Await($op, $type) { $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); $t.Wait(-1) | Out-Null; $t.Result }
            $managerType = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
            $propsType = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties,Windows.Media.Control,ContentType=WindowsRuntime]
            $manager = Await ($managerType::RequestAsync()) $managerType
            while ($true) {
              $line = '-'
              try {
                $s = $manager.GetCurrentSession()
                if ($s -and $s.GetPlaybackInfo().PlaybackStatus -eq 'Playing') {
                  $p = Await ($s.TryGetMediaPropertiesAsync()) $propsType
                  $tl = $s.GetTimelineProperties()
                  $pos = $tl.Position + ([DateTimeOffset]::Now - $tl.LastUpdatedTime)
                  $line = $p.Artist + [char]9 + $p.Title + [char]9 + [long]$pos.TotalMilliseconds
                }
              } catch {}
              [Console]::Out.WriteLine($line)
              if ([Console]::Out -eq $null) { break }
              Start-Sleep -Milliseconds 500
            }
            """;

    private static final Pattern LINE = Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)](.*)");
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private static Process process;
    private static volatile String song = "";
    private static volatile long position;
    private static volatile long positionAt;
    private static volatile TreeMap<Long, String> lines = new TreeMap<>();

    private static String shown = "";
    private static Vec3 anchor;

    public static void tick() {
        boolean wanted = Config.get().lyrics && MarketMod.onMixelPixel();
        if (wanted && process == null) startReader();
        if (!wanted && process != null) stop();
    }

    public static void stop() {
        if (process != null) process.destroy();
        process = null;
        song = "";
        lines = new TreeMap<>();
    }

    private static void startReader() {
        if (!System.getProperty("os.name", "").startsWith("Windows")) return;
        try {
            Process started = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", SCRIPT)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            process = started;
            Runtime.getRuntime().addShutdownHook(new Thread(started::destroy));
            Thread reader = new Thread(() -> {
                try (BufferedReader in = new BufferedReader(
                        new InputStreamReader(started.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = in.readLine()) != null) read(line);
                } catch (Exception e) {
                    System.err.println("market: Lied kann nicht gelesen werden: " + e);
                }
            }, "market-lyrics");
            reader.setDaemon(true);
            reader.start();
        } catch (Exception e) {
            System.err.println("market: PowerShell startet nicht: " + e);
        }
    }

    private static void read(String line) {
        String[] parts = line.split("\t");
        if (parts.length != 3) {
            positionAt = 0;
            return;
        }
        String current = parts[0] + "\t" + parts[1];
        position = Long.parseLong(parts[2].trim());
        positionAt = System.currentTimeMillis();
        if (!current.equals(song)) {
            song = current;
            lines = new TreeMap<>();
            load(current, parts[0], parts[1]);
        }
    }

    private static void load(String key, String artist, String title) {
        // "(Official Video)" und aehnliches entfernen
        String clean = title.replaceAll("[\\(\\[][^\\)\\]]*[\\)\\]]", "").trim();
        String query = clean.contains(" - ") ? clean.replace(" - ", " ")
                : artist.replace(" - Topic", "") + " " + clean;
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://lrclib.net/api/search?q="
                        + URLEncoder.encode(query, StandardCharsets.UTF_8)))
                .header("User-Agent", "market-mod/1.3").build();
        CompletableFuture<HttpResponse<String>> response = HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        response.thenAccept(r -> {
            JsonArray results = JsonParser.parseString(r.body()).getAsJsonArray();
            for (JsonElement element : results) {
                JsonObject object = element.getAsJsonObject();
                if (!object.has("syncedLyrics") || object.get("syncedLyrics").isJsonNull()) continue;
                TreeMap<Long, String> parsed = new TreeMap<>();
                for (String row : object.get("syncedLyrics").getAsString().split("\n")) {
                    Matcher m = LINE.matcher(row.trim());
                    if (!m.matches()) continue;
                    long ms = Long.parseLong(m.group(1)) * 60000 + (long) (Double.parseDouble(m.group(2)) * 1000);
                    parsed.put(ms, m.group(3).trim());
                }
                if (key.equals(song)) lines = parsed;
                return;
            }
        });
    }

    public static void render(LevelSubmitContext context) {
        Minecraft mc = Minecraft.getInstance();
        Config config = Config.get();
        if (!config.lyrics || mc.player == null || positionAt == 0 || !MarketMod.onMixelPixel()) return;
        long now = position + (System.currentTimeMillis() - positionAt) + config.lyricsOffsetMs;
        Map.Entry<Long, String> entry = lines.floorEntry(now);
        if (entry == null || entry.getValue().isEmpty()) return;

        // Jede neue Zeile erscheint dort, wo du gerade hinschaust
        if (anchor == null || !entry.getValue().equals(shown)) {
            shown = entry.getValue();
            double yaw = Math.toRadians(mc.player.getYRot());
            anchor = mc.player.position().add(-Math.sin(yaw) * config.lyricsDistance,
                    config.lyricsHeight, Math.cos(yaw) * config.lyricsDistance);
        }

        var cameraState = context.levelState().cameraRenderState;
        Vec3 camera = cameraState.pos;
        PoseStack pose = context.poseStack();
        float scale = config.lyricsSize * 0.015f;
        pose.pushPose();
        pose.translate(anchor.x - camera.x, anchor.y - camera.y, anchor.z - camera.z);
        pose.mulPose(new Matrix4f().rotation(cameraState.orientation));
        pose.scale(scale, -scale, scale);
        List<FormattedCharSequence> rows = mc.font.split(Component.literal(shown), 200);
        float y = 0;
        for (FormattedCharSequence row : rows) {
            context.submitNodeCollector().submitText(pose, -mc.font.width(row) / 2f, y, row, false,
                    Font.DisplayMode.NORMAL, 15728880, COLORS[Math.floorMod(config.lyricsColor, COLORS.length)],
                    0, 0xFF061633);
            y += 10;
        }
        pose.popPose();
    }
}
