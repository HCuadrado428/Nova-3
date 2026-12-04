package com.nova3.peluches;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;

/** Lo que pasa por llevar un peluche encima. */
public final class PelucheEventos {

    private PelucheEventos() {}

    /** Cada cuántos tics se mira si el jugador lleva su peluche. */
    private static final int CADA = 100;

    public static void registrar() {
        ServerTickEvents.END_SERVER_TICK.register(servidor -> {
            for (ServerPlayer j : servidor.getPlayerList().getPlayers())
                // de vez en cuando, no en cada tic, porque hay que recorrer el inventario
                if (j.tickCount % CADA == 0) tranquilizar(j);
        });
    }

    /**
     * Con el peluche encima se duerme tranquilo: no salen fantasmas aunque lleves noches sin dormir. El juego los
     * manda según el tiempo que llevas sin descansar, así que basta con dejar ese contador a cero.
     */
    public static void tranquilizar(ServerPlayer j) {
        if (!Peluches.llevaPeluche(j)) return;
        Stat<?> sinDormir = Stats.CUSTOM.get(Stats.TIME_SINCE_REST);
        if (j.getStats().getValue(sinDormir) > 0) j.getStats().setValue(j, sinDormir, 0);
    }
}
