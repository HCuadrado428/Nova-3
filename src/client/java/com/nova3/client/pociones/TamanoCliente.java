package com.nova3.client.pociones;

import com.nova3.pociones.Tamanos;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Gigante y enano en el cliente: el alcance del propio jugador a su escala (lo demás va en los mixins de dibujo). */
public final class TamanoCliente {

    private TamanoCliente() {}

    /**
     * Lo más lejos que acepta el servidor para golpear o usar criaturas: mide desde los ojos hasta la caja y deja menos
     * de 6 (al cuadrado, 36), igual que aquí.
     */
    public static final float MAX_SERVIDOR = 6.0F;
    /**
     * Para bloques, menos: el servidor mide desde los pies más 1,5 (no desde los ojos de un gigante) y deja 6, así que
     * con más de 5 un gigante rompería o pondría bloques que el servidor no le acepta (bloques fantasma).
     */
    public static final float MAX_BLOQUES = 5.0F;

    private static float escalaMia() {
        Player j = Minecraft.getInstance().player;
        return j == null ? 1.0F : Tamanos.escala(j);
    }

    /** El alcance para bloques. */
    public static float alcanceBloques(float alcance) {
        float s = escalaMia();
        return s == 1.0F ? alcance : Math.min(alcance * s, Math.max(alcance, MAX_BLOQUES));
    }

    /** El alcance para golpear, al cuadrado. */
    public static double alcanceEntidades2(double alcance2) {
        float s = escalaMia();
        return s == 1.0F ? alcance2 : Math.min(alcance2 * s * s, MAX_SERVIDOR * MAX_SERVIDOR);
    }

    /** El plano cercano de la cámara: si quien mira es más pequeño de lo normal, a su escala. */
    public static float planoCercano(float cerca) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.getCameraEntity() instanceof LivingEntity v)) return cerca;
        float s = Tamanos.escala(v);
        return s < 1.0F ? cerca * s : cerca;
    }
}
