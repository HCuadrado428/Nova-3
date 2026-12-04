package com.nova3.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * El juego sabe guardar en disco a un solo jugador (sus datos, estadísticas y logros), pero no deja pedirlo desde
 * fuera. El banco lo necesita: quien mueve efectivo en un cajero queda guardado en ese mismo tic.
 */
@Mixin(PlayerList.class)
public interface ListaJugadoresInvoker {

    @Invoker("save")
    void nova3Guardar(ServerPlayer jugador);
}
