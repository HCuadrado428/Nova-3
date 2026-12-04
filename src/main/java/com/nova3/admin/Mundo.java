package com.nova3.admin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** La sección «Mundo» del panel: poner la hora y el clima sin escribir comandos. */
public final class Mundo {

    private Mundo() {}

    public static final Seccion SECCION = Secciones.registrar(new Seccion(Panel.MUNDO, 40, false));

    /** Las horas de los botones: amanecer, mediodía, atardecer y medianoche (en tics del día). */
    public static final long[] HORAS = {0L, 6000L, 12000L, 18000L};
    /** Los climas de los botones. */
    public static final int DESPEJADO = 0, LLUVIA = 1, TORMENTA = 2;

    public static void registrar() {
        PanelRed.alRecibir(Panel.MUNDO, "hora", (j, b) -> Rangos.exigir(hora(j, b.readVarInt()), "esa hora no existe"));
        PanelRed.alRecibir(Panel.MUNDO, "clima", (j, b) -> Rangos.exigir(clima(j, b.readVarInt()), "ese clima no existe"));
    }

    /**
     * Adelanta el tiempo hasta la próxima vez que sea esa hora (como al dormir: el día no vuelve a ser el primero, así
     * que la luna y la cuenta de días siguen su curso). Como {@code /time}, vale para todas las dimensiones.
     */
    public static boolean hora(ServerPlayer j, int cual) {
        if (cual < 0 || cual >= HORAS.length) return false;
        long ahora = j.serverLevel().getDayTime();
        long nueva = ahora - Math.floorMod(ahora, 24000L) + HORAS[cual];
        if (nueva < ahora) nueva += 24000L;
        for (ServerLevel l : j.server.getAllLevels()) l.setDayTime(nueva);
        return true;
    }

    /** Cambia el clima del mundo principal (el Nether y el End no tienen clima propio). */
    public static boolean clima(ServerPlayer j, int cual) {
        ServerLevel l = j.server.overworld();
        switch (cual) {
            case DESPEJADO -> l.setWeatherParameters(36000, 0, false, false);
            case LLUVIA -> l.setWeatherParameters(0, 18000, true, false);
            case TORMENTA -> l.setWeatherParameters(0, 9000, true, true);
            default -> {
                return false;
            }
        }
        return true;
    }
}
