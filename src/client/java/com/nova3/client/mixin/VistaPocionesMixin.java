package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nova3.client.pociones.VistaPociones;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fantasma y camaleón ({@link VistaPociones}): si a una criatura se la ve menos de lo normal, se dibuja translúcida
 * (como la invisibilidad de un compañero de equipo, pero con la transparencia que toque), o nada si no se la ve; por
 * debajo de un umbral, sin lo que lleva encima (armadura, objetos, capa) ni el nombre.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class VistaPocionesMixin {

    private static final String DIBUJAR = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    /** Si no se ve del todo, el juego lo dibuja por el camino translúcido. */
    @ModifyExpressionValue(method = DIBUJAR, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;isBodyVisible(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean nova3$cuerpo(boolean visible, @Local(argsOnly = true) LivingEntity e, @Local(argsOnly = true, ordinal = 1) float parcial) {
        return visible && VistaPociones.alfa(e, parcial) >= 1.0F;
    }

    @WrapOperation(method = DIBUJAR, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
    private void nova3$modelo(EntityModel<?> modelo, PoseStack pila, VertexConsumer vc, int luz, int capa, float r, float g, float b, float a,
                              Operation<Void> original, @Local(argsOnly = true) LivingEntity e, @Local(argsOnly = true, ordinal = 1) float parcial) {
        float f = VistaPociones.alfa(e, parcial);
        if (f <= 0.01F) return;
        original.call(modelo, pila, vc, luz, capa, r, g, b, f < 1.0F ? f : a);
    }

    @WrapOperation(method = DIBUJAR, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"))
    private void nova3$capas(RenderLayer<?, ?> capa, PoseStack pila, MultiBufferSource bufer, int luz, Entity e, float f1, float f2, float parcial,
                             float f4, float f5, float f6, Operation<Void> original) {
        if (e instanceof LivingEntity v && VistaPociones.alfa(v, parcial) < VistaPociones.CON_CAPAS) return;
        original.call(capa, pila, bufer, luz, e, f1, f2, parcial, f4, f5, f6);
    }

    @ModifyReturnValue(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("RETURN"))
    private boolean nova3$nombre(boolean ver, @Local(argsOnly = true) LivingEntity e) {
        return ver && !VistaPociones.sinNombre(e);
    }
}
