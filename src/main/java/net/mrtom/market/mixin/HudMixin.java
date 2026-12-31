package net.mrtom.market.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.mrtom.market.Cinematic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Hud.class, priority = 100)
abstract class HudMixin {

    // Das ganze HUD weglassen, auch die Anzeigen anderer Mods (z.B. Ruestung)
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void market$hideHud(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!Cinematic.hideHud()) return;
        Cinematic.renderOverlay(graphics);
        ci.cancel();
    }
}
