package com.nova3.mixin;

import com.nova3.admin.Vanish;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Quien entra en vanish no se anuncia: el «se ha unido» solo les llega a quienes pueden verlo. */
@Mixin(PlayerList.class)
public abstract class ListaJugadoresMixin {

    @WrapOperation(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void nova3$entradaEnVanish(PlayerList lista, Component mensaje, boolean barra, Operation<Void> original, Connection conexion, ServerPlayer jugador) {
        if (Vanish.entraCallado(jugador)) Vanish.avisarAQuienVe(jugador, mensaje);
        else original.call(lista, mensaje, barra);
    }
}
