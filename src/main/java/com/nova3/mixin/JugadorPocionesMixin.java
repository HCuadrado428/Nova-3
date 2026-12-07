package com.nova3.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nova3.pociones.Golpes;
import com.nova3.pociones.Tamanos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Las pociones en {@link Player}: la caja del jugador a escala (el jugador no usa la de {@code LivingEntity}), la sed de
 * sangre que solo pega a puño limpio y rompe más rápido.
 */
@Mixin(Player.class)
public abstract class JugadorPocionesMixin {

    @ModifyReturnValue(method = "getDimensions", at = @At("RETURN"))
    private EntityDimensions nova3$tamano(EntityDimensions d) {
        Tamanos.tocarCaja();
        float s = Tamanos.escala((Player) (Object) this);
        return s == 1.0F ? d : d.scale(s);
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void nova3$sedSoloAPuno(Entity objetivo, CallbackInfo ci) {
        if (!Golpes.dejaAtacar((Player) (Object) this)) ci.cancel();
    }

    @ModifyReturnValue(method = "getDestroySpeed", at = @At("RETURN"))
    private float nova3$sedRompe(float velocidad) {
        return Golpes.velocidadRomper((Player) (Object) this, velocidad);
    }
}
