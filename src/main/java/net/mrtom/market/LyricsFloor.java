package net.mrtom.market;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;

/** Ist eine Zeile hinter Bloecken versteckt, stellt sie sich vor dir auf den Boden */
public final class LyricsFloor {

    public static void adjust(Object line) {
        Minecraft mc = Minecraft.getInstance();
        if (line == null || !Config.get().floorLyrics || mc.player == null || mc.level == null) return;
        try {
            // Nur normale Zeilen, Spezial-Effekte (Ring, Riesentext...) bleiben wie sie sind
            if (field(line, "mode").getInt(line) != 0) return;
            Vec3 from = mc.gameRenderer.mainCamera().position();
            Vec3 text = new Vec3(get(line, "x"), get(line, "y"), get(line, "z"));
            Vec3 side = new Vec3(-(text.z - from.z), 0, text.x - from.x).normalize().scale(2);
            // Mitte, links, rechts und unten muessen sichtbar sein
            if (visible(mc, from, text) && visible(mc, from, text.add(side))
                    && visible(mc, from, text.subtract(side)) && visible(mc, from, text.add(0, -0.8, 0))) {
                return;
            }
            Vec3 eye = mc.player.getEyePosition();
            Vec3 ahead = new Vec3(text.x - eye.x, 0, text.z - eye.z).normalize();
            Vec3 wanted = eye.add(ahead.scale(5));
            HitResult wall = clip(mc, eye, wanted);
            if (wall.getType() != HitResult.Type.MISS) {
                wanted = eye.add(wall.getLocation().subtract(eye).scale(0.75));
            }
            HitResult floor = clip(mc, wanted, wanted.add(0, -8, 0));
            if (floor.getType() == HitResult.Type.MISS) return;
            set(line, "x", wanted.x);
            set(line, "y", floor.getLocation().y + 0.9);
            set(line, "z", wanted.z);
            field(line, "follow").setBoolean(line, false);
        } catch (Exception e) {
            System.err.println("market: Lyrics am Boden: " + e);
        }
    }

    private static HitResult clip(Minecraft mc, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
    }

    private static boolean visible(Minecraft mc, Vec3 from, Vec3 to) {
        return clip(mc, from, to).getType() == HitResult.Type.MISS;
    }

    private static Field field(Object line, String name) throws Exception {
        Field field = line.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static double get(Object line, String name) throws Exception {
        return field(line, name).getDouble(line);
    }

    private static void set(Object line, String name, double value) throws Exception {
        field(line, name).setDouble(line, value);
    }
}
