package com.nova3.client.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Para la prueba en el juego: preguntar al dibujo de una criatura si le pondría el nombre encima (fantasma, camaleón). */
@Mixin(LivingEntityRenderer.class)
public interface NombreVisibleInvoker {

    @Invoker("shouldShowName")
    boolean nova3$verNombre(LivingEntity criatura);
}
