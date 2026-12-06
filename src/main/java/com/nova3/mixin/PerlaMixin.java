package com.nova3.mixin;

import com.nova3.admin.eventos.carrera.Competicion;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Una perla de Ender que cae lleva a quien la tiró: para la búsqueda y la carrera, es un teletransporte (aunque la
 * perla sea corta). Se avisa al caer, antes de mover a nadie.
 */
@Mixin(ThrownEnderpearl.class)
public abstract class PerlaMixin {

    @Inject(method = "onHit", at = @At("HEAD"))
    private void nova3$cae(HitResult golpe, CallbackInfo ci) {
        ThrownEnderpearl perla = (ThrownEnderpearl) (Object) this;
        if (!perla.level().isClientSide && !perla.isRemoved() && perla.getOwner() instanceof ServerPlayer j)
            Competicion.teletransportado(j, "teletransporte");
    }
}
