package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nova3.client.pociones.VistaPociones;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Fantasma y camaleón: la sombra redonda, tan visible como la criatura (la de un fantasma escondido, ninguna), y las
 * llamas si arde, solo si se le ve bastante (si no, delatarían dónde está).
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class SombraPocionesMixin {

    @ModifyExpressionValue(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;displayFireAnimation()Z"))
    private boolean nova3$llamas(boolean arde, @Local(argsOnly = true) Entity e, @Local(argsOnly = true, ordinal = 1) float parcial) {
        if (!arde || !(e instanceof LivingEntity v) || !VistaPociones.seEsconde(v)) return arde;
        return VistaPociones.alfa(v, parcial) >= VistaPociones.CON_CAPAS;
    }

    @ModifyArg(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;renderShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/Entity;FFLnet/minecraft/world/level/LevelReader;F)V"),
            index = 3)
    private float nova3$sombra(PoseStack pila, MultiBufferSource bufer, Entity e, float fuerza, float parcial, LevelReader nivel, float radio) {
        if (!(e instanceof LivingEntity v) || !VistaPociones.seEsconde(v)) return fuerza;
        return fuerza * VistaPociones.alfa(v, parcial);
    }
}
