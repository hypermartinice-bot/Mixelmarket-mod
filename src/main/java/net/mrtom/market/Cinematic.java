package net.mrtom.market;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLMouse;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** AFK-Erkennung und Kamerafahrt */
public class Cinematic {

    private static final Random RANDOM = new Random();
    private static boolean active;
    private static boolean waitForRelease;
    private static long startedAt;
    private static long shotStartedAt;
    private static long lastActivity = System.currentTimeMillis();
    private static Shot shot = Shot.ORBIT;
    private static int index = -1;
    private static Entity mob;
    private static CameraType before;
    private static float lastYaw, lastPitch, lastMouseX, lastMouseY;
    private static float baseYaw;

    public static boolean isActive() {
        return active;
    }

    public static boolean hideHud() {
        return active && Config.get().hideHud;
    }

    public static void start() {
        Minecraft mc = Minecraft.getInstance();
        if (active || mc.player == null || !MarketMod.onMixelPixel()) return;
        active = true;
        waitForRelease = true;
        startedAt = System.currentTimeMillis();
        before = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        index = -1;
        nextShot(mc);
    }

    public static void stop() {
        if (!active) return;
        active = false;
        lastActivity = System.currentTimeMillis();
        if (before != null) Minecraft.getInstance().options.setCameraType(before);
    }

    private static boolean anyInput() {
        ByteBuffer keys = SDLKeyboard.SDL_GetKeyboardState();
        if (keys != null) {
            for (int i = keys.position(); i < keys.limit(); i++) if (keys.get(i) != 0) return true;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer x = stack.mallocFloat(1);
            FloatBuffer y = stack.mallocFloat(1);
            return SDLMouse.SDL_GetMouseState(x, y) != 0;
        }
    }

