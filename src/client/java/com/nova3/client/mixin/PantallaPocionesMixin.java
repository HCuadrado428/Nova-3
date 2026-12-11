package com.nova3.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nova3.client.pociones.BorracheraCliente;
import com.nova3.client.pociones.ControlesCliente;
import com.nova3.client.pociones.PantallaCliente;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pociones de pantalla: los shaders se aplican cuando ya están dibujados el mundo, la mano y los contornos, antes del
 * HUD; y el mareo y la borrachera balancean la cámara junto a las sacudidas del juego (que se hacen siempre, también sin «movimiento de
 * la vista»).
 */
@Mixin(GameRenderer.class)
public abstract class PantallaPocionesMixin {

    @Inject(method = "render(FJZ)V", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V"))
    private void nova3$pantalla(float parcial, long nanos, boolean mundo, CallbackInfo ci) {
        PantallaCliente.trasMundo(parcial);
    }

    @Inject(method = "bobHurt(Lcom/mojang/blaze3d/vertex/PoseStack;F)V", at = @At("RETURN"))
    private void nova3$mareo(PoseStack pila, float parcial, CallbackInfo ci) {
        ControlesCliente.mareoCamara(pila, parcial);
        BorracheraCliente.camara(pila, parcial);
    }
}
