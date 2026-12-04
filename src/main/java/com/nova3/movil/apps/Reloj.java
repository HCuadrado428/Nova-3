package com.nova3.movil.apps;

import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.datos.DatosMovil;
import com.nova3.movil.red.MovilRed;
import com.nova3.registro.Sonidos;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

/**
 * La app Reloj: la hora del juego y una alarma. La alarma se guarda en el servidor y es el servidor quien la hace
 * sonar: la oye también quien esté al lado.
 */
public final class Reloj {

    private Reloj() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("reloj", 10));

    /** Sin alarma. */
    public static final int SIN_ALARMA = -1;
    private static final String ALARMA = "alarma";

    /** El último minuto del día para el que ya se han mirado las alarmas. */
    private static int ultimoMinuto = -1;

    public static void registrar() {
        MovilRed.alRecibir(APP.id(), "alarma", (j, datos) -> ponerAlarma(j, datos.readVarInt()));
        ServerTickEvents.END_SERVER_TICK.register(servidor -> {
            if (!Apps.activa(APP.id())) return;
            int minuto = minutoDelDia(servidor.overworld().getDayTime());
            if (minuto == ultimoMinuto) return;
            ultimoMinuto = minuto;
            for (ServerPlayer j : servidor.getPlayerList().getPlayers()) sonarSiToca(j, minuto);
        });
    }

    /** El minuto del día (0..1439) para ese tiempo del juego. El día de Minecraft empieza a las 6:00. */
    public static int minutoDelDia(long tiempoDelDia) {
        long t = Math.floorMod(tiempoDelDia + 6000L, 24000L);
        return (int) (t * 1440L / 24000L);
    }

    /** Un minuto del día como "07:05". */
    public static String hora(int minuto) {
        return String.format("%02d:%02d", minuto / 60, minuto % 60);
    }

    /** La alarma de ese jugador (minuto del día), o {@link #SIN_ALARMA}. */
    public static int alarma(ServerPlayer j) {
        CompoundTag suyo = DatosMovil.de(j.server).app(j.getUUID(), APP.id());
        return suyo.contains(ALARMA) ? suyo.getInt(ALARMA) : SIN_ALARMA;
    }

    /** Pone (o quita, con {@link #SIN_ALARMA}) la alarma. Un valor que no es una hora del día se ignora. */
    public static boolean ponerAlarma(ServerPlayer j, int minuto) {
        if (minuto < SIN_ALARMA || minuto >= 1440) return false;
        DatosMovil datos = DatosMovil.de(j.server);
        datos.app(j.getUUID(), APP.id()).putInt(ALARMA, minuto);
        datos.cambiado();
        Movil.enviarDatos(j, APP.id());
        return true;
    }

    /** Si a ese jugador le toca la alarma en ese minuto (y lleva el móvil), suena. */
    public static boolean sonarSiToca(ServerPlayer j, int minuto) {
        if (alarma(j) != minuto || !Movil.tieneMovil(j)) return false;
        j.level().playSound(null, j.getX(), j.getY(), j.getZ(), Sonidos.MOVIL_ALARMA, SoundSource.PLAYERS, 1.0F, 1.0F);
        j.displayClientMessage(Component.translatable("movil.nova3.reloj.alarma_suena", hora(minuto)), true);
        return true;
    }
}
