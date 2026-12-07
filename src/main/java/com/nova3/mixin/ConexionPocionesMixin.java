package com.nova3.mixin;

import com.nova3.pociones.Pociones;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Burbuja, rebote y luna: quien flota en su burbuja, rebota sin parar o cae despacio con poca gravedad no está «volando»
 * (si no, el servidor le echaría por volar sin permiso a los cuatro segundos, como si no tuviera levitación).
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ConexionPocionesMixin {

    @Inject(method = "noBlocksAround", at = @At("HEAD"), cancellable = true)
    private void nova3$burbujaNoVuela(Entity entidad, CallbackInfoReturnable<Boolean> cir) {
        if (entidad instanceof LivingEntity v && (v.hasEffect(Pociones.BURBUJA.efecto) || v.hasEffect(Pociones.REBOTE.efecto)
                || v.hasEffect(Pociones.LUNA.efecto))) cir.setReturnValue(false);
    }
}
