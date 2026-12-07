package com.nova3.client.pociones;

import com.nova3.client.admin.MapasCliente;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.Rarezas;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;

/**
 * Visión térmica en el cliente de quien la lleva: los seres vivos que tiene a menos de {@link Rarezas#RADIO_TERMICA}
 * bloques se ven a través de las paredes, con el contorno de brillo del juego en colores de calor (blanco y amarillo
 * cerca, naranja y rojo lejos), y el resto del mundo en tonos fríos ({@link PantallaCliente}). No revela a quien está en
 * vanish para este jugador, ni a quien es invisible para él (poción de invisibilidad), ni al fantasma escondido (no se
 * dibuja). Los soportes de armadura no tienen calor. La duración tiene tope en el servidor.
 */
public final class TermicaCliente {

    private TermicaCliente() {}

    public static boolean activa() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.hasEffect(Pociones.VISION_TERMICA.efecto);
    }

    /** Si esa entidad se ve con la térmica (la llama el mixin del brillo). */
    public static boolean brilla(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        if (!(e instanceof LivingEntity v) || e == mc.player || !activa() || !v.isAlive() || e instanceof ArmorStand) return false;
        if (e.isInvisibleTo(mc.player) || MapasCliente.oculta(e) || e.isSpectator()) return false;
        return e.distanceToSqr(mc.player) <= Rarezas.RADIO_TERMICA * Rarezas.RADIO_TERMICA;
    }

    /** El color del contorno: de blanco amarillento (cerca) a rojo (lejos). */
    public static int color(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        float t = mc.player == null ? 1.0F : Mth.clamp((float) (e.distanceTo(mc.player) / Rarezas.RADIO_TERMICA), 0.0F, 1.0F);
        int r = 255, g = (int) Mth.lerp(t, 235.0F, 60.0F), b = (int) Mth.lerp(t, 150.0F, 20.0F);
        return r << 16 | g << 8 | b;
    }

    /** Para la prueba en el juego: a cuántas criaturas se ve ahora con la térmica. */
    public static int vistas() {
        Minecraft mc = Minecraft.getInstance();
        int n = 0;
        if (mc.level != null) for (Entity e : mc.level.entitiesForRendering()) if (brilla(e)) n++;
        return n;
    }
}
