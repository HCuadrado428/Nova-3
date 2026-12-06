package com.nova3.mixin;

import com.nova3.admin.eventos.carrera.Competicion;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** La fruta coral (y lo que use lo mismo) teletransporta a un sitio al azar: para la búsqueda y la carrera, cuenta. */
@Mixin(LivingEntity.class)
public abstract class TeletransporteAzarMixin {

    @Inject(method = "randomTeleport(DDDZ)Z", at = @At("HEAD"))
    private void nova3$alAzar(double x, double y, double z, boolean particulas, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer j) Competicion.teletransportado(j, "teletransporte");
    }
}
