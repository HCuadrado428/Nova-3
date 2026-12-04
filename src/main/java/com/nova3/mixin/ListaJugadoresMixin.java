package com.nova3.mixin;

import com.nova3.admin.Vanish;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Quien entra en vanish no se anuncia: el «se ha unido» solo les llega a quienes pueden verlo. */
@Mixin(PlayerList.class)
public abstract class ListaJugadoresMixin {

    @Redirect(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void nova3$entradaEnVanish(PlayerList lista, Component mensaje, boolean barra, Connection conexion, ServerPlayer jugador) {
        if (Vanish.entraCallado(jugador)) Vanish.avisarAQuienVe(jugador, mensaje);
        else lista.broadcastSystemMessage(mensaje, barra);
    }
}
