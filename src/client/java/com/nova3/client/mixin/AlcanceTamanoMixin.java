package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nova3.client.pociones.TamanoCliente;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Gigante y enano: el alcance para bloques, a escala (como mucho lo que acepta el servidor). */
@Mixin(MultiPlayerGameMode.class)
public abstract class AlcanceTamanoMixin {

    @ModifyReturnValue(method = "getPickRange", at = @At("RETURN"))
    private float nova3$alcance(float alcance) {
        return TamanoCliente.alcanceBloques(alcance);
    }
}
