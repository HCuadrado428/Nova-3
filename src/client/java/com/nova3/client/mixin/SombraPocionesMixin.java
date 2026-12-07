package com.nova3.client.mixin;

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

/** Fantasma y camaleón: la sombra redonda, tan visible como la criatura (la de un fantasma escondido, ninguna). */
@Mixin(EntityRenderDispatcher.class)
public abstract class SombraPocionesMixin {

    @ModifyArg(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;renderShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/Entity;FFLnet/minecraft/world/level/LevelReader;F)V"),
            index = 3)
    private float nova3$sombra(PoseStack pila, MultiBufferSource bufer, Entity e, float fuerza, float parcial, LevelReader nivel, float radio) {
        if (!(e instanceof LivingEntity v) || !VistaPociones.seEsconde(v)) return fuerza;
        return fuerza * VistaPociones.alfa(v, parcial);
    }
}
