package com.nova3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.Rarezas;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Burbuja, rebote y luna: quien flota en su burbuja, rebota sin parar o cae despacio con poca gravedad no está «volando»
 * (si no, el servidor le echaría por volar sin permiso a los cuatro segundos, como si no tuviera levitación). Y el
 * sedante fuerte: dormido no se usan objetos (aunque un cliente trucado los pida; el juego sigue mandando cómo están los
 * bloques, así que el cliente no se queda con un bloque puesto de mentira).
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ConexionPocionesMixin {

    @Inject(method = "noBlocksAround", at = @At("HEAD"), cancellable = true)
    private void nova3$burbujaNoVuela(Entity entidad, CallbackInfoReturnable<Boolean> cir) {
        if (entidad instanceof LivingEntity v && (v.hasEffect(Pociones.BURBUJA.efecto) || v.hasEffect(Pociones.REBOTE.efecto)
                || v.hasEffect(Pociones.LUNA.efecto))) cir.setReturnValue(false);
    }

    @WrapOperation(method = "handleUseItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;useItem(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult nova3$dormidoNoUsa(ServerPlayerGameMode modo, ServerPlayer j, Level nivel, ItemStack objeto, InteractionHand mano,
                                                 Operation<InteractionResult> original) {
        if (Rarezas.dormido(j)) return InteractionResult.FAIL;
        return original.call(modo, j, nivel, objeto, mano);
    }

    @WrapOperation(method = "handleUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;useItemOn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult nova3$dormidoNoUsaEn(ServerPlayerGameMode modo, ServerPlayer j, Level nivel, ItemStack objeto, InteractionHand mano,
                                                   BlockHitResult donde, Operation<InteractionResult> original) {
        if (Rarezas.dormido(j)) return InteractionResult.FAIL;
        return original.call(modo, j, nivel, objeto, mano, donde);
    }
}
