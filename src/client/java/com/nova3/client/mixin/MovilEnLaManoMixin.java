package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.nova3.client.movil.fotos.SelfiesCliente;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Quien se hace un selfie lleva el móvil en la mano del brazo levantado (aunque lo abriera con su tecla). */
@Mixin(ItemInHandLayer.class)
public abstract class MovilEnLaManoMixin {

    @WrapOperation(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack nova3$movilEnLaPrincipal(LivingEntity entidad, Operation<ItemStack> original) {
        ItemStack lo = original.call(entidad);
        return entidad instanceof Player j ? SelfiesCliente.enLaMano(j, true, lo) : lo;
    }

    @WrapOperation(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack nova3$movilEnLaOtra(LivingEntity entidad, Operation<ItemStack> original) {
        ItemStack lo = original.call(entidad);
        return entidad instanceof Player j ? SelfiesCliente.enLaMano(j, false, lo) : lo;
    }
}
