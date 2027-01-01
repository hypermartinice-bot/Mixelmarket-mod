package net.mrtom.market.mixin;

import net.mrtom.market.LyricsFloor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.lyricsplus.world.WorldLyrics", remap = false)
abstract class LyricsFloorMixin {

    @Inject(method = "spawn", at = @At("RETURN"), require = 0)
    private static void market$floor(CallbackInfoReturnable<Object> cir) {
        LyricsFloor.adjust(cir.getReturnValue());
    }
}
