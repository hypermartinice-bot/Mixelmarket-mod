package net.mrtom.market.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import net.mrtom.market.Cinematic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraMixin {

    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void market$cinematic(float partialTicks, CallbackInfo ci) {
        if (!Cinematic.isActive()) return;
        Vec3[] camera = Cinematic.camera(partialTicks);
        Vec3 look = camera[1].subtract(camera[0]);
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z)));
        detached = true; // eigener Skin wird immer gezeichnet
        setRotation(yaw, pitch);
        setPosition(camera[0]);
    }
}
