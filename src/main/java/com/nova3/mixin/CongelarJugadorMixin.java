package com.nova3.mixin;

import com.nova3.admin.moderar.Moderacion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Un jugador congelado ({@link Moderacion#congelado}) no cambia de dimensión por un portal (del Nether, del End o de otro
 * mod que use lo mismo): se queda donde está. Ir y traer desde el panel, o un {@code /tp} de un admin, no pasan por aquí
 * (usan {@code teleportTo}) y siguen funcionando.
 */
@Mixin(ServerPlayer.class)
public abstract class CongelarJugadorMixin {

    @Inject(method = "changeDimension", at = @At("HEAD"), cancellable = true)
    private void nova3$noCruzaPortales(ServerLevel destino, CallbackInfoReturnable<Entity> cir) {
        if (Moderacion.congelado((ServerPlayer) (Object) this)) cir.setReturnValue(null);
    }
}
