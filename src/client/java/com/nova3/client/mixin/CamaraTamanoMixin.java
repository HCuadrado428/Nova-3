package com.nova3.client.mixin;

import com.nova3.pociones.Tamanos;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Gigante y enano: en tercera persona la cámara se aleja o se acerca a su escala (un gigante se ve entero). */
@Mixin(Camera.class)
public abstract class CamaraTamanoMixin {

    @Shadow
    private Entity entity;

    @ModifyVariable(method = "getMaxZoom", at = @At("HEAD"), argsOnly = true)
    private double nova3$distancia(double distancia) {
        return entity instanceof LivingEntity v ? distancia * Tamanos.escala(v) : distancia;
    }
}
