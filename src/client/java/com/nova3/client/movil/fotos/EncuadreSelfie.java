package com.nova3.client.movil.fotos;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Dónde va la cámara en el selfie: en el móvil que el jugador sostiene delante de la cara, mirándole.
 *
 * <p>El móvil está hacia donde mira el jugador (como cuando miras la pantalla), a la distancia del brazo o del palo,
 * un poco por encima de los ojos y hacia el lado de la mano que lo sujeta. La cámara apunta a un punto algo por debajo
 * de los ojos: con la mano, a la cara (salen cara y hombros); con el palo, más lejos y más alta, al pecho (sale de
 * cuerpo entero). Entre una y otra distancia todo cambia poco a poco ({@link #mezcla}).
 *
 * <p><b>No atraviesa bloques.</b> Como la tercera persona de vanilla: rayos desde los ojos hasta donde iría la
 * cámara (desde las ocho esquinas de una cajita alrededor) y, si chocan, la cámara se queda antes del choque.
 */
public final class EncuadreSelfie {

    private EncuadreSelfie() {}

    /** Dónde se pone la cámara y hacia dónde mira (grados, como los del jugador). */
    public record Encuadre(Vec3 posicion, float yaw, float pitch) {}

    /** Lo que hay de los ojos a los hombros: hacia abajo y hacia el lado (bloques). Para apuntar el brazo al móvil. */
    public static final double HOMBRO = 0.25D, HOMBRO_LADO = 0.31D;

    /** De 0 (con la mano) a 1 (con el palo), según la distancia. */
    public static double mezcla(double distancia) {
        double t = (distancia - CamaraCliente.DIST_MANO) / (CamaraCliente.DIST_PALO - CamaraCliente.DIST_MANO);
        return Math.max(0.0D, Math.min(1.0D, t));
    }

    private static double entre(double t, double a, double b) {
        return a + (b - a) * t;
    }

    /** Cuánto se levanta el móvil por encima de hacia donde mira el jugador (grados). */
    public static double elevacion(double distancia) {
        return entre(mezcla(distancia), 10.0D, 30.0D);
    }

    /** La inclinación (grados, positivo hacia abajo) con que sale el móvil de la cara, con la del jugador. */
    public static double inclinacionDelMovil(float pitch, double distancia) {
        return Math.max(-70.0D, Math.min(55.0D, pitch - elevacion(distancia)));
    }

    /** Lo que se aparta el móvil hacia el lado de la mano que lo sujeta (bloques). */
    public static double lado(double distancia) {
        return entre(mezcla(distancia), 0.2D, 0.12D);
    }

    public static Encuadre calcular(BlockGetter nivel, Entity jugador, float parcial, double distancia, boolean derecha) {
        Vec3 ojos = jugador.getEyePosition(parcial);
        float yaw = jugador.getViewYRot(parcial), pitch = jugador.getViewXRot(parcial);
        double y = Math.toRadians(yaw), p = Math.toRadians(inclinacionDelMovil(pitch, distancia));
        Vec3 delante = new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
        Vec3 aSuDerecha = new Vec3(-Math.cos(y), 0.0D, -Math.sin(y));
        double lado = lado(distancia) * (derecha ? 1 : -1);
        Vec3 deseada = ojos.add(delante.scale(distancia)).add(aSuDerecha.scale(lado));
        Vec3 posicion = sinAtravesar(nivel, jugador, ojos, deseada);
        // apunta a la cara (con la mano) o al pecho (con el palo), en medio del cuerpo; si una pared la ha acercado,
        // encuadra como a la distancia a la que se ha quedado
        double cerca = Math.min(distancia, posicion.distanceTo(ojos));
        Vec3 objetivo = ojos.add(0.0D, -entre(mezcla(cerca), 0.18D, 0.6D), 0.0D);
        Vec3 v = objetivo.subtract(posicion);
        float camYaw = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
        float camPitch = (float) Math.toDegrees(Math.atan2(-v.y, Math.sqrt(v.x * v.x + v.z * v.z)));
        return new Encuadre(posicion, camYaw, camPitch);
    }

    /** Lo más lejos de {@code desde} hacia {@code hasta} que se puede poner la cámara sin meterse en un bloque. */
    public static Vec3 sinAtravesar(BlockGetter nivel, Entity jugador, Vec3 desde, Vec3 hasta) {
        Vec3 rayo = hasta.subtract(desde);
        double largo = rayo.length();
        if (largo < 1.0E-4D) return hasta;
        double max = largo;
        for (int i = 0; i < 8; i++) {
            double ox = ((i & 1) * 2 - 1) * 0.1D, oy = (((i >> 1) & 1) * 2 - 1) * 0.1D, oz = (((i >> 2) & 1) * 2 - 1) * 0.1D;
            Vec3 a = desde.add(ox, oy, oz), b = hasta.add(ox, oy, oz);
            HitResult r = nivel.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, jugador));
            if (r.getType() != HitResult.Type.MISS) max = Math.min(max, r.getLocation().distanceTo(a));
        }
        return desde.add(rayo.scale(max / largo));
    }
}
