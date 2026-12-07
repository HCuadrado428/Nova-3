package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.nova3.client.pociones.TermicaCliente;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Visión térmica: los seres vivos cercanos brillan (el contorno del juego se ve a través de las paredes). */
@Mixin(Minecraft.class)
public abstract class TermicaMixin {

    @ModifyReturnValue(method = "shouldEntityAppearGlowing(Lnet/minecraft/world/entity/Entity;)Z", at = @At("RETURN"))
    private boolean nova3$termica(boolean brilla, @Local(argsOnly = true) Entity e) {
        return brilla || TermicaCliente.brilla(e);
    }
}
