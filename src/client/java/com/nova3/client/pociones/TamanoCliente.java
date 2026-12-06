package com.nova3.client.pociones;

import com.nova3.pociones.Tamanos;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/** Gigante y enano en el cliente: el alcance del propio jugador a su escala (lo demás va en los mixins de dibujo). */
public final class TamanoCliente {

    private TamanoCliente() {}

    /** Lo más lejos que acepta el servidor (desde los ojos). */
    public static final float MAX_SERVIDOR = 6.0F;

    private static float escalaMia() {
        Player j = Minecraft.getInstance().player;
        return j == null ? 1.0F : Tamanos.escala(j);
    }

    /** El alcance para bloques. */
    public static float alcanceBloques(float alcance) {
        float s = escalaMia();
        return s == 1.0F ? alcance : Math.min(alcance * s, Math.max(alcance, MAX_SERVIDOR));
    }

    /** El alcance para golpear, al cuadrado. */
    public static double alcanceEntidades2(double alcance2) {
        float s = escalaMia();
        return s == 1.0F ? alcance2 : Math.min(alcance2 * s * s, MAX_SERVIDOR * MAX_SERVIDOR);
    }
}
