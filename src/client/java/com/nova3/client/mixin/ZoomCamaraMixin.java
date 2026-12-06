package com.nova3.client.mixin;

import com.nova3.client.movil.fotos.CamaraCliente;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * El zoom de la cámara del móvil: estrecha el campo de visión del mundo (no el de la mano); en el selfie, el gran
 * angular de la cámara de delante. También lo usa el
 * fotograma de la foto, que se dibuja con más zoom para que lo que se veía por el visor salga a toda la resolución de
 * la ventana ({@link CamaraCliente}).
 */
@Mixin(GameRenderer.class)
public abstract class ZoomCamaraMixin {

    @Inject(method = "getFov(Lnet/minecraft/client/Camera;FZ)D", at = @At("RETURN"), cancellable = true)
    private void nova3$zoomDeLaCamara(Camera camara, float parcial, boolean delMundo, CallbackInfoReturnable<Double> cir) {
        if (!delMundo || !CamaraCliente.enUso()) return;
        cir.setReturnValue(CamaraCliente.fovDelMundo(cir.getReturnValue()));
    }
}
