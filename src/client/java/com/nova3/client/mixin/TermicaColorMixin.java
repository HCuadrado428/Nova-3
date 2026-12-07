package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.nova3.client.pociones.TermicaCliente;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Visión térmica: el contorno de quien se ve por el calor, en colores de calor (no el de su equipo). */
@Mixin(LevelRenderer.class)
public abstract class TermicaColorMixin {

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getTeamColor()I"))
    private int nova3$colorTermica(Entity e, Operation<Integer> original) {
        return TermicaCliente.brilla(e) ? TermicaCliente.color(e) : original.call(e);
    }
}
