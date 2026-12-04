package com.nova3.mixin;

import com.nova3.admin.Vanish;
import net.minecraft.network.chat.Component;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Los logros de quien está en vanish no se anuncian en el chat de los demás. */
@Mixin(PlayerAdvancements.class)
public abstract class LogrosMixin {

    @Shadow
    private ServerPlayer player;

    @WrapOperation(method = "award", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void nova3$logroEnVanish(PlayerList lista, Component mensaje, boolean barra, Operation<Void> original) {
        if (Vanish.esta(player)) Vanish.soloAQuienVe(player, mensaje);
        else original.call(lista, mensaje, barra);
    }
}
