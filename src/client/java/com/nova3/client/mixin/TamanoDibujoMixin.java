package com.nova3.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nova3.client.pociones.BurbujaCliente;
import com.nova3.pociones.Tamanos;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gigante y enano: el modelo se dibuja a escala (justo donde el juego escala a las crías, así el modelo sigue apoyado
 * en el suelo; la caja ya es la de su tamaño, de modo que el nombre sale encima de la cabeza). Y la burbuja, alrededor.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class TamanoDibujoMixin {

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                    target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;scale(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;F)V"))
    private void nova3$escala(LivingEntity e, float giro, float parcial, PoseStack pila, MultiBufferSource bufer, int luz, CallbackInfo ci) {
        float s = Tamanos.escala(e);
        if (s != 1.0F) pila.scale(s, s, s);
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("TAIL"))
    private void nova3$burbuja(LivingEntity e, float giro, float parcial, PoseStack pila, MultiBufferSource bufer, int luz, CallbackInfo ci) {
        BurbujaCliente.dibujar(e, pila, bufer);
    }
}
