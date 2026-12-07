package com.nova3.client.mixin;

import com.nova3.pociones.Rarezas;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sedante fuerte: dormido, el clic derecho no usa nada (el servidor tampoco lo deja: {@code ConexionPocionesMixin}). */
@Mixin(Minecraft.class)
public abstract class UsoPocionesMixin {

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void nova3$dormidoNoUsa(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        if (mc.player != null && Rarezas.dormido(mc.player)) ci.cancel();
    }
}
