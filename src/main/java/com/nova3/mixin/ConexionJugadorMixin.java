package com.nova3.mixin;

import com.nova3.admin.Vanish;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Quien sale en vanish no se anuncia: el «ha abandonado la partida» solo les llega a quienes pueden verlo. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ConexionJugadorMixin {

    @Shadow
    public ServerPlayer player;

    @WrapOperation(method = "onDisconnect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void nova3$salidaEnVanish(PlayerList lista, Component mensaje, boolean barra, Operation<Void> original) {
        if (Vanish.esta(player)) Vanish.avisarAQuienVe(player, mensaje);
        else original.call(lista, mensaje, barra);
    }
}
