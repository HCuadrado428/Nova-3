package com.nova3.client.mixin;

import com.nova3.client.movil.MovilScreen;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Con la cámara del móvil abierta no se dibuja el HUD (barra, mira, chat, corazones...): por el visor se ve el mundo
 * limpio, como al pulsar F1. El juego dibuja el HUD aunque {@code hideGui} esté puesto si hay una pantalla abierta, así
 * que hay que pararlo aquí.
 */
@Mixin(Gui.class)
public abstract class HudCamaraMixin {

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;F)V", at = @At("HEAD"), cancellable = true)
    private void nova3$sinHudConLaCamara(GuiGraphics g, float parcial, CallbackInfo ci) {
        if (MovilScreen.sinHud()) ci.cancel();
    }
}