    private static boolean mouseMoved() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer x = stack.mallocFloat(1);
            FloatBuffer y = stack.mallocFloat(1);
            SDLMouse.SDL_GetMouseState(x, y);
            boolean moved = x.get(0) != lastMouseX || y.get(0) != lastMouseY;
            lastMouseX = x.get(0);
            lastMouseY = y.get(0);
            return moved;
        }
    }

    public static void tick(Minecraft mc) {
        if (mc.player == null) {
            stop();
            lastActivity = System.currentTimeMillis();
            return;
        }
        Config config = Config.get();
        Screen screen = mc.gui.screen();
        boolean allowedScreen = screen == null
                || (config.inMenus && (screen instanceof ChatScreen || screen instanceof PauseScreen));
        boolean input = anyInput();
        boolean turned = mc.player.getYRot() != lastYaw || mc.player.getXRot() != lastPitch;
        lastYaw = mc.player.getYRot();
        lastPitch = mc.player.getXRot();
        boolean cursor = mouseMoved() && screen != null;

        if (active) {
            if (!input) waitForRelease = false;
            if ((input && !waitForRelease) || mc.player.hurtTime > 0 || !allowedScreen) {
                stop();
            } else if (System.currentTimeMillis() - shotStartedAt > config.shotSeconds * 1000L) {
                nextShot(mc);
            }
            return;
        }
        if (input || turned || cursor || !allowedScreen || mc.player.hurtTime > 0) {
            lastActivity = System.currentTimeMillis();
        } else if (config.autoAfk && System.currentTimeMillis() - lastActivity > config.afkSeconds * 1000L) {
            start();
        }
    }

    private static Entity findMob(Minecraft mc) {
        AABB area = mc.player.getBoundingBox().inflate(16);
        List<Entity> mobs = mc.level.getEntities(mc.player, area, e -> e instanceof Mob && e.isAlive());
        return mobs.isEmpty() ? null : mobs.get(RANDOM.nextInt(mobs.size()));
    }

    private static void nextShot(Minecraft mc) {
        Config config = Config.get();
        mob = config.mobs ? findMob(mc) : null;
        List<Shot> possible = new ArrayList<>();
        for (Shot s : config.order) {
            if (config.disabled.contains(s)) continue;
            if (s.kind == Shot.Kind.ENVIRONMENT && !config.environment) continue;
            if (s.kind == Shot.Kind.MOB && mob == null) continue;
            possible.add(s);
        }
        if (possible.isEmpty()) possible.add(Shot.ORBIT);
        if (config.random) {
            Shot last = shot;
            do {
                shot = possible.get(RANDOM.nextInt(possible.size()));
            } while (possible.size() > 1 && shot == last);
        } else {
            index = (index + 1) % possible.size();
            shot = possible.get(index);
        }
        baseYaw = mc.player.getYRot();
        shotStartedAt = System.currentTimeMillis();
    }

    /** Position und Blickziel der Kamera: [0] = Kamera, [1] = Ziel */
    public static Vec3[] camera(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        double t = (System.currentTimeMillis() - shotStartedAt) / (Config.get().shotSeconds * 1000.0);
        t = Math.max(0, Math.min(1, t));
        Vec3 head = mc.player.getEyePosition(partialTicks);
        Vec3 body = head.add(0, -0.5, 0);
        double yaw = Math.toRadians(baseYaw);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        Vec3 target = body;
        Vec3 position;
        switch (shot) {
            case FRONT -> position = head.add(forward.scale(6 - 3.5 * t)).add(0, 0.3, 0);
            case BEHIND -> position = head.add(forward.scale(-2 - 6 * t)).add(0, 0.4 + 2 * t, 0);
            case SIDE -> position = body.add(right.scale(4)).add(forward.scale(-3 + 6 * t)).add(0, 0.4, 0);
            case LOW -> position = body.add(forward.scale(3)).add(right.scale(-1.5 + 3 * t)).add(0, -0.7, 0);
            case FACE -> {
                target = head;
                position = head.add(forward.scale(1.8 - 0.5 * t)).add(right.scale(0.6 - 1.2 * t));
            }
            case DRONE -> position = around(body, yaw + t * 1.5, 9 + 6 * t, 6 + 6 * t);
            case LANDSCAPE -> {
                double a = yaw + t * 1.2;
                position = head.add(0, 7, 0);
                target = position.add(-Math.sin(a) * 10, -1.5, Math.cos(a) * 10);
            }
            case SKY -> {
                position = around(body, yaw + Math.PI + t, 5, -0.8);
                target = head.add(0, 2 + 6 * t, 0);
            }
            case MOB -> {
                if (mob == null || !mob.isAlive()) return new Vec3[]{around(body, yaw + t * 2, 4, 1), body};
                target = mob.getEyePosition(partialTicks);
                position = around(target, yaw + t * 1.8, 3.5, 1);
            }
            default -> position = around(body, yaw + t * Math.PI * 1.4, 4.5, 1.2);
        }
        // Nicht durch Waende filmen
        HitResult hit = mc.level.clip(new ClipContext(target, position,
                ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.MISS) {
            position = target.add(hit.getLocation().subtract(target).scale(0.9));
        }
        return new Vec3[]{position, target};
    }

    private static Vec3 around(Vec3 center, double angle, double distance, double height) {
        return center.add(Math.sin(angle) * distance, height, Math.cos(angle) * distance);
    }

    public static void renderOverlay(GuiGraphicsExtractor graphics) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        Config config = Config.get();
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        if (config.bars) {
            int bar = height * 11 / 100;
            graphics.fill(0, 0, width, bar, 0xFF000000);
            graphics.fill(0, height - bar, width, height, 0xFF000000);
        }
        if (config.showTime) {
            long seconds = (System.currentTimeMillis() - startedAt) / 1000;
            String text = String.format("AFK %02d:%02d", seconds / 60, seconds % 60);
            graphics.text(mc.font, text, width - mc.font.width(text) - 10, height - 18, 0xFFAAAAAA);
        }
    }
}
